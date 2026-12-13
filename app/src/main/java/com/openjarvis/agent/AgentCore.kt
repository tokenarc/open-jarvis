package com.openjarvis.agent

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import com.openjarvis.accessibility.ActionExecutor
import com.openjarvis.accessibility.JarvisAccessibilityService
import com.openjarvis.accessibility.ScreenReader
import com.openjarvis.graphify.AnalysisEngine
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.graphify.nodes.ConversationMessageEntity
import com.openjarvis.intelligence.AIAppInteractor
import com.openjarvis.intelligence.AIApps
import com.openjarvis.intelligence.AppAnalyzer
import com.openjarvis.intelligence.TaskRouter
import com.openjarvis.intelligence.TaskWorkingMemory
import com.openjarvis.llm.UniversalAdapter
import com.openjarvis.skills.SkillEngine
import com.openjarvis.vision.VisionModule
import com.openjarvis.voice.VoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

open class AgentCore(
    private val context: Context,
    private val voiceManager: VoiceManager? = null
) {

    private val graphifyRepo = GraphifyRepository(context)
    private val analysisEngine = AnalysisEngine(context)
    private val universalAdapter = UniversalAdapter(context)
    private val screenReader = ScreenReader(context)
    private val visionModule = VisionModule.getInstance(context)
    private val taskRouter = TaskRouter(context)
    private val appAnalyzer = AppAnalyzer(context)
    private val aiAppInteractor = AIAppInteractor(context)
    private val skillEngine = SkillEngine(context)
    private val riskyConfirmation = RiskyActionConfirmation(context)

    private var workingMemory = TaskWorkingMemory()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val taskMutex = Mutex()

    private val _state = MutableStateFlow<AgentState>(AgentState.Idle)
    val state: StateFlow<AgentState> = _state.asStateFlow()

    private val _conversation = MutableStateFlow<List<ConversationMessageEntity>>(emptyList())
    val conversation: StateFlow<List<ConversationMessageEntity>> = _conversation.asStateFlow()

    private var pendingConfirmationActions: List<Action>? = null
    private var pendingUserCommand: String = ""
    private var pendingReplyText: String = ""

    init {
        scope.launch {
            refreshConversation()
        }
    }

    suspend fun refreshConversation() {
        _conversation.value = graphifyRepo.getConversationHistory(40)
    }

    fun executeTask(rawCommand: String, speakReply: Boolean = true) {
        workingMemory = TaskWorkingMemory()

        scope.launch {
            taskMutex.withLock {
                val cleanCommand: String
                try {
                    val sanitized = PromptSanitizer.sanitize(rawCommand)
                    when (sanitized) {
                        is PromptSanitizer.SanitizeResult.Rejected -> {
                            _state.value = AgentState.Error(sanitized.reason)
                            return@withLock
                        }
                        is PromptSanitizer.SanitizeResult.Suspicious -> {
                            cleanCommand = sanitized.sanitized
                        }
                        is PromptSanitizer.SanitizeResult.Clean -> {
                            cleanCommand = sanitized.text
                        }
                    }

                    graphifyRepo.addConversationMessage(role = "user", content = cleanCommand)
                    refreshConversation()

                    _state.value = AgentState.Running("Analyzing intent and context...")
                    skillEngine.loadSkills()
                    val matchedSkill = skillEngine.findMatch(cleanCommand)
                    val skillContext = if (matchedSkill != null) {
                        val vars = skillEngine.extractVariables(cleanCommand, matchedSkill)
                        skillEngine.buildContext(matchedSkill, vars)
                    } else ""

                    val plan = taskRouter.analyze(cleanCommand)

                    _state.value = AgentState.Running("Inspecting screen...")
                    val activePkg = withContext(Dispatchers.IO) { screenReader.getActivePackageName() }
                    val screenSummary = withContext(Dispatchers.IO) {
                        screenReader.extractStructuredUiSummary().ifBlank {
                            screenReader.extractAllText()
                        }
                    }

                    _state.value = AgentState.Running("Retrieving memory...")
                    val memoryContext = graphifyRepo.buildMemoryContextAsync(cleanCommand)

                    val systemPrompt = buildAgentSystemPrompt(
                        screenSummary = screenSummary.take(2000),
                        activePackage = activePkg,
                        appReasoning = plan.reasoning,
                        skillContext = skillContext,
                        installedApps = getInstalledAppLabelsSummary(),
                        aiApps = getInstalledAIApps(),
                        memoryContext = if (memoryContext.isBlank()) "No prior conversation or tasks yet" else memoryContext
                    )

                    _state.value = AgentState.Running("Thinking...")
                    val startTime = System.currentTimeMillis()
                    val llmResult = universalAdapter.complete(systemPrompt, cleanCommand)

                    llmResult.fold(
                        onSuccess = { rawResponse ->
                            val latency = System.currentTimeMillis() - startTime
                            val validation = LLMResponseValidator.validate(rawResponse)
                            val turnPlan = validation.turnPlan

                            if (!validation.isValid || turnPlan == null) {
                                val errMsg = "تعذر فهم رد المساعد: ${validation.errors.firstOrNull() ?: "تنسيق غير معروف"}"
                                graphifyRepo.addConversationMessage("assistant", errMsg, status = "error")
                                refreshConversation()
                                _state.value = AgentState.Error(errMsg)
                                graphifyRepo.logTask(cleanCommand, "failed: validation error", universalAdapter.getProviderName(), 0)
                                return@fold
                            }

                            // Persist any extracted user preferences
                            for ((k, v) in turnPlan.memoryUpdates) {
                                graphifyRepo.upsertUserPreference(k, v)
                            }

                            // Clarification flow
                            if (turnPlan.needsClarification) {
                                val q = turnPlan.clarificationQuestion.ifBlank { turnPlan.reply }
                                graphifyRepo.addConversationMessage("assistant", q, status = "clarification")
                                refreshConversation()
                                if (speakReply) {
                                    voiceManager?.speak(q)
                                }
                                _state.value = AgentState.Done(q)
                                return@fold
                            }

                            // Pure conversational turn (no Android UI actions required)
                            if (turnPlan.actions.isEmpty()) {
                                val reply = turnPlan.reply.ifBlank { "تمام، تحت أمرك." }
                                graphifyRepo.addConversationMessage("assistant", reply, status = "done")
                                graphifyRepo.logTask(
                                    command = cleanCommand,
                                    result = "success (conversation)",
                                    provider = universalAdapter.getProviderName(),
                                    latencyMs = latency
                                )
                                refreshConversation()
                                if (speakReply) {
                                    voiceManager?.speak(reply)
                                }
                                _state.value = AgentState.Done(reply)
                                return@fold
                            }

                            // Check if accessibility service is needed and enabled before running UI actions
                            val needsAccessibility = turnPlan.actions.any {
                                it.action != Action.ERROR && it.action != Action.OPEN_APP
                            }
                            if (needsAccessibility && JarvisAccessibilityService.instance == null) {
                                val truthfulMsg = buildString {
                                    if (turnPlan.reply.isNotBlank()) appendLine(turnPlan.reply)
                                    append("مش هقدر أنفذ خطوات التحكم في الشاشة لأن خدمة إمكانية الوصول (Accessibility Service) مش مفعّلة. فعّلها من الإعدادات الأول.")
                                }
                                graphifyRepo.addConversationMessage("assistant", truthfulMsg, status = "error")
                                graphifyRepo.logTask(cleanCommand, "failed: accessibility disabled", universalAdapter.getProviderName(), latency)
                                refreshConversation()
                                if (speakReply) {
                                    voiceManager?.speak(truthfulMsg)
                                }
                                _state.value = AgentState.Error(truthfulMsg)
                                return@fold
                            }

                            // Check risky / irreversible actions confirmation gate
                            if (turnPlan.requiresConfirmation || riskyConfirmation.shouldConfirmPlan(turnPlan.actions, activePkg)) {
                                val isArabic = cleanCommand.any { it in '\u0600'..'\u06FF' } ||
                                    universalAdapter.getPreferredUiLanguage() == "ar"
                                val preview = riskyConfirmation.buildPreview(turnPlan.actions, isArabic)
                                val summary = turnPlan.confirmationSummary.ifBlank { preview.summary }

                                pendingConfirmationActions = turnPlan.actions
                                pendingUserCommand = cleanCommand
                                pendingReplyText = turnPlan.reply

                                val promptMsg = if (isArabic) {
                                    "تأكيد قبل التنفيذ: $summary"
                                } else {
                                    "Confirm before executing: $summary"
                                }
                                graphifyRepo.addConversationMessage("assistant", promptMsg, status = "confirmation")
                                refreshConversation()
                                if (speakReply) {
                                    voiceManager?.speak(promptMsg)
                                }
                                _state.value = AgentState.AwaitingConfirmation(
                                    summary = summary,
                                    details = preview.details,
                                    actions = turnPlan.actions
                                )
                                return@fold
                            }

                            // Execute actions truthfully and report real outcome
                            executePlannedActions(
                                actions = turnPlan.actions,
                                initialReply = turnPlan.reply,
                                cleanCommand = cleanCommand,
                                latency = latency,
                                speakReply = speakReply
                            )
                        },
                        onFailure = { error ->
                            val msg = JarvisErrorTranslator.translate(error, universalAdapter.getProviderName())
                            graphifyRepo.addConversationMessage("assistant", msg, status = "error")
                            graphifyRepo.logTask(cleanCommand, "failed: $msg", universalAdapter.getProviderName(), 0)
                            refreshConversation()
                            if (speakReply) {
                                voiceManager?.speak(msg)
                            }
                            _state.value = AgentState.Error(msg)
                        }
                    )
                } catch (e: Exception) {
                    val msg = e.message ?: "حدث خطأ غير متوقع"
                    graphifyRepo.addConversationMessage("assistant", msg, status = "error")
                    refreshConversation()
                    _state.value = AgentState.Error(msg)
                    graphifyRepo.logTask(rawCommand, "failed: $msg", "", 0)
                }
            }
        }
    }

    fun confirmPendingActions(speakReply: Boolean = true) {
        val actions = pendingConfirmationActions ?: return
        val cmd = pendingUserCommand
        val reply = pendingReplyText
        pendingConfirmationActions = null
        pendingUserCommand = ""
        pendingReplyText = ""

        scope.launch {
            taskMutex.withLock {
                executePlannedActions(
                    actions = actions,
                    initialReply = reply,
                    cleanCommand = cmd,
                    latency = 0L,
                    speakReply = speakReply
                )
            }
        }
    }

    fun cancelPendingActions(speakReply: Boolean = true) {
        if (pendingConfirmationActions == null) return
        pendingConfirmationActions = null
        pendingUserCommand = ""
        pendingReplyText = ""

        scope.launch {
            val cancelMsg = "تمام، لغيت تنفيذ الإجراء ده."
            graphifyRepo.addConversationMessage("assistant", cancelMsg, status = "done")
            refreshConversation()
            if (speakReply) {
                voiceManager?.speak(cancelMsg)
            }
            _state.value = AgentState.Done(cancelMsg)
        }
    }

    private suspend fun executePlannedActions(
        actions: List<Action>,
        initialReply: String,
        cleanCommand: String,
        latency: Long,
        speakReply: Boolean
    ) {
        val completedSteps = mutableListOf<String>()
        var failedStep: String? = null
        val service = JarvisAccessibilityService.instance
        val executor = service?.let { ActionExecutor(it) }

        for ((index, action) in actions.withIndex()) {
            _state.value = AgentState.Running("خطوة ${index + 1}/${actions.size}: ${action.action}")

            when (action.action) {
                Action.ERROR -> {
                    failedStep = action.message ?: "المهمة غير ممكنة بأمان"
                    break
                }
                Action.OPEN_APP -> {
                    val pkg = action.packageName
                    val label = action.label
                    val resolvedPkg = pkg ?: label?.let { findPackageByLabel(it) }
                    if (resolvedPkg != null) {
                        val launched = if (service != null) {
                            service.openAppByPackage(resolvedPkg)
                        } else {
                            val launchIntent = context.packageManager.getLaunchIntentForPackage(resolvedPkg)
                            if (launchIntent != null) {
                                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(launchIntent)
                                true
                            } else false
                        }
                        if (launched) {
                            graphifyRepo.logAppOpened(resolvedPkg, label ?: resolvedPkg)
                            completedSteps.add("فتح ${label ?: resolvedPkg}")
                        } else {
                            failedStep = "مقدرتش أفتح ${label ?: resolvedPkg}"
                            break
                        }
                    } else {
                        failedStep = "التطبيق مش موجود على الجهاز: ${label ?: pkg ?: ""}"
                        break
                    }
                }
                Action.AI_PROMPT -> {
                    val packageName = action.packageName
                    val prompt = workingMemory.interpolate(action.prompt ?: "")
                    val outputKey = action.outputKey
                    val meta = packageName?.let { AIApps.KNOWN_AI_APPS[it] }
                    if (meta != null && service != null) {
                        val opened = aiAppInteractor.openAIApp(meta)
                        delay(1800)
                        val typed = if (opened) aiAppInteractor.typePrompt(prompt) else false
                        if (typed) {
                            delay(1000)
                            val response = aiAppInteractor.waitForResponse()
                            if (outputKey != null) workingMemory.set(outputKey, response)
                            completedSteps.add("استخدام ${meta.appName}")
                        } else {
                            failedStep = "فشل إرسال الطلب لتطبيق ${meta.appName}"
                            break
                        }
                    } else {
                        failedStep = "تطبيق الذكاء الاصطناعي غير متاح"
                        break
                    }
                }
                Action.EXTRACT_TEXT, Action.READ_SCREEN -> {
                    val outputKey = action.outputKey ?: "page_text"
                    val text = screenReader.extractAllText()
                    if (text.isNotBlank()) {
                        workingMemory.set(outputKey, text)
                        completedSteps.add("قراءة محتوى الشاشة")
                    } else {
                        failedStep = "مفيش نص مقروء على الشاشة دلوقتي"
                        break
                    }
                }
                else -> {
                    if (executor == null) {
                        failedStep = "خدمة إمكانية الوصول غير مفعّلة لتنفيذ ${action.action}"
                        break
                    }
                    val stepResult = executor.executeStep(action)
                    if (stepResult.success) {
                        completedSteps.add(action.description ?: action.action)
                    } else {
                        failedStep = stepResult.errorMessage ?: "فشل تنفيذ ${action.action}"
                        break
                    }
                }
            }
            delay(450)
        }

        val summary = completedSteps.joinToString(" • ")
        val finalMessage = if (failedStep == null) {
            val base = initialReply.ifBlank { "تمام، نفذت المطلوب بنجاح." }
            if (summary.isNotBlank() && initialReply.isBlank()) "$base ($summary)" else base
        } else {
            buildString {
                if (completedSteps.isNotEmpty()) {
                    append("نفذت: $summary. ")
                }
                append("لكن وقفت عند خطوة وفشلت: $failedStep")
            }
        }

        val status = if (failedStep == null) "done" else "error"
        graphifyRepo.addConversationMessage(
            role = "assistant",
            content = finalMessage,
            actionsSummary = summary,
            status = status
        )
        graphifyRepo.logTask(
            command = cleanCommand,
            result = if (failedStep == null) "success" else "failed: $failedStep",
            provider = universalAdapter.getProviderName(),
            latencyMs = latency
        )
        runCatching { analysisEngine.analyzeLastTask() }
        refreshConversation()

        if (speakReply) {
            voiceManager?.speak(finalMessage)
        }

        _state.value = if (failedStep == null) {
            AgentState.Done(finalMessage)
        } else {
            AgentState.Error(finalMessage)
        }
    }

    private fun buildAgentSystemPrompt(
        screenSummary: String,
        activePackage: String,
        appReasoning: String,
        skillContext: String,
        installedApps: String,
        aiApps: String,
        memoryContext: String
    ): String {
        val basePersona = universalAdapter.getSystemPrompt()
        return """
$basePersona

You are Open Jarvis — an intelligent Arabic-first personal AI assistant and Android device controller.
You can BOTH hold natural multi-turn conversations in Egyptian Arabic AND execute multi-step Android actions when needed.

RESPONSE FORMAT:
Respond ONLY with a valid JSON object (no markdown fences, no extra text outside JSON):
{
  "reply": "Natural response in Egyptian Arabic (or the language the user asked for). Always truthful about what will happen or what you know.",
  "needs_clarification": false,
  "clarification_question": "",
  "requires_confirmation": false,
  "confirmation_summary": "",
  "memory_updates": [{"key": "preference_key", "value": "preference_value"}],
  "actions": []
}

AVAILABLE DEVICE ACTIONS (only include in "actions" when device control is actually requested and needed):
- {"action":"open_app","package":"com.package","label":"AppName","description":"فتح التطبيق"}
- {"action":"tap","text":"Visible button text","description":"الضغط على زر"}
- {"action":"tap_coords","x":540,"y":960}
- {"action":"long_press","text":"Element text"}
- {"action":"type","value":"text to type","description":"كتابة نص"}
- {"action":"clear_type","value":"new text"}
- {"action":"swipe","direction":"up|down|left|right","distance":"short|medium|long"}
- {"action":"scroll","direction":"up|down"}
- {"action":"press_back"}
- {"action":"press_home"}
- {"action":"press_recents"}
- {"action":"wait_for","text":"expected text","timeout_ms":3000}
- {"action":"read_screen","outputKey":"screen_text"}
- {"action":"extract_text","outputKey":"page_text"}
- {"action":"ai_prompt","package":"com.openai.chatgpt","prompt":"...","outputKey":"result"}

CONTEXT:
- Active Foreground Package: ${activePackage.ifBlank { "unknown" }}
- Current Screen Content: ${screenSummary.ifBlank { "unavailable or empty" }}
- App Selection Reasoning: $appReasoning
- Installed App Sample: $installedApps
- Installed AI Apps: $aiApps
${if (skillContext.isNotBlank()) "- Matched Skill Hint:\n$skillContext" else ""}
- Memory & Conversation History:
$memoryContext

RULES:
1. If the user is chatting, asking a question, brainstorming, or asking for help/information: answer naturally in "reply" with "actions": [].
2. If the request is ambiguous or missing critical parameters (e.g., recipient, message text, or target app): set "needs_clarification": true and put a clear question in Egyptian Arabic in "clarification_question" and "reply", with "actions": [].
3. For sensitive or irreversible actions (sending messages, making calls, payments, deleting items), set "requires_confirmation": true and summarize clearly in "confirmation_summary".
4. Never fabricate tool results or claim an action already succeeded when planning it.
5. Extract useful persistent user preferences (name, dialect, favorite apps, routines) into "memory_updates" when appropriate.
""".trimIndent()
    }

    suspend fun testConnection(): Result<Long> = universalAdapter.testConnection()

    open fun getCurrentProviderName(): String = universalAdapter.getProviderName()

    fun getStateFlow(): StateFlow<AgentState> = state

    private fun getInstalledAIApps(): String = AIApps.KNOWN_AI_APPS.keys.joinToString(", ")

    private fun getInstalledAppLabelsSummary(): String {
        return try {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            pm.queryIntentActivities(intent, 0)
                .take(25)
                .joinToString(", ") { "${it.loadLabel(pm)}(${it.activityInfo.packageName})" }
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun getAnalyzedAppCount(): Int = appAnalyzer.getAnalyzedCount()
    suspend fun getAIAppCount(): Int = appAnalyzer.getAICount()

    private fun findPackageByLabel(label: String): String? {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)
        val normalizedLabel = label.lowercase().trim()
        for (app in apps) {
            val appLabel = app.loadLabel(pm).toString().lowercase()
            if (appLabel == normalizedLabel || appLabel.contains(normalizedLabel) || normalizedLabel.contains(appLabel)) {
                return app.activityInfo.packageName
            }
        }
        return null
    }
}
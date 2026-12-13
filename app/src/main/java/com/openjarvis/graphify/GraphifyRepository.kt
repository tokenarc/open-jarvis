package com.openjarvis.graphify

import android.content.Context
import com.openjarvis.graphify.nodes.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.util.Calendar

open class GraphifyRepository(context: Context) {

    private val db = GraphifyDB.getInstance(context)
    private val appNodeDao: AppNodeDao = db.appNodeDao()
    private val taskNodeDao: TaskNodeDao = db.taskNodeDao()
    private val contactNodeDao: ContactNodeDao = db.contactNodeDao()
    private val patternNodeDao: PatternNodeDao = db.patternNodeDao()
    private val providerNodeDao: ProviderNodeDao = db.providerNodeDao()
    private val edgeDao: EdgeDao = db.edgeDao()
    private val conversationMemoryDao: ConversationMemoryDao = db.conversationMemoryDao()

    suspend fun logAppOpened(packageName: String, label: String) = withContext(Dispatchers.IO) {
        val existing = appNodeDao.getByPackage(packageName)
        if (existing != null) {
            appNodeDao.incrementUse(existing.id)
        } else {
            appNodeDao.insert(AppNode(packageName = packageName, label = label))
        }
    }

    suspend fun logTask(
        command: String,
        result: String,
        provider: String? = null,
        latencyMs: Long = 0L
    ) = withContext(Dispatchers.IO) {
        taskNodeDao.insert(
            TaskNode(
                command = command,
                result = result,
                providerUsed = provider,
                latencyMs = latencyMs
            )
        )
    }

    suspend fun logNotification(summary: String) = withContext(Dispatchers.IO) {
        taskNodeDao.insert(
            TaskNode(
                command = "notification",
                result = summary.take(240),
                providerUsed = "notification_listener",
                latencyMs = 0L
            )
        )
    }

    suspend fun logProviderFailure(providerName: String, errorMsg: String) = withContext(Dispatchers.IO) {
        val existing = providerNodeDao.getByName(providerName)
        if (existing != null) {
            providerNodeDao.incrementUse(existing.id)
        } else {
            providerNodeDao.insert(
                ProviderNode(
                    providerName = providerName,
                    modelName = "",
                    useCount = 1,
                    successCount = 0
                )
            )
        }
    }

    suspend fun addConversationMessage(
        role: String,
        content: String,
        actionsSummary: String = "",
        status: String = "done"
    ): Long = withContext(Dispatchers.IO) {
        conversationMemoryDao.insertMessage(
            ConversationMessageEntity(
                role = role,
                content = content,
                actionsSummary = actionsSummary,
                status = status
            )
        )
    }

    open suspend fun getConversationHistory(limit: Int = 30): List<ConversationMessageEntity> =
        withContext(Dispatchers.IO) {
            conversationMemoryDao.getRecentMessages(limit).reversed()
        }

    suspend fun deleteConversationMessage(id: Long) = withContext(Dispatchers.IO) {
        conversationMemoryDao.deleteMessage(id)
    }

    suspend fun clearConversationHistory() = withContext(Dispatchers.IO) {
        conversationMemoryDao.clearMessages()
    }

    suspend fun getUserPreferences(): List<UserPreferenceEntity> = withContext(Dispatchers.IO) {
        conversationMemoryDao.getAllPreferences()
    }

    suspend fun upsertUserPreference(key: String, value: String) = withContext(Dispatchers.IO) {
        val cleanKey = key.trim()
        val cleanVal = value.trim()
        if (cleanKey.isNotBlank() && cleanVal.isNotBlank()) {
            conversationMemoryDao.upsertPreference(
                UserPreferenceEntity(prefKey = cleanKey, prefValue = cleanVal)
            )
        }
    }

    suspend fun deleteUserPreference(key: String) = withContext(Dispatchers.IO) {
        conversationMemoryDao.deletePreference(key)
    }

    suspend fun clearAllMemory() = withContext(Dispatchers.IO) {
        conversationMemoryDao.clearMessages()
        conversationMemoryDao.clearPreferences()
        patternNodeDao.clearAll()
        taskNodeDao.deleteOld(Long.MAX_VALUE)
    }

    suspend fun getRecentApps(limit: Int = 10): List<AppNode> = withContext(Dispatchers.IO) {
        appNodeDao.getRecentApps(limit)
    }

    suspend fun getMostUsedApps(limit: Int = 10): List<AppNode> = withContext(Dispatchers.IO) {
        appNodeDao.getMostUsedApps(limit)
    }

    open suspend fun getRecentTasks(limit: Int = 10): List<TaskNode> = withContext(Dispatchers.IO) {
        taskNodeDao.getRecentTasks(limit)
    }

    fun getRecentTasksFlow(limit: Int = 10): Flow<List<TaskNode>> = flow {
        emit(taskNodeDao.getRecentTasks(limit))
    }

    suspend fun searchTasks(query: String): List<TaskNode> = withContext(Dispatchers.IO) {
        taskNodeDao.getTasksByCommand(query, 10)
    }

    suspend fun getTaskStats(): TaskStats = withContext(Dispatchers.IO) {
        val all = taskNodeDao.getRecentTasks(1000)
        val total = all.size
        val today = all.filter {
            it.timestamp > System.currentTimeMillis() - 24 * 60 * 60 * 1000
        }.size
        val failed = all.count {
            it.result.contains("Error", ignoreCase = true) ||
                it.result.contains("Failed", ignoreCase = true)
        }
        val failRate = if (total > 0) failed.toFloat() / total else 0f
        TaskStats(total, today, failRate)
    }

    fun getTopAppsFlow(limit: Int = 5): Flow<List<AppNode>> = flow {
        emit(appNodeDao.getMostUsedApps(limit))
    }

    fun getTopContactFlow(): Flow<List<ContactNode>> = flow {
        emit(contactNodeDao.getRecentContacts(1))
    }

    fun getTopProviderFlow(): Flow<List<ProviderNode>> = flow {
        emit(providerNodeDao.getTopProviders(1))
    }

    fun getActivePatternCountFlow(): Flow<Int> = flow {
        val cutoff = System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000
        emit(patternNodeDao.getActivePatterns(cutoff, 0.3f).size)
    }

    open fun buildMemoryContext(command: String): String = kotlinx.coroutines.runBlocking {
        buildMemoryContextAsync(command)
    }

    suspend fun buildMemoryContextAsync(command: String): String = withContext(Dispatchers.IO) {
        val prefs = conversationMemoryDao.getAllPreferences()
        val history = conversationMemoryDao.getRecentMessages(10).reversed()
        val tasks = taskNodeDao.getRecentTasks(10)
        val patterns = patternNodeDao.getActivePatterns(
            System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000,
            0.3f
        )

        val sb = StringBuilder()

        if (prefs.isNotEmpty()) {
            sb.appendLine("## User Preferences")
            for (pref in prefs.take(10)) {
                sb.appendLine("- ${pref.prefKey}: ${pref.prefValue}")
            }
        }

        if (history.isNotEmpty()) {
            sb.appendLine("\n## Recent Conversation")
            for (msg in history.takeLast(8)) {
                sb.appendLine("- [${msg.role}]: ${msg.content.take(240)}")
            }
        }

        if (tasks.isNotEmpty()) {
            sb.appendLine("\n## Recent Tasks")
            val relevant = if (command.isNotBlank()) {
                val keywords = command.lowercase().split(" ").filter { it.length > 2 }
                val matched = tasks.filter { t ->
                    keywords.any { kw -> t.command.lowercase().contains(kw) }
                }
                (matched + tasks).distinctBy { it.id }.take(5)
            } else {
                tasks.take(5)
            }
            for (task in relevant) {
                sb.appendLine("- ${task.command} -> ${task.result}")
            }
        }

        if (patterns.isNotEmpty()) {
            sb.appendLine("\n## Detected Patterns")
            for (pattern in patterns.take(3)) {
                sb.appendLine("- ${pattern.sequenceString} (${(pattern.confidence * 100).toInt()}%)")
            }
        }

        val contacts = contactNodeDao.getRecentContacts(3)
        if (contacts.isNotEmpty()) {
            sb.appendLine("\n## Frequent Contacts")
            for (contact in contacts) {
                sb.appendLine("- ${contact.name}: ${contact.contactCount} interactions")
            }
        }

        sb.toString().take(2400)
    }

    fun getSuggestions(): Flow<List<String>> = flow {
        val suggestions = mutableListOf<String>()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val patterns = patternNodeDao.getActivePatterns(
            System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000,
            0.4f
        )

        for (pattern in patterns) {
            if (suggestions.size >= 3) break
            if ((pattern.timeOfDayMask and (1 shl hour)) != 0) {
                val firstTask = pattern.sequenceString.split(" → ").firstOrNull() ?: continue
                if (firstTask.isNotBlank() && firstTask !in suggestions) {
                    suggestions.add(firstTask)
                }
            }
        }

        val contacts = contactNodeDao.getRecentContacts(3)
        for (contact in contacts) {
            if (suggestions.size >= 3) break
            val suggestion = "كلم ${contact.name}"
            if (suggestion !in suggestions) {
                suggestions.add(suggestion)
            }
        }

        emit(suggestions.take(3))
    }

    suspend fun insertContact(contact: ContactNode): Long = withContext(Dispatchers.IO) {
        contactNodeDao.insert(contact)
    }

    suspend fun findContactByName(name: String): ContactNode? = withContext(Dispatchers.IO) {
        contactNodeDao.findByNameOrPhone(name.lowercase(), "%$name%")
    }

    suspend fun incrementContact(id: Long) = withContext(Dispatchers.IO) {
        contactNodeDao.incrementContact(id)
    }

    suspend fun insertPattern(pattern: PatternNode): Long = withContext(Dispatchers.IO) {
        patternNodeDao.insert(pattern)
    }

    suspend fun getPatternByHash(hash: String): PatternNode? = withContext(Dispatchers.IO) {
        patternNodeDao.getByHash(hash)
    }

    suspend fun getActivePatterns(since: Long, minConfidence: Float = 0.3f): List<PatternNode> =
        withContext(Dispatchers.IO) {
            patternNodeDao.getActivePatterns(since, minConfidence)
        }

    suspend fun getAllPatterns(): List<PatternNode> = withContext(Dispatchers.IO) {
        patternNodeDao.getTopPatterns(100)
    }

    suspend fun updatePatternConfidence(
        id: Long,
        confidence: Float,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        patternNodeDao.updateConfidence(id, confidence, timestamp)
    }

    suspend fun updatePatternTimeMask(id: Long, timeMask: Int) = withContext(Dispatchers.IO) {
        patternNodeDao.updateTimeMask(id, timeMask)
    }

    suspend fun insertProvider(provider: ProviderNode): Long = withContext(Dispatchers.IO) {
        providerNodeDao.insert(provider)
    }

    suspend fun getProviderByName(name: String): ProviderNode? = withContext(Dispatchers.IO) {
        providerNodeDao.getByName(name)
    }

    suspend fun incrementProviderUse(id: Long) = withContext(Dispatchers.IO) {
        providerNodeDao.incrementUse(id)
    }

    suspend fun recordProviderSuccess(id: Long, latency: Long) = withContext(Dispatchers.IO) {
        providerNodeDao.recordSuccess(id, latency)
    }

    suspend fun insertEdge(edge: EdgeEntity): Long = withContext(Dispatchers.IO) {
        edgeDao.insert(edge)
    }

    data class TaskStats(
        val totalTasks: Int,
        val tasksToday: Int,
        val failRate: Float
    )

    open suspend fun getProviderStats(): List<ProviderStats> = withContext(Dispatchers.IO) {
        val providers = providerNodeDao.getTopProviders(10)
        providers.map { p ->
            ProviderStats(
                name = p.providerName,
                useCount = p.useCount,
                successRate = if (p.useCount > 0) p.successCount.toFloat() / p.useCount else 0f
            )
        }
    }

    data class ProviderStats(
        val name: String,
        val useCount: Int,
        val successRate: Float
    )
}
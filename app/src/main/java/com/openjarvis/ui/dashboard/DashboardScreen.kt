package com.openjarvis.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openjarvis.R
import com.openjarvis.agent.AgentCore
import com.openjarvis.agent.AgentState
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.graphify.nodes.AppNode
import com.openjarvis.graphify.nodes.ConversationMessageEntity
import com.openjarvis.graphify.nodes.TaskNode
import com.openjarvis.graphify.nodes.UserPreferenceEntity
import com.openjarvis.ui.theme.CairoFontFamily
import com.openjarvis.ui.theme.VoidColor
import com.openjarvis.voice.STTMode
import com.openjarvis.voice.SttLanguage
import com.openjarvis.voice.VoiceManager
import com.openjarvis.voice.VoiceManager.VoiceState
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    agentCore: AgentCore,
    voiceManager: VoiceManager,
    graphifyRepo: GraphifyRepository,
    accessibilityEnabled: Boolean,
    hasMicPermission: Boolean,
    isAiConfigured: Boolean,
    onRequestMicPermission: () -> Unit,
    onStartOverlay: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val agentState by agentCore.state.collectAsState()
    val conversationHistory by agentCore.conversation.collectAsState()
    val voiceState by voiceManager.state.collectAsState()
    val partialTranscript by voiceManager.partialTranscript.collectAsState()
    val audioLevel by voiceManager.audioLevel.collectAsState()
    val activeTtsLabel by voiceManager.activeTtsLabel.collectAsState()
    val fallbackNotice by voiceManager.lastFallbackNotice.collectAsState()

    var recentTasks by remember { mutableStateOf<List<TaskNode>>(emptyList()) }
    var mostUsedApps by remember { mutableStateOf<List<AppNode>>(emptyList()) }
    var preferences by remember { mutableStateOf<List<UserPreferenceEntity>>(emptyList()) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Assistant, 1 = Memory
    var inputText by remember { mutableStateOf("") }
    var recognizedNoticeVisible by remember { mutableStateOf(false) }

    val sttLanguage = remember(voiceState, selectedTab) { voiceManager.getSttLanguage() }
    val sttMode = remember(voiceState, selectedTab) { voiceManager.getSTTMode() }

    suspend fun reloadMemoryData() {
        recentTasks = runCatching { graphifyRepo.getRecentTasks(15) }.getOrDefault(emptyList())
        mostUsedApps = runCatching { graphifyRepo.getMostUsedApps(4) }.getOrDefault(emptyList())
        preferences = runCatching { graphifyRepo.getUserPreferences() }.getOrDefault(emptyList())
        agentCore.refreshConversation()
    }

    LaunchedEffect(Unit) {
        reloadMemoryData()
    }

    LaunchedEffect(agentState) {
        if (agentState is AgentState.Done || agentState is AgentState.Error) {
            reloadMemoryData()
        }
    }

    // Update editable field live while speaking & after recognition finishes so user can correct text
    LaunchedEffect(voiceState, partialTranscript) {
        when (voiceState) {
            is VoiceState.Recording -> {
                if (partialTranscript.isNotBlank()) {
                    inputText = partialTranscript
                }
            }
            is VoiceState.Result -> {
                inputText = (voiceState as VoiceState.Result).text
                recognizedNoticeVisible = true
            }
            else -> Unit
        }
    }

    val sendInput: (String) -> Unit = { raw ->
        val text = raw.trim()
        if (text.isNotBlank()) {
            inputText = ""
            recognizedNoticeVisible = false
            voiceManager.resetState()
            agentCore.executeTask(text, speakReply = voiceManager.isSpeakResultsEnabled())
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = VoidColor.Void950,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            BoxWithConstraints {
                if (maxWidth < 700.dp) {
                    CompactBottomBar(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it },
                        onOpenSettings = onOpenSettings
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AmbientCanvasBackdrop()

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isTabletWide = maxWidth >= 700.dp

                Column(modifier = Modifier.fillMaxSize()) {
                    TopStatusHeader(
                        providerName = agentCore.getCurrentProviderName(),
                        activeTtsLabel = activeTtsLabel,
                        sttLanguage = sttLanguage,
                        accessibilityEnabled = accessibilityEnabled,
                        isAiConfigured = isAiConfigured,
                        onStartOverlay = onStartOverlay,
                        onOpenSettings = onOpenSettings
                    )

                    if (isTabletWide) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            AssistantPane(
                                agentState = agentState,
                                voiceState = voiceState,
                                audioLevel = audioLevel,
                                sttMode = sttMode,
                                fallbackNotice = fallbackNotice,
                                conversationHistory = conversationHistory,
                                inputText = inputText,
                                recognizedNoticeVisible = recognizedNoticeVisible,
                                hasMicPermission = hasMicPermission,
                                onInputChange = {
                                    inputText = it
                                    if (it.isBlank()) recognizedNoticeVisible = false
                                },
                                onClearInput = {
                                    inputText = ""
                                    recognizedNoticeVisible = false
                                    voiceManager.resetState()
                                },
                                onSend = { sendInput(inputText) },
                                onStarterClick = { sendInput(it) },
                                onMicPressStart = {
                                    if (!hasMicPermission) {
                                        onRequestMicPermission()
                                    } else if (sttMode == STTMode.PUSH_TO_TALK) {
                                        voiceManager.startListening()
                                    }
                                },
                                onMicPressEnd = {
                                    if (hasMicPermission && sttMode == STTMode.PUSH_TO_TALK) {
                                        val recognized = voiceManager.stopListening()
                                        if (!recognized.isNullOrBlank()) {
                                            inputText = recognized
                                            recognizedNoticeVisible = true
                                        }
                                    }
                                },
                                onMicTapToggle = {
                                    if (!hasMicPermission) {
                                        onRequestMicPermission()
                                    } else if (voiceState is VoiceState.Recording) {
                                        val recognized = voiceManager.stopListening()
                                        if (!recognized.isNullOrBlank()) {
                                            inputText = recognized
                                            recognizedNoticeVisible = true
                                        }
                                    } else {
                                        voiceManager.startListeningWithVAD()
                                    }
                                },
                                onStopSpeaking = { voiceManager.stopSpeaking() },
                                onConfirmPending = { agentCore.confirmPendingActions(voiceManager.isSpeakResultsEnabled()) },
                                onCancelPending = { agentCore.cancelPendingActions(voiceManager.isSpeakResultsEnabled()) },
                                modifier = Modifier
                                    .weight(1.35f)
                                    .fillMaxHeight()
                            )

                            Column(
                                modifier = Modifier
                                    .weight(0.95f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                MemoryAndTasksPanel(
                                    graphifyRepo = graphifyRepo,
                                    conversationHistory = conversationHistory,
                                    preferences = preferences,
                                    recentTasks = recentTasks,
                                    mostUsedApps = mostUsedApps,
                                    onDeleteMessage = { id ->
                                        coroutineScope.launch {
                                            graphifyRepo.deleteConversationMessage(id)
                                            reloadMemoryData()
                                        }
                                    },
                                    onDeletePreference = { key ->
                                        coroutineScope.launch {
                                            graphifyRepo.deleteUserPreference(key)
                                            reloadMemoryData()
                                        }
                                    },
                                    onClearHistory = {
                                        coroutineScope.launch {
                                            graphifyRepo.clearConversationHistory()
                                            reloadMemoryData()
                                        }
                                    },
                                    onClearAllMemory = {
                                        coroutineScope.launch {
                                            graphifyRepo.clearAllMemory()
                                            reloadMemoryData()
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            if (selectedTab == 0) {
                                AssistantPane(
                                    agentState = agentState,
                                    voiceState = voiceState,
                                    audioLevel = audioLevel,
                                    sttMode = sttMode,
                                    fallbackNotice = fallbackNotice,
                                    conversationHistory = conversationHistory,
                                    inputText = inputText,
                                    recognizedNoticeVisible = recognizedNoticeVisible,
                                    hasMicPermission = hasMicPermission,
                                    onInputChange = {
                                        inputText = it
                                        if (it.isBlank()) recognizedNoticeVisible = false
                                    },
                                    onClearInput = {
                                        inputText = ""
                                        recognizedNoticeVisible = false
                                        voiceManager.resetState()
                                    },
                                    onSend = { sendInput(inputText) },
                                    onStarterClick = { sendInput(it) },
                                    onMicPressStart = {
                                        if (!hasMicPermission) {
                                            onRequestMicPermission()
                                        } else if (sttMode == STTMode.PUSH_TO_TALK) {
                                            voiceManager.startListening()
                                        }
                                    },
                                    onMicPressEnd = {
                                        if (hasMicPermission && sttMode == STTMode.PUSH_TO_TALK) {
                                            val recognized = voiceManager.stopListening()
                                            if (!recognized.isNullOrBlank()) {
                                                inputText = recognized
                                                recognizedNoticeVisible = true
                                            }
                                        }
                                    },
                                    onMicTapToggle = {
                                        if (!hasMicPermission) {
                                            onRequestMicPermission()
                                        } else if (voiceState is VoiceState.Recording) {
                                            val recognized = voiceManager.stopListening()
                                            if (!recognized.isNullOrBlank()) {
                                                inputText = recognized
                                                recognizedNoticeVisible = true
                                            }
                                        } else {
                                            voiceManager.startListeningWithVAD()
                                        }
                                    },
                                    onStopSpeaking = { voiceManager.stopSpeaking() },
                                    onConfirmPending = { agentCore.confirmPendingActions(voiceManager.isSpeakResultsEnabled()) },
                                    onCancelPending = { agentCore.cancelPendingActions(voiceManager.isSpeakResultsEnabled()) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    MemoryAndTasksPanel(
                                        graphifyRepo = graphifyRepo,
                                        conversationHistory = conversationHistory,
                                        preferences = preferences,
                                        recentTasks = recentTasks,
                                        mostUsedApps = mostUsedApps,
                                        onDeleteMessage = { id ->
                                            coroutineScope.launch {
                                                graphifyRepo.deleteConversationMessage(id)
                                                reloadMemoryData()
                                            }
                                        },
                                        onDeletePreference = { key ->
                                            coroutineScope.launch {
                                                graphifyRepo.deleteUserPreference(key)
                                                reloadMemoryData()
                                            }
                                        },
                                        onClearHistory = {
                                            coroutineScope.launch {
                                                graphifyRepo.clearConversationHistory()
                                                reloadMemoryData()
                                            }
                                        },
                                        onClearAllMemory = {
                                            coroutineScope.launch {
                                                graphifyRepo.clearAllMemory()
                                                reloadMemoryData()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AmbientCanvasBackdrop() {
    val infiniteTransition = rememberInfiniteTransition(label = "bg_orb")
    val drift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 36f,
        animationSpec = infiniteRepeatable(
            animation = tween(7000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bg_drift"
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width * 0.5f, 140.dp.toPx() + drift)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(VoidColor.Blue.copy(alpha = 0.14f), Color.Transparent),
                center = center,
                radius = 280.dp.toPx()
            ),
            center = center,
            radius = 280.dp.toPx()
        )
    }
}

@Composable
private fun TopStatusHeader(
    providerName: String,
    activeTtsLabel: String,
    sttLanguage: SttLanguage,
    accessibilityEnabled: Boolean,
    isAiConfigured: Boolean,
    onStartOverlay: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = VoidColor.Void900.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, VoidColor.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = VoidColor.TextPrimary
                        )
                    )
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontSize = 12.sp,
                            color = VoidColor.TextSecondary
                        )
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onStartOverlay,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("start_overlay_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = stringResource(R.string.start_floating_pill),
                            tint = VoidColor.Cyan
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.settings),
                            tint = VoidColor.TextPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusChip(
                    label = if (isAiConfigured) providerName else stringResource(R.string.status_unconfigured),
                    color = if (isAiConfigured) VoidColor.Green else VoidColor.Amber
                )
                StatusChip(
                    label = activeTtsLabel,
                    color = VoidColor.Cyan
                )
                StatusChip(
                    label = sttLanguage.bcp47,
                    color = VoidColor.BlueSoft
                )
                StatusChip(
                    label = if (accessibilityEnabled) stringResource(R.string.accessibility_on)
                    else stringResource(R.string.accessibility_off),
                    color = if (accessibilityEnabled) VoidColor.Green else VoidColor.TextDisabled
                )
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(color, CircleShape)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = CairoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = color
                )
            )
        }
    }
}

@Composable
private fun AssistantPane(
    agentState: AgentState,
    voiceState: VoiceState,
    audioLevel: Float,
    sttMode: STTMode,
    fallbackNotice: String?,
    conversationHistory: List<ConversationMessageEntity>,
    inputText: String,
    recognizedNoticeVisible: Boolean,
    hasMicPermission: Boolean,
    onInputChange: (String) -> Unit,
    onClearInput: () -> Unit,
    onSend: () -> Unit,
    onStarterClick: (String) -> Unit,
    onMicPressStart: () -> Unit,
    onMicPressEnd: () -> Unit,
    onMicTapToggle: () -> Unit,
    onStopSpeaking: () -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(conversationHistory.size) {
        if (conversationHistory.isNotEmpty()) {
            listState.animateScrollToItem(conversationHistory.lastIndex)
        }
    }

    Column(modifier = modifier) {
        // Conversation feed
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (conversationHistory.isEmpty()) {
                EmptyConversationHero(onStarterClick = onStarterClick)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(conversationHistory, key = { it.id }) { msg ->
                        ConversationBubble(message = msg)
                    }
                }
            }
        }

        // Fallback TTS / Voice / Agent status banners
        AnimatedVisibility(visible = fallbackNotice != null) {
            fallbackNotice?.let { notice ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = VoidColor.Amber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, VoidColor.Amber.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "${stringResource(R.string.tts_android_fallback)}: $notice",
                        style = TextStyle(fontFamily = CairoFontFamily, fontSize = 11.sp, color = VoidColor.Amber),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Confirmation Card for Risky / Sensitive Actions
        if (agentState is AgentState.AwaitingConfirmation) {
            ConfirmationCard(
                state = agentState,
                onConfirm = onConfirmPending,
                onCancel = onCancelPending
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Live Voice/Agent Activity Strip + Stop Speaking Button
        VoiceActivityStrip(
            agentState = agentState,
            voiceState = voiceState,
            audioLevel = audioLevel,
            onStopSpeaking = onStopSpeaking
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Editable Recognized Text Banner + Input Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = VoidColor.GlassSurface,
            border = BorderStroke(
                1.dp,
                if (voiceState is VoiceState.Recording) VoidColor.Red.copy(alpha = 0.7f)
                else VoidColor.BorderGlow
            )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (recognizedNoticeVisible && inputText.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.voice_ready_edit),
                            style = TextStyle(
                                fontFamily = CairoFontFamily,
                                fontSize = 11.sp,
                                color = VoidColor.Cyan
                            )
                        )
                        IconButton(
                            onClick = onClearInput,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.clear),
                                tint = VoidColor.TextDisabled,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MicControlButton(
                        voiceState = voiceState,
                        audioLevel = audioLevel,
                        sttMode = sttMode,
                        hasMicPermission = hasMicPermission,
                        onPressStart = onMicPressStart,
                        onPressEnd = onMicPressEnd,
                        onTapToggle = onMicTapToggle
                    )

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_input"),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.command_hint),
                                fontFamily = CairoFontFamily,
                                fontSize = 13.sp,
                                color = VoidColor.TextDisabled
                            )
                        },
                        textStyle = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontSize = 14.sp,
                            color = VoidColor.TextPrimary
                        ),
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VoidColor.Blue,
                            unfocusedBorderColor = VoidColor.BorderSubtle,
                            focusedContainerColor = VoidColor.Void800,
                            unfocusedContainerColor = VoidColor.Void800
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSend() })
                    )

                    FilledIconButton(
                        onClick = onSend,
                        enabled = inputText.isNotBlank() && agentState !is AgentState.Running,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = VoidColor.Blue,
                            contentColor = Color.White,
                            disabledContainerColor = VoidColor.Void700
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.send)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyConversationHero(onStarterClick: (String) -> Unit) {
    val starters = listOf(
        stringResource(R.string.starter_1),
        stringResource(R.string.starter_2),
        stringResource(R.string.starter_3)
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 24.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = VoidColor.Blue.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, VoidColor.BorderGlow)
        ) {
            Text(
                text = stringResource(R.string.app_badge),
                style = TextStyle(
                    fontFamily = CairoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = VoidColor.Cyan
                ),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.conversation_empty_title),
            style = TextStyle(
                fontFamily = CairoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = VoidColor.TextPrimary
            )
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(R.string.conversation_empty_subtitle),
            style = TextStyle(
                fontFamily = CairoFontFamily,
                fontSize = 13.sp,
                color = VoidColor.TextSecondary
            )
        )

        Spacer(modifier = Modifier.height(20.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            starters.forEach { starter ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onStarterClick(starter) },
                    shape = RoundedCornerShape(14.dp),
                    color = VoidColor.Void800,
                    border = BorderStroke(1.dp, VoidColor.BorderSubtle)
                ) {
                    Text(
                        text = starter,
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontSize = 13.sp,
                            color = VoidColor.TextPrimary
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationBubble(message: ConversationMessageEntity) {
    val isUser = message.role == "user"
    val isError = message.status == "error"
    val bgColor = when {
        isUser -> VoidColor.Blue.copy(alpha = 0.22f)
        isError -> VoidColor.Red.copy(alpha = 0.14f)
        else -> VoidColor.Void800
    }
    val borderColor = when {
        isUser -> VoidColor.Blue.copy(alpha = 0.5f)
        isError -> VoidColor.Red.copy(alpha = 0.45f)
        else -> VoidColor.BorderSubtle
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            color = bgColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = message.content,
                    style = TextStyle(
                        fontFamily = CairoFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        color = VoidColor.TextPrimary
                    )
                )
                if (message.actionsSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = message.actionsSummary,
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontSize = 11.sp,
                            color = VoidColor.Cyan
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmationCard(
    state: AgentState.AwaitingConfirmation,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("confirmation_card"),
        shape = RoundedCornerShape(16.dp),
        color = VoidColor.Amber.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, VoidColor.Amber.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = stringResource(R.string.confirm_action_title),
                style = TextStyle(
                    fontFamily = CairoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = VoidColor.Amber
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = state.summary,
                style = TextStyle(
                    fontFamily = CairoFontFamily,
                    fontSize = 13.sp,
                    color = VoidColor.TextPrimary
                )
            )
            state.details.forEach { detail ->
                Text(
                    text = "• $detail",
                    style = TextStyle(
                        fontFamily = CairoFontFamily,
                        fontSize = 12.sp,
                        color = VoidColor.TextSecondary
                    )
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("confirm_action_button")
                ) {
                    Text(stringResource(R.string.confirm_execute), fontFamily = CairoFontFamily)
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("cancel_action_button")
                ) {
                    Text(
                        stringResource(R.string.cancel),
                        fontFamily = CairoFontFamily,
                        color = VoidColor.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceActivityStrip(
    agentState: AgentState,
    voiceState: VoiceState,
    audioLevel: Float,
    onStopSpeaking: () -> Unit
) {
    val showStrip = voiceState is VoiceState.Recording ||
        voiceState is VoiceState.Transcribing ||
        voiceState is VoiceState.Speaking ||
        voiceState is VoiceState.Error ||
        agentState is AgentState.Running

    AnimatedVisibility(visible = showStrip) {
        val color = when {
            voiceState is VoiceState.Recording -> VoidColor.Red
            voiceState is VoiceState.Speaking -> VoidColor.Cyan
            voiceState is VoiceState.Error -> VoidColor.Red
            else -> VoidColor.BlueSoft
        }
        val label = when {
            voiceState is VoiceState.Recording -> stringResource(R.string.voice_listening)
            voiceState is VoiceState.Transcribing -> stringResource(R.string.voice_processing)
            voiceState is VoiceState.Speaking -> stringResource(R.string.voice_speaking, voiceState.providerName)
            voiceState is VoiceState.Error -> voiceState.message
            agentState is AgentState.Running -> agentState.step
            else -> ""
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = color.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (agentState is AgentState.Running || voiceState is VoiceState.Transcribing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = color
                    )
                } else {
                    val pulse by animateFloatAsState(
                        targetValue = 0.8f + (audioLevel * 0.5f),
                        label = "voice_pulse"
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .scale(pulse)
                            .background(color, CircleShape)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = CairoFontFamily,
                        fontSize = 12.sp,
                        color = VoidColor.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )

                if (voiceState is VoiceState.Speaking) {
                    TextButton(
                        onClick = onStopSpeaking,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("stop_speaking_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = stringResource(R.string.stop_speaking),
                            tint = VoidColor.Red,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.stop_speaking),
                            fontFamily = CairoFontFamily,
                            fontSize = 12.sp,
                            color = VoidColor.Red
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MicControlButton(
    voiceState: VoiceState,
    audioLevel: Float,
    sttMode: STTMode,
    hasMicPermission: Boolean,
    onPressStart: () -> Unit,
    onPressEnd: () -> Unit,
    onTapToggle: () -> Unit
) {
    val isRecording = voiceState is VoiceState.Recording
    val bgColor by animateColorAsState(
        targetValue = if (isRecording) VoidColor.Red else VoidColor.Void700,
        label = "mic_color"
    )
    val scale by animateFloatAsState(
        targetValue = if (isRecording) 1.08f + (audioLevel * 0.14f) else 1f,
        label = "mic_scale"
    )

    val desc = when {
        isRecording -> stringResource(R.string.voice_tap_to_stop)
        sttMode == STTMode.PUSH_TO_TALK -> stringResource(R.string.voice_hold_to_talk)
        else -> stringResource(R.string.voice_tap_to_talk)
    }

    val gestureModifier = if (!hasMicPermission || sttMode != STTMode.PUSH_TO_TALK) {
        Modifier.clickable(onClick = onTapToggle)
    } else {
        Modifier.pointerInput(sttMode, hasMicPermission) {
            detectTapGestures(
                onPress = {
                    onPressStart()
                    tryAwaitRelease()
                    onPressEnd()
                }
            )
        }
    }

    Surface(
        modifier = Modifier
            .size(48.dp)
            .scale(scale)
            .then(gestureModifier)
            .testTag("mic_button"),
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(
            1.dp,
            if (isRecording) VoidColor.Red else VoidColor.BorderGlow
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = desc,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun CompactBottomBar(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onOpenSettings: () -> Unit
) {
    NavigationBar(
        containerColor = VoidColor.Void900,
        contentColor = VoidColor.TextPrimary
    ) {
        NavigationBarItem(
            selected = selectedTab == 0,
            onClick = { onSelectTab(0) },
            icon = { Icon(Icons.Default.ChatBubble, contentDescription = stringResource(R.string.nav_assistant)) },
            label = { Text(stringResource(R.string.nav_assistant), fontFamily = CairoFontFamily) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = VoidColor.Cyan,
                selectedTextColor = VoidColor.Cyan,
                indicatorColor = VoidColor.Blue.copy(alpha = 0.18f),
                unselectedIconColor = VoidColor.TextDisabled,
                unselectedTextColor = VoidColor.TextDisabled
            )
        )
        NavigationBarItem(
            selected = selectedTab == 1,
            onClick = { onSelectTab(1) },
            icon = { Icon(Icons.Default.Memory, contentDescription = stringResource(R.string.nav_memory)) },
            label = { Text(stringResource(R.string.nav_memory), fontFamily = CairoFontFamily) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = VoidColor.Cyan,
                selectedTextColor = VoidColor.Cyan,
                indicatorColor = VoidColor.Blue.copy(alpha = 0.18f),
                unselectedIconColor = VoidColor.TextDisabled,
                unselectedTextColor = VoidColor.TextDisabled
            )
        )
        NavigationBarItem(
            selected = false,
            onClick = onOpenSettings,
            icon = { Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.nav_settings)) },
            label = { Text(stringResource(R.string.nav_settings), fontFamily = CairoFontFamily) },
            colors = NavigationBarItemDefaults.colors(
                unselectedIconColor = VoidColor.TextDisabled,
                unselectedTextColor = VoidColor.TextDisabled
            )
        )
    }
}
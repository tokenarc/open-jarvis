package com.openjarvis.ui.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openjarvis.R
import com.openjarvis.agent.AgentState
import com.openjarvis.graphify.nodes.TaskNode
import com.openjarvis.ui.theme.CairoFontFamily
import com.openjarvis.ui.theme.JetBrainsMonoFamily
import com.openjarvis.ui.theme.VoidColor
import com.openjarvis.voice.VoiceManager
import com.openjarvis.voice.VoiceManager.VoiceState
import kotlinx.coroutines.delay

@Composable
fun FloatingOverlayWidget(
    agentState: AgentState,
    voiceManager: VoiceManager?,
    recentTasks: List<TaskNode>,
    suggestions: List<String> = emptyList(),
    onCommand: (String) -> Unit,
    onConfirmPending: () -> Unit = {},
    onCancelPending: () -> Unit = {},
    onExpandedChanged: (Boolean) -> Unit = {},
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    var commandText by remember { mutableStateOf("") }

    val voiceState by voiceManager?.state?.collectAsState()
        ?: remember { mutableStateOf(VoiceState.Idle) }
    val partialTranscript by voiceManager?.partialTranscript?.collectAsState()
        ?: remember { mutableStateOf("") }

    LaunchedEffect(isExpanded) {
        onExpandedChanged(isExpanded)
    }

    LaunchedEffect(voiceState, partialTranscript) {
        if (voiceState is VoiceState.Recording && partialTranscript.isNotBlank()) {
            commandText = partialTranscript
        } else if (voiceState is VoiceState.Result) {
            commandText = (voiceState as VoiceState.Result).text
        }
    }

    AnimatedContent(
        targetState = isExpanded,
        transitionSpec = {
            if (targetState) {
                (expandHorizontally(
                    animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.8f)
                ) + expandVertically(
                    animationSpec = spring(stiffness = 260f, dampingRatio = 0.8f)
                ) + fadeIn(animationSpec = tween(150))) togetherWith fadeOut(animationSpec = tween(100))
            } else {
                fadeIn(animationSpec = tween(150)) togetherWith (shrinkHorizontally() + shrinkVertically() + fadeOut())
            }
        },
        label = "overlay_expand"
    ) { expanded ->
        if (expanded) {
            ExpandedOverlay(
                agentState = agentState,
                voiceState = voiceState,
                voiceManager = voiceManager,
                commandText = commandText,
                onCommandTextChange = { commandText = it },
                recentTasks = recentTasks,
                suggestions = suggestions,
                onSend = {
                    if (commandText.isNotBlank()) {
                        onCommand(commandText)
                        commandText = ""
                        voiceManager?.resetState()
                    }
                },
                onSuggestionClick = { suggestion ->
                    commandText = suggestion
                },
                onVoicePressStart = {
                    voiceManager?.startListening()
                },
                onVoicePressEnd = {
                    val text = voiceManager?.stopListening()
                    if (!text.isNullOrBlank()) {
                        commandText = text
                    }
                },
                onConfirmPending = onConfirmPending,
                onCancelPending = onCancelPending,
                onCollapse = {
                    voiceManager?.stopSpeaking()
                    isExpanded = false
                    onCollapse()
                },
                modifier = modifier
            )
        } else {
            CollapsedPill(
                agentState = agentState,
                voiceState = voiceState,
                onClick = { isExpanded = true },
                modifier = modifier
            )
        }
    }
}

@Composable
private fun CollapsedPill(
    agentState: AgentState,
    voiceState: VoiceState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pill_glow")
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    val statusScale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "status_scale"
    )

    val statusColor = when {
        voiceState is VoiceState.Recording -> VoidColor.Red
        voiceState is VoiceState.Speaking -> VoidColor.Cyan
        agentState is AgentState.Running -> VoidColor.Cyan
        agentState is AgentState.AwaitingConfirmation -> VoidColor.Amber
        agentState is AgentState.Done -> VoidColor.Green
        agentState is AgentState.Error -> VoidColor.Red
        else -> VoidColor.Blue
    }

    Surface(
        modifier = modifier
            .height(48.dp)
            .widthIn(min = 136.dp)
            .testTag("overlay_collapsed_pill")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = VoidColor.Void900.copy(alpha = 0.96f),
        tonalElevation = 4.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawRoundRect(
                    color = statusColor.copy(alpha = glowAlpha),
                    style = Stroke(width = 1.5.dp.toPx()),
                    cornerRadius = CornerRadius(999.dp.toPx())
                )
            }

            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .scale(statusScale)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(color = statusColor)
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = stringResource(R.string.app_name),
                    style = TextStyle(
                        fontFamily = CairoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = VoidColor.TextPrimary
                    )
                )
            }
        }
    }
}

@Composable
private fun ExpandedOverlay(
    agentState: AgentState,
    voiceState: VoiceState,
    voiceManager: VoiceManager?,
    commandText: String,
    onCommandTextChange: (String) -> Unit,
    recentTasks: List<TaskNode>,
    suggestions: List<String> = emptyList(),
    onSend: () -> Unit,
    onSuggestionClick: (String) -> Unit = {},
    onVoicePressStart: () -> Unit,
    onVoicePressEnd: () -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stepText = when (agentState) {
        is AgentState.Running -> agentState.step
        is AgentState.AwaitingConfirmation -> agentState.summary
        is AgentState.Done -> agentState.result
        is AgentState.Error -> agentState.message
        is AgentState.Idle -> ""
    }

    Surface(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .wrapContentHeight(),
        shape = RoundedCornerShape(20.dp),
        color = VoidColor.Void900.copy(alpha = 0.97f),
        border = BorderStroke(1.dp, VoidColor.BorderGlow),
        tonalElevation = 8.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusOrb(state = agentState, voiceState = voiceState)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = VoidColor.TextPrimary
                        )
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (voiceState is VoiceState.Speaking) {
                        TextButton(
                            onClick = { voiceManager?.stopSpeaking() },
                            modifier = Modifier.testTag("overlay_stop_speaking_button")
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
                                color = VoidColor.Red,
                                fontFamily = CairoFontFamily,
                                fontSize = 12.sp
                            )
                        }
                    }

                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("overlay_collapse_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.back),
                            tint = VoidColor.TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            StatusLine(state = agentState, voiceState = voiceState, stepText = stepText)

            if (agentState is AgentState.AwaitingConfirmation) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onConfirmPending,
                        colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.confirm_execute), fontFamily = CairoFontFamily)
                    }
                    OutlinedButton(
                        onClick = onCancelPending,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.cancel), fontFamily = CairoFontFamily, color = VoidColor.TextSecondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = VoidColor.BorderSubtle)
            Spacer(modifier = Modifier.height(12.dp))

            if (suggestions.isNotEmpty() && agentState is AgentState.Idle) {
                SuggestionChips(
                    suggestions = suggestions,
                    onSuggestionClick = onSuggestionClick
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            InputRowWithVoice(
                commandText = commandText,
                onCommandTextChange = onCommandTextChange,
                placeholderText = stringResource(R.string.overlay_placeholder),
                voiceState = voiceState,
                onVoicePressStart = onVoicePressStart,
                onVoicePressEnd = onVoicePressEnd,
                onSend = onSend
            )

            if (recentTasks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = VoidColor.BorderSubtle)
                Spacer(modifier = Modifier.height(8.dp))
                TaskLogWidget(tasks = recentTasks.take(2))
            }
        }
    }
}

@Composable
private fun StatusOrb(state: AgentState, voiceState: VoiceState) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.75f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_scale"
    )

    val color = when {
        voiceState is VoiceState.Recording -> VoidColor.Red
        voiceState is VoiceState.Speaking -> VoidColor.Cyan
        state is AgentState.Idle -> VoidColor.Blue
        state is AgentState.Running -> VoidColor.Cyan
        state is AgentState.AwaitingConfirmation -> VoidColor.Amber
        state is AgentState.Done -> VoidColor.Green
        state is AgentState.Error -> VoidColor.Red
        else -> VoidColor.Blue
    }

    Box(
        modifier = Modifier
            .size(10.dp)
            .scale(scale),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = color)
        }
    }
}

@Composable
private fun StatusLine(state: AgentState, voiceState: VoiceState, stepText: String) {
    val cursorAlpha by rememberInfiniteTransition(label = "cursor").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursor_alpha"
    )

    val textColor = when {
        voiceState is VoiceState.Recording -> VoidColor.Red
        voiceState is VoiceState.Speaking -> VoidColor.Cyan
        state is AgentState.Idle -> VoidColor.TextSecondary
        state is AgentState.Running -> VoidColor.Cyan
        state is AgentState.AwaitingConfirmation -> VoidColor.Amber
        state is AgentState.Done -> VoidColor.Green
        state is AgentState.Error -> VoidColor.Red
        else -> VoidColor.TextSecondary
    }

    val statusText = when {
        voiceState is VoiceState.Recording -> stringResource(R.string.voice_listening)
        voiceState is VoiceState.Speaking -> stringResource(R.string.voice_speaking, voiceState.providerName)
        voiceState is VoiceState.Error -> voiceState.message
        state is AgentState.Idle -> stringResource(R.string.overlay_ready)
        state is AgentState.Running -> stepText
        state is AgentState.AwaitingConfirmation -> stepText
        state is AgentState.Done -> stepText
        state is AgentState.Error -> stepText
        else -> ""
    }

    Row(
        modifier = Modifier.heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = statusText,
            style = TextStyle(
                fontFamily = CairoFontFamily,
                fontSize = 13.sp,
                color = textColor
            ),
            maxLines = 3
        )

        if (state is AgentState.Idle && voiceState is VoiceState.Idle) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(14.dp)
                    .background(VoidColor.Cyan.copy(alpha = cursorAlpha))
            )
        }
    }
}

@Composable
private fun InputRowWithVoice(
    commandText: String,
    onCommandTextChange: (String) -> Unit,
    placeholderText: String,
    voiceState: VoiceState,
    onVoicePressStart: () -> Unit,
    onVoicePressEnd: () -> Unit,
    onSend: () -> Unit
) {
    val isRecording = voiceState is VoiceState.Recording
    val isTranscribing = voiceState is VoiceState.Transcribing

    val scale by animateFloatAsState(
        targetValue = if (isRecording) 1.12f else 1f,
        animationSpec = spring(stiffness = 400f, dampingRatio = 0.55f),
        label = "mic_scale"
    )

    val bgColor by animateColorAsState(
        targetValue = when {
            isRecording -> VoidColor.Red
            isTranscribing -> VoidColor.Amber
            else -> VoidColor.Void700
        },
        animationSpec = tween(200),
        label = "mic_bg"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .scale(scale)
                .testTag("overlay_mic_button")
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            onVoicePressStart()
                            tryAwaitRelease()
                            onVoicePressEnd()
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = bgColor,
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = stringResource(R.string.voice_hold_to_talk),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        BasicTextField(
            value = commandText,
            onValueChange = onCommandTextChange,
            modifier = Modifier
                .weight(1f)
                .background(VoidColor.Void800, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("overlay_command_input"),
            textStyle = TextStyle(
                fontFamily = CairoFontFamily,
                fontSize = 14.sp,
                color = VoidColor.TextPrimary
            ),
            cursorBrush = SolidColor(VoidColor.Cyan),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Send
            ),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            decorationBox = { innerTextField ->
                Box {
                    if (commandText.isEmpty()) {
                        Text(
                            text = placeholderText,
                            style = TextStyle(
                                fontFamily = CairoFontFamily,
                                fontSize = 14.sp,
                                color = VoidColor.TextDisabled
                            )
                        )
                    }
                    innerTextField()
                }
            }
        )

        Spacer(modifier = Modifier.width(8.dp))

        val sendButtonColor = if (commandText.isBlank()) VoidColor.Void700 else VoidColor.Blue

        Surface(
            modifier = Modifier
                .size(48.dp)
                .testTag("overlay_send_button"),
            shape = RoundedCornerShape(12.dp),
            color = sendButtonColor,
            onClick = onSend
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.send),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TaskLogWidget(tasks: List<TaskNode>) {
    Column {
        tasks.forEachIndexed { index, task ->
            var visible by remember { mutableStateOf(false) }

            LaunchedEffect(task.id) {
                delay((index * 60).toLong())
                visible = true
            }

            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically { -16 } + fadeIn()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isFailed = task.result.contains("error", ignoreCase = true) ||
                        task.result.contains("failed", ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(
                                color = if (isFailed) VoidColor.Red else VoidColor.Green,
                                shape = CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = task.command,
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontSize = 12.sp,
                            color = VoidColor.TextSecondary
                        ),
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatRelativeTime(task.timestamp),
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = VoidColor.TextDisabled
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun formatRelativeTime(timestamp: Long): String {
    val diff = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L)
    val minutes = diff / 60000
    return when {
        minutes < 1 -> stringResource(R.string.now)
        minutes < 60 -> "${minutes}m"
        else -> "${minutes / 60}h"
    }
}

@Composable
private fun SuggestionChips(
    suggestions: List<String>,
    onSuggestionClick: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        suggestions.take(3).forEach { suggestion ->
            Surface(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable { onSuggestionClick(suggestion) },
                shape = RoundedCornerShape(16.dp),
                color = VoidColor.Void700,
                border = BorderStroke(1.dp, VoidColor.BorderSubtle)
            ) {
                Text(
                    text = suggestion,
                    maxLines = 1,
                    style = TextStyle(
                        fontFamily = CairoFontFamily,
                        fontSize = 11.sp,
                        color = VoidColor.TextSecondary
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}
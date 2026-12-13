package com.openjarvis.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openjarvis.R
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.graphify.nodes.AppNode
import com.openjarvis.graphify.nodes.ConversationMessageEntity
import com.openjarvis.graphify.nodes.TaskNode
import com.openjarvis.graphify.nodes.UserPreferenceEntity
import com.openjarvis.ui.theme.CairoFontFamily
import com.openjarvis.ui.theme.JetBrainsMonoFamily
import com.openjarvis.ui.theme.VoidColor

@Composable
fun MemoryAndTasksPanel(
    graphifyRepo: GraphifyRepository,
    conversationHistory: List<ConversationMessageEntity>,
    preferences: List<UserPreferenceEntity>,
    recentTasks: List<TaskNode>,
    mostUsedApps: List<AppNode>,
    onDeleteMessage: (Long) -> Unit,
    onDeletePreference: (String) -> Unit,
    onClearHistory: () -> Unit,
    onClearAllMemory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearAllDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        MemoryInsightCard(graphifyRepo = graphifyRepo)

        // Saved User Preferences
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = VoidColor.GlassSurface,
            border = BorderStroke(1.dp, VoidColor.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.saved_preferences),
                    style = TextStyle(
                        fontFamily = CairoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = VoidColor.Cyan
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (preferences.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_saved_preferences),
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontSize = 12.sp,
                            color = VoidColor.TextDisabled
                        )
                    )
                } else {
                    preferences.forEach { pref ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pref.prefKey,
                                    style = TextStyle(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = VoidColor.BlueSoft
                                    )
                                )
                                Text(
                                    text = pref.prefValue,
                                    style = TextStyle(
                                        fontFamily = CairoFontFamily,
                                        fontSize = 13.sp,
                                        color = VoidColor.TextPrimary
                                    )
                                )
                            }
                            IconButton(
                                onClick = { onDeletePreference(pref.prefKey) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("delete_pref_${pref.prefKey}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.clear),
                                    tint = VoidColor.TextDisabled,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Conversation Memory Inspector & Controls
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = VoidColor.GlassSurface,
            border = BorderStroke(1.dp, VoidColor.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.conversation_memory)} (${conversationHistory.size})",
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = VoidColor.Cyan
                        )
                    )
                    if (conversationHistory.isNotEmpty()) {
                        TextButton(
                            onClick = onClearHistory,
                            modifier = Modifier.testTag("clear_history_button")
                        ) {
                            Text(
                                text = stringResource(R.string.clear_chat_history),
                                fontFamily = CairoFontFamily,
                                fontSize = 12.sp,
                                color = VoidColor.Amber
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (conversationHistory.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_conversation_history),
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontSize = 12.sp,
                            color = VoidColor.TextDisabled
                        )
                    )
                } else {
                    conversationHistory.takeLast(8).reversed().forEach { msg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (msg.role == "user") VoidColor.Blue else VoidColor.Cyan)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = msg.content,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = CairoFontFamily,
                                    fontSize = 12.sp,
                                    color = VoidColor.TextSecondary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onDeleteMessage(msg.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.clear),
                                    tint = VoidColor.TextDisabled,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = { showClearAllDialog = true },
                    border = BorderStroke(1.dp, VoidColor.Red.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("clear_all_memory_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        tint = VoidColor.Red,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.clear_all_memory),
                        fontFamily = CairoFontFamily,
                        color = VoidColor.Red
                    )
                }
            }
        }

        // Recent Tasks
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = VoidColor.GlassSurface,
            border = BorderStroke(1.dp, VoidColor.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.recent_tasks),
                    style = TextStyle(
                        fontFamily = CairoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = VoidColor.Cyan
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (recentTasks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_recent_tasks),
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontSize = 12.sp,
                            color = VoidColor.TextDisabled
                        )
                    )
                } else {
                    recentTasks.take(6).forEach { task ->
                        val isSuccess = task.result.contains("success", ignoreCase = true) ||
                            task.result.contains("Opened", ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isSuccess) VoidColor.Green else VoidColor.Red)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = task.command,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = CairoFontFamily,
                                    fontSize = 13.sp,
                                    color = VoidColor.TextPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isSuccess) stringResource(R.string.done) else stringResource(R.string.failed),
                                style = TextStyle(
                                    fontFamily = CairoFontFamily,
                                    fontSize = 11.sp,
                                    color = if (isSuccess) VoidColor.Green else VoidColor.Red
                                )
                            )
                        }
                    }
                }
            }
        }

        if (mostUsedApps.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = VoidColor.GlassSurface,
                border = BorderStroke(1.dp, VoidColor.BorderSubtle)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.quick_apps),
                        style = TextStyle(
                            fontFamily = CairoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = VoidColor.Cyan
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        mostUsedApps.take(4).forEach { app ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = VoidColor.Void800,
                                border = BorderStroke(1.dp, VoidColor.BorderSubtle)
                            ) {
                                Text(
                                    text = app.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = CairoFontFamily,
                                        fontSize = 11.sp,
                                        color = VoidColor.TextSecondary
                                    ),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = VoidColor.Void900,
            title = {
                Text(
                    text = stringResource(R.string.clear_all_memory),
                    color = VoidColor.TextPrimary,
                    fontFamily = CairoFontFamily
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.clear_memory_confirm),
                    color = VoidColor.TextSecondary,
                    fontFamily = CairoFontFamily
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAllDialog = false
                        onClearAllMemory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Red)
                ) {
                    Text(stringResource(R.string.clear_all_memory), fontFamily = CairoFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text(stringResource(R.string.cancel), fontFamily = CairoFontFamily, color = VoidColor.TextSecondary)
                }
            }
        )
    }
}

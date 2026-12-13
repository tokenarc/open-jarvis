package com.openjarvis.ui.onboarding

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openjarvis.R
import com.openjarvis.ui.theme.OpenJarvisTheme
import com.openjarvis.ui.theme.VoidColor
import com.openjarvis.util.LocaleHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class OnboardingActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (isOnboardingComplete()) {
            finish()
            return
        }

        val isRtl = LocaleHelper.isRtl(this)
        setContent {
            OpenJarvisTheme(isRtl = isRtl) {
                OnboardingScreen(onComplete = { finish() })
            }
        }
    }

    private fun isOnboardingComplete(): Boolean {
        val prefs = getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("onboarding_complete", false)
    }
}

@Composable
fun OnboardingScreen(onComplete: () -> Unit) {
    var currentScreen by remember { mutableIntStateOf(0) }
    val context = LocalContext.current

    Scaffold(
        containerColor = VoidColor.Void950
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (currentScreen) {
                0 -> WelcomeScreen(onGetStarted = { currentScreen = 1 })
                1 -> PermissionsScreen(onContinue = { currentScreen = 2 })
                2 -> ProviderScreen(onContinue = { currentScreen = 3 })
                3 -> TryItScreen(
                    onSuccess = {
                        completeOnboarding(context)
                        onComplete()
                    }
                )
                else -> ReadyScreen(
                    onStart = {
                        completeOnboarding(context)
                        onComplete()
                    }
                )
            }

            if (currentScreen in 1..3) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = { currentScreen-- }) {
                        Text(stringResource(R.string.onboarding_back), color = VoidColor.TextDisabled)
                    }
                    TextButton(onClick = { currentScreen++ }) {
                        Text(stringResource(R.string.onboarding_skip), color = VoidColor.TextDisabled)
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeScreen(onGetStarted: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.onboarding_welcome_title),
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            color = VoidColor.Blue,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.onboarding_welcome_subtitle),
            fontSize = 20.sp,
            color = VoidColor.TextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(R.string.onboarding_welcome_body),
            fontSize = 14.sp,
            color = VoidColor.TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(48.dp))

        Button(
            onClick = onGetStarted,
            colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("onboarding_get_started")
        ) {
            Text(
                text = stringResource(R.string.onboarding_get_started),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun ColumnScope.PermissionsScreen(onContinue: () -> Unit) {
    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
        Text(
            text = stringResource(R.string.permission_required),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = VoidColor.TextPrimary
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.permissions_explained),
            fontSize = 14.sp,
            color = VoidColor.TextSecondary
        )

        Spacer(modifier = Modifier.height(24.dp))

        PermissionRow(
            stringResource(R.string.enable_accessibility),
            stringResource(R.string.accessibility_description)
        )
        PermissionRow(
            stringResource(R.string.enable_microphone),
            stringResource(R.string.mic_permission_rationale)
        )
        PermissionRow(
            stringResource(R.string.enable_overlay),
            stringResource(R.string.voice_assistant_sub)
        )

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = onContinue,
            colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.onboarding_continue))
        }
    }
}

@Composable
private fun PermissionRow(title: String, subtitle: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = VoidColor.Void800)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = VoidColor.Cyan,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(title, fontWeight = FontWeight.Medium, color = VoidColor.TextPrimary)
                Text(subtitle, fontSize = 12.sp, color = VoidColor.TextSecondary)
            }
        }
    }
}

@Composable
private fun ColumnScope.ProviderScreen(onContinue: () -> Unit) {
    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
        Text(
            text = stringResource(R.string.section_ai_provider),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = VoidColor.TextPrimary
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.backend_help),
            fontSize = 14.sp,
            color = VoidColor.TextSecondary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProviderCard("Backend Proxy", "Fish Audio + LLM", Modifier.weight(1f))
            ProviderCard("Groq", "Fast Cloud", Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProviderCard("Gemini", "Multilingual", Modifier.weight(1f))
            ProviderCard("Local", "Offline", Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = onContinue,
            colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.onboarding_continue))
        }
    }
}

@Composable
private fun ProviderCard(name: String, subtitle: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = VoidColor.Void800),
        border = BorderStroke(1.dp, VoidColor.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(name, fontWeight = FontWeight.Bold, color = VoidColor.TextPrimary)
            Text(subtitle, fontSize = 12.sp, color = VoidColor.TextDisabled)
        }
    }
}

@Composable
private fun ColumnScope.TryItScreen(onSuccess: () -> Unit) {
    var command by remember { mutableStateOf("") }
    var isRunning by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val sampleStarter = stringResource(R.string.starter_1)

    LaunchedEffect(sampleStarter) {
        if (command.isEmpty()) command = sampleStarter
    }

    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
        Text(
            text = stringResource(R.string.conversation_empty_title),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = VoidColor.TextPrimary
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = VoidColor.Blue,
                unfocusedBorderColor = VoidColor.BorderSubtle
            ),
            placeholder = { Text(stringResource(R.string.command_hint)) }
        )

        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(VoidColor.Void900, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (isRunning) {
                CircularProgressIndicator(color = VoidColor.Blue)
            } else {
                Text(
                    stringResource(R.string.conversation_empty_subtitle),
                    color = VoidColor.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                isRunning = true
                coroutineScope.launch {
                    delay(400)
                    isRunning = false
                    onSuccess()
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = !isRunning
        ) {
            Text(stringResource(R.string.onboarding_start))
        }
    }
}

@Composable
private fun ReadyScreen(onStart: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = VoidColor.Blue,
            modifier = Modifier.size(64.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = stringResource(R.string.jarvis_active),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = VoidColor.TextPrimary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onStart,
            colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(
                text = stringResource(R.string.onboarding_start),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
        }
    }
}

private fun completeOnboarding(context: Context) {
    context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        .edit()
        .putBoolean("onboarding_complete", true)
        .apply()
}
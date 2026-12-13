package com.openjarvis.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.openjarvis.R
import com.openjarvis.accessibility.JarvisAccessibilityService
import com.openjarvis.agent.AgentCore
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.llm.UniversalAdapter
import com.openjarvis.ui.dashboard.DashboardScreen
import com.openjarvis.ui.theme.CairoFontFamily
import com.openjarvis.ui.theme.OpenJarvisTheme
import com.openjarvis.ui.theme.VoidColor
import com.openjarvis.util.LocaleHelper
import com.openjarvis.voice.VoiceManager

class MainActivity : ComponentActivity() {

    private lateinit var graphifyRepo: GraphifyRepository
    private lateinit var voiceManager: VoiceManager
    private lateinit var agentCore: AgentCore
    private lateinit var universalAdapter: UniversalAdapter
    private var appliedLanguage: String = LocaleHelper.LANG_ARABIC

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        appliedLanguage = LocaleHelper.getLanguage(this)
        graphifyRepo = GraphifyRepository(this)
        voiceManager = VoiceManager(this).apply { initialize() }
        agentCore = AgentCore(this, voiceManager)
        universalAdapter = UniversalAdapter(this)

        setContent {
            val isRtl = LocaleHelper.isRtl(this)
            OpenJarvisTheme(isRtl = isRtl) {
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current

                var accessibilityEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled()) }
                var overlayEnabled by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
                var hasMicPermission by remember { mutableStateOf(checkMicPermission()) }
                var isAiConfigured by remember { mutableStateOf(universalAdapter.hasAnyLlmConfiguration()) }
                var continueWithoutAllPermissions by remember { mutableStateOf(false) }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasMicPermission = granted
                    if (!granted) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.mic_permission_denied),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            accessibilityEnabled = isAccessibilityServiceEnabled()
                            overlayEnabled = Settings.canDrawOverlays(context)
                            hasMicPermission = checkMicPermission()
                            isAiConfigured = universalAdapter.hasAnyLlmConfiguration()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                if ((!accessibilityEnabled || !overlayEnabled) && !continueWithoutAllPermissions) {
                    PermissionScreen(
                        accessibilityEnabled = accessibilityEnabled,
                        overlayEnabled = overlayEnabled,
                        micEnabled = hasMicPermission,
                        onEnableAccessibility = { startAccessibilitySettings() },
                        onEnableOverlay = { startOverlaySettings() },
                        onEnableMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onContinueToAssistant = { continueWithoutAllPermissions = true }
                    )
                } else {
                    DashboardScreen(
                        agentCore = agentCore,
                        voiceManager = voiceManager,
                        graphifyRepo = graphifyRepo,
                        accessibilityEnabled = accessibilityEnabled,
                        hasMicPermission = hasMicPermission,
                        isAiConfigured = isAiConfigured,
                        onRequestMicPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onStartOverlay = { startOverlayService() },
                        onOpenSettings = { openSettings() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val currentLang = LocaleHelper.getLanguage(this)
        if (currentLang != appliedLanguage) {
            recreate()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceManager.release()
    }

    private fun checkMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val componentName = ComponentName(this, JarvisAccessibilityService::class.java)
        return enabledServices.contains(componentName.flattenToString())
    }

    private fun startAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun startOverlaySettings() {
        startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
        )
    }

    private fun startOverlayService() {
        if (!Settings.canDrawOverlays(this)) {
            startOverlaySettings()
            return
        }
        OverlayService.start(this)
        Toast.makeText(this, getString(R.string.jarvis_active), Toast.LENGTH_SHORT).show()
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }
}

@Composable
fun PermissionScreen(
    accessibilityEnabled: Boolean,
    overlayEnabled: Boolean,
    micEnabled: Boolean,
    onEnableAccessibility: () -> Unit,
    onEnableOverlay: () -> Unit,
    onEnableMic: () -> Unit,
    onContinueToAssistant: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = VoidColor.Void950
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.permission_required),
                    style = MaterialTheme.typography.headlineMedium,
                    fontFamily = CairoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = VoidColor.TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.permissions_explained),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = CairoFontFamily,
                    color = VoidColor.TextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(28.dp))

                if (!accessibilityEnabled) {
                    Button(
                        onClick = onEnableAccessibility,
                        colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("enable_accessibility_button")
                    ) {
                        Text(stringResource(R.string.enable_accessibility), fontFamily = CairoFontFamily)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (!overlayEnabled) {
                    Button(
                        onClick = onEnableOverlay,
                        colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("enable_overlay_button")
                    ) {
                        Text(stringResource(R.string.enable_overlay), fontFamily = CairoFontFamily)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (!micEnabled) {
                    OutlinedButton(
                        onClick = onEnableMic,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("enable_mic_button")
                    ) {
                        Text(
                            stringResource(R.string.enable_microphone),
                            fontFamily = CairoFontFamily,
                            color = VoidColor.Cyan
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(
                    onClick = onContinueToAssistant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("continue_to_assistant_button")
                ) {
                    Text(
                        text = stringResource(R.string.continue_to_assistant),
                        fontFamily = CairoFontFamily,
                        color = VoidColor.TextSecondary
                    )
                }
            }
        }
    }
}
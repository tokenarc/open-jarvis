package com.openjarvis.ui.settings

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.openjarvis.R
import com.openjarvis.accessibility.JarvisAccessibilityService
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.llm.UniversalAdapter
import com.openjarvis.ui.theme.CairoFontFamily
import com.openjarvis.ui.theme.VoidColor
import com.openjarvis.util.LocaleHelper
import com.openjarvis.voice.FishAudioProvider
import com.openjarvis.voice.STTMode
import com.openjarvis.voice.SttLanguage
import com.openjarvis.voice.TtsVoice
import com.openjarvis.voice.VoiceManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    universalAdapter: UniversalAdapter,
    voiceManager: VoiceManager,
    graphifyRepo: GraphifyRepository,
    onNavigateBack: () -> Unit,
    onLanguageChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // UI Language
    var uiLanguage by remember { mutableStateOf(LocaleHelper.getLanguage(context)) }

    // Backend Proxy
    var backendUrl by remember { mutableStateOf(voiceManager.getBackendBaseUrl()) }
    var clientToken by remember { mutableStateOf(voiceManager.getClientAuthToken()) }
    var showClientToken by remember { mutableStateOf(false) }

    // AI Brain Provider & System Prompt
    var selectedProvider by remember { mutableStateOf(universalAdapter.getProviderName()) }
    var baseUrl by remember { mutableStateOf(universalAdapter.getBaseUrl()) }
    var apiKey by remember { mutableStateOf(universalAdapter.getApiKey()) }
    var model by remember {
        mutableStateOf(
            universalAdapter.getModel().ifBlank { UniversalAdapter.getDefaultModel(selectedProvider) }
        )
    }
    var systemPrompt by remember { mutableStateOf(universalAdapter.getSystemPrompt()) }
    var showApiKey by remember { mutableStateOf(false) }
    var showProviderDropdown by remember { mutableStateOf(false) }
    var testState by remember { mutableStateOf<TestState>(TestState.Idle) }

    // Fish Audio & Voice Output
    var voiceEnabled by remember { mutableStateOf(voiceManager.isVoiceEnabled()) }
    var speakResults by remember { mutableStateOf(voiceManager.isSpeakResultsEnabled()) }
    var ttsProviderId by remember { mutableStateOf(voiceManager.getSelectedTtsProviderId()) }
    var directFishToken by remember { mutableStateOf(voiceManager.getDirectFishToken()) }
    var showFishToken by remember { mutableStateOf(false) }
    var fishModel by remember { mutableStateOf(voiceManager.getFishModel()) }
    var fishVoiceId by remember { mutableStateOf(voiceManager.getFishVoiceId()) }
    var fishVoiceName by remember { mutableStateOf(voiceManager.getFishVoiceName()) }
    var streamingEnabled by remember { mutableStateOf(voiceManager.isStreamingEnabled()) }
    var speechSpeed by remember { mutableFloatStateOf(voiceManager.getSpeechRate()) }
    var volumeDb by remember { mutableFloatStateOf(voiceManager.getVolumeDb()) }
    var loadedVoices by remember { mutableStateOf(FishAudioProvider.DEFAULT_ARABIC_VOICES) }
    var loadingVoices by remember { mutableStateOf(false) }
    var voiceTestStatus by remember { mutableStateOf<String?>(null) }

    // STT
    var sttLanguage by remember { mutableStateOf(voiceManager.getSttLanguage()) }
    var sttMode by remember { mutableStateOf(voiceManager.getSTTMode()) }

    // Toast
    var savedVisible by remember { mutableStateOf(false) }

    LaunchedEffect(savedVisible) {
        if (savedVisible) {
            delay(1800)
            savedVisible = false
        }
    }

    fun persistAllSettings() {
        voiceManager.setBackendBaseUrl(backendUrl)
        voiceManager.setClientAuthToken(clientToken)
        voiceManager.setDirectFishToken(directFishToken)
        voiceManager.setVoiceEnabled(voiceEnabled)
        voiceManager.setSpeakResultsEnabled(speakResults)
        voiceManager.setSelectedTtsProviderId(ttsProviderId)
        voiceManager.setFishModel(fishModel)
        voiceManager.setFishVoice(fishVoiceId, fishVoiceName)
        voiceManager.setStreamingEnabled(streamingEnabled)
        voiceManager.setSpeechRate(speechSpeed)
        voiceManager.setVolumeDb(volumeDb)
        voiceManager.setSttLanguage(sttLanguage)
        voiceManager.setSTTMode(sttMode)

        universalAdapter.saveSettings(selectedProvider, baseUrl, apiKey, model)
        universalAdapter.saveSystemPrompt(systemPrompt)
        savedVisible = true
    }

    val accessibilityEnabled = remember(savedVisible) {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val cn = ComponentName(context, JarvisAccessibilityService::class.java)
        enabled.contains(cn.flattenToString())
    }
    val overlayEnabled = remember(savedVisible) { Settings.canDrawOverlays(context) }
    val micEnabled = remember(savedVisible) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidColor.Void950)
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SettingsHeader(onNavigateBack = onNavigateBack)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Language & RTL
                SectionLabel(stringResource(R.string.section_language))
                SettingsChoiceChipRow(
                    options = listOf(
                        LocaleHelper.LANG_ARABIC to stringResource(R.string.lang_arabic_egypt),
                        LocaleHelper.LANG_ENGLISH to stringResource(R.string.lang_english)
                    ),
                    selectedKey = uiLanguage,
                    onSelect = { newLang ->
                        if (newLang != uiLanguage) {
                            uiLanguage = newLang
                            universalAdapter.setPreferredUiLanguage(newLang)
                            onLanguageChanged(newLang)
                        }
                    }
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 2. Secure Backend Proxy
                SectionLabel(stringResource(R.string.section_backend))
                Text(
                    text = stringResource(R.string.backend_help),
                    style = TextStyle(fontFamily = CairoFontFamily, fontSize = 12.sp, color = VoidColor.TextSecondary)
                )
                SettingsTextField(
                    value = backendUrl,
                    onValueChange = { backendUrl = it },
                    label = stringResource(R.string.backend_url),
                    placeholder = stringResource(R.string.backend_url_hint),
                    modifier = Modifier.testTag("backend_url_input")
                )
                SettingsTextField(
                    value = clientToken,
                    onValueChange = { clientToken = it },
                    label = stringResource(R.string.client_auth_token),
                    isSecret = true,
                    secretVisible = showClientToken,
                    onToggleSecret = { showClientToken = !showClientToken },
                    modifier = Modifier.testTag("client_token_input")
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 3. AI Brain & System Prompt
                SectionLabel(stringResource(R.string.section_ai_provider))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showProviderDropdown = !showProviderDropdown },
                    shape = RoundedCornerShape(14.dp),
                    color = VoidColor.Void900,
                    border = BorderStroke(1.dp, VoidColor.BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedProvider,
                            style = TextStyle(
                                fontFamily = CairoFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = VoidColor.TextPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = VoidColor.TextSecondary
                        )
                    }
                }

                AnimatedVisibility(visible = showProviderDropdown) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VoidColor.Void800,
                        border = BorderStroke(1.dp, VoidColor.BorderSubtle)
                    ) {
                        Column {
                            UniversalAdapter.AVAILABLE_PROVIDERS.forEach { provider ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedProvider = provider
                                            model = UniversalAdapter.getDefaultModel(provider)
                                            showProviderDropdown = false
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = provider,
                                        color = if (provider == selectedProvider) VoidColor.Cyan else VoidColor.TextPrimary,
                                        fontFamily = CairoFontFamily,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (provider == selectedProvider) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = VoidColor.Cyan)
                                    }
                                }
                            }
                        }
                    }
                }

                if (selectedProvider == "Custom" || selectedProvider == "Ollama (Local)") {
                    SettingsTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = stringResource(R.string.base_url)
                    )
                }

                if (selectedProvider != "Open Jarvis Backend" &&
                    selectedProvider != "Ollama (Local)" &&
                    selectedProvider != "Local (LlamaCpp)"
                ) {
                    SettingsTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = stringResource(R.string.api_key),
                        isSecret = true,
                        secretVisible = showApiKey,
                        onToggleSecret = { showApiKey = !showApiKey }
                    )
                }

                SettingsTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = stringResource(R.string.model_name)
                )

                SettingsTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    label = stringResource(R.string.system_prompt_label),
                    singleLine = false,
                    minLines = 3
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = {
                            systemPrompt = UniversalAdapter.DEFAULT_ARABIC_SYSTEM_PROMPT
                            universalAdapter.resetSystemPrompt()
                        }
                    ) {
                        Text(stringResource(R.string.reset_system_prompt), fontFamily = CairoFontFamily, color = VoidColor.TextSecondary)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = { persistAllSettings() },
                        colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("save_settings_button")
                    ) {
                        Text(stringResource(R.string.save_settings), fontFamily = CairoFontFamily)
                    }
                }

                OutlinedButton(
                    onClick = {
                        persistAllSettings()
                        testState = TestState.Loading
                        coroutineScope.launch {
                            val result = universalAdapter.testConnection()
                            testState = result.fold(
                                onSuccess = { ms -> TestState.Success(ms) },
                                onFailure = { err -> TestState.Error(err.message ?: "Error") }
                            )
                        }
                    },
                    border = BorderStroke(1.dp, VoidColor.BorderGlow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("test_connection_button")
                ) {
                    when (val s = testState) {
                        is TestState.Idle -> Text(stringResource(R.string.test_connection), fontFamily = CairoFontFamily, color = VoidColor.Cyan)
                        is TestState.Loading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = VoidColor.Cyan)
                        is TestState.Success -> Text(stringResource(R.string.connection_ok, s.ms), fontFamily = CairoFontFamily, color = VoidColor.Green)
                        is TestState.Error -> Text(stringResource(R.string.connection_failed, s.message), fontFamily = CairoFontFamily, color = VoidColor.Red)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 4. Fish Audio TTS & Voice Output
                SectionLabel(stringResource(R.string.section_fish_audio))
                SettingsToggleCard(
                    title = stringResource(R.string.voice_assistant),
                    subtitle = stringResource(R.string.voice_assistant_sub),
                    checked = voiceEnabled,
                    onCheckedChange = {
                        voiceEnabled = it
                        voiceManager.setVoiceEnabled(it)
                    }
                )
                SettingsToggleCard(
                    title = stringResource(R.string.speak_results),
                    subtitle = stringResource(R.string.speak_results_sub),
                    checked = speakResults,
                    onCheckedChange = {
                        speakResults = it
                        voiceManager.setSpeakResultsEnabled(it)
                    }
                )
                Text(
                    text = stringResource(R.string.tts_provider_label),
                    style = TextStyle(fontFamily = CairoFontFamily, fontSize = 12.sp, color = VoidColor.TextSecondary)
                )
                SettingsChoiceChipRow(
                    options = listOf(
                        VoiceManager.PROVIDER_FISH_AUDIO to stringResource(R.string.tts_provider_fish),
                        VoiceManager.PROVIDER_ANDROID_TTS to stringResource(R.string.tts_provider_android)
                    ),
                    selectedKey = ttsProviderId,
                    onSelect = {
                        ttsProviderId = it
                        voiceManager.setSelectedTtsProviderId(it)
                    }
                )

                SettingsTextField(
                    value = fishVoiceId,
                    onValueChange = {
                        fishVoiceId = it
                        fishVoiceName = it.ifBlank { "Default Arabic Voice" }
                    },
                    label = stringResource(R.string.fish_voice_id),
                    modifier = Modifier.testTag("fish_voice_id_input")
                )
                SettingsTextField(
                    value = fishModel,
                    onValueChange = { fishModel = it },
                    label = stringResource(R.string.fish_model_label)
                )
                SettingsTextField(
                    value = directFishToken,
                    onValueChange = { directFishToken = it },
                    label = stringResource(R.string.fish_direct_token),
                    isSecret = true,
                    secretVisible = showFishToken,
                    onToggleSecret = { showFishToken = !showFishToken }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            persistAllSettings()
                            loadingVoices = true
                            coroutineScope.launch {
                                val res = voiceManager.fetchFishVoices()
                                loadingVoices = false
                                res.onSuccess { voices ->
                                    loadedVoices = voices
                                    voiceTestStatus = context.getString(R.string.voices_loaded, voices.size)
                                }.onFailure { err ->
                                    voiceTestStatus = err.message
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (loadingVoices) stringResource(R.string.loading_voices)
                            else stringResource(R.string.load_arabic_voices),
                            fontFamily = CairoFontFamily,
                            fontSize = 12.sp,
                            color = VoidColor.Cyan
                        )
                    }

                    val sampleArabic = stringResource(R.string.fish_test_sample)
                    Button(
                        onClick = {
                            persistAllSettings()
                            voiceTestStatus = null
                            coroutineScope.launch {
                                val res = if (ttsProviderId == VoiceManager.PROVIDER_FISH_AUDIO) {
                                    voiceManager.testFishAudioVoice(sampleArabic, sttLanguage.bcp47)
                                } else {
                                    voiceManager.testFallbackVoice(sampleArabic, sttLanguage.bcp47)
                                }
                                voiceTestStatus = res.fold(
                                    onSuccess = { ms -> context.getString(R.string.voice_test_ok, ms) },
                                    onFailure = { err -> context.getString(R.string.voice_test_failed, err.message ?: "") }
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VoidColor.Blue),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("test_arabic_voice_button")
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.test_arabic_voice), fontFamily = CairoFontFamily, fontSize = 12.sp)
                    }
                }

                voiceTestStatus?.let { status ->
                    Text(
                        text = status,
                        style = TextStyle(fontFamily = CairoFontFamily, fontSize = 12.sp, color = VoidColor.Cyan)
                    )
                }

                // Voice Picker Cards
                loadedVoices.forEach { voice: TtsVoice ->
                    val isSelected = voice.id == fishVoiceId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (!voice.isCustom) {
                                    fishVoiceId = voice.id
                                }
                                fishVoiceName = voice.name
                                voiceManager.setFishVoice(fishVoiceId, fishVoiceName)
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) VoidColor.Blue.copy(alpha = 0.16f) else VoidColor.Void900,
                        border = BorderStroke(1.dp, if (isSelected) VoidColor.Blue else VoidColor.BorderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "${voice.name} (${voice.dialect})",
                                style = TextStyle(
                                    fontFamily = CairoFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = if (isSelected) VoidColor.Cyan else VoidColor.TextPrimary
                                )
                            )
                            if (voice.description.isNotBlank()) {
                                Text(
                                    text = voice.description,
                                    style = TextStyle(fontFamily = CairoFontFamily, fontSize = 11.sp, color = VoidColor.TextDisabled)
                                )
                            }
                        }
                    }
                }

                SettingsToggleCard(
                    title = stringResource(R.string.streaming_audio),
                    subtitle = stringResource(R.string.streaming_audio_sub),
                    checked = streamingEnabled,
                    onCheckedChange = {
                        streamingEnabled = it
                        voiceManager.setStreamingEnabled(it)
                    }
                )

                Text(
                    text = stringResource(R.string.speech_speed, speechSpeed),
                    style = TextStyle(fontFamily = CairoFontFamily, fontSize = 12.sp, color = VoidColor.TextSecondary)
                )
                Slider(
                    value = speechSpeed,
                    onValueChange = { speechSpeed = it },
                    onValueChangeFinished = { voiceManager.setSpeechRate(speechSpeed) },
                    valueRange = 0.6f..1.6f
                )

                Text(
                    text = stringResource(R.string.speech_volume, volumeDb),
                    style = TextStyle(fontFamily = CairoFontFamily, fontSize = 12.sp, color = VoidColor.TextSecondary)
                )
                Slider(
                    value = volumeDb,
                    onValueChange = { volumeDb = it },
                    onValueChangeFinished = { voiceManager.setVolumeDb(volumeDb) },
                    valueRange = -10f..10f
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 5. Speech Recognition (STT)
                SectionLabel(stringResource(R.string.section_stt))
                Text(
                    text = stringResource(R.string.stt_language_label),
                    style = TextStyle(fontFamily = CairoFontFamily, fontSize = 12.sp, color = VoidColor.TextSecondary)
                )
                SettingsChoiceChipRow(
                    options = SttLanguage.entries.map { lang ->
                        lang.bcp47 to if (uiLanguage == LocaleHelper.LANG_ARABIC) lang.labelAr else lang.labelEn
                    },
                    selectedKey = sttLanguage.bcp47,
                    onSelect = { code ->
                        val lang = SttLanguage.fromCode(code)
                        sttLanguage = lang
                        voiceManager.setSttLanguage(lang)
                    }
                )

                SettingsChoiceChipRow(
                    options = listOf(
                        STTMode.PUSH_TO_TALK.name to stringResource(R.string.stt_mode_ptt),
                        STTMode.AUTO_VAD.name to stringResource(R.string.stt_mode_vad)
                    ),
                    selectedKey = sttMode.name,
                    onSelect = { modeName ->
                        val mode = STTMode.valueOf(modeName)
                        sttMode = mode
                        voiceManager.setSTTMode(mode)
                    }
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 6. Permissions
                SectionLabel(stringResource(R.string.section_permissions))
                PermissionStatusRow(
                    title = stringResource(R.string.enable_accessibility),
                    granted = accessibilityEnabled,
                    onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                )
                PermissionStatusRow(
                    title = stringResource(R.string.enable_overlay),
                    granted = overlayEnabled,
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    }
                )
                PermissionStatusRow(
                    title = stringResource(R.string.enable_microphone),
                    granted = micEnabled,
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        )
                    }
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 7. Memory & Privacy
                SectionLabel(stringResource(R.string.section_memory))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            coroutineScope.launch {
                                graphifyRepo.clearConversationHistory()
                                savedVisible = true
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.clear_chat_history), fontFamily = CairoFontFamily, fontSize = 12.sp, color = VoidColor.Amber)
                    }
                    OutlinedButton(
                        onClick = {
                            coroutineScope.launch {
                                graphifyRepo.clearAllMemory()
                                savedVisible = true
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.clear_all_memory), fontFamily = CairoFontFamily, fontSize = 12.sp, color = VoidColor.Red)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 8. About
                SectionLabel(stringResource(R.string.section_about))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = VoidColor.GlassSurface,
                    border = BorderStroke(1.dp, VoidColor.BorderSubtle)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.about_version), color = VoidColor.TextSecondary, fontFamily = CairoFontFamily)
                            Text("1.1.0 (Arabic Voice Agent)", color = VoidColor.TextPrimary, fontFamily = CairoFontFamily)
                        }
                        HorizontalDivider(color = VoidColor.BorderSubtle)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.about_target), color = VoidColor.TextSecondary, fontFamily = CairoFontFamily)
                            Text("Galaxy Tab A SM-T585 (API 26+)", color = VoidColor.TextPrimary, fontFamily = CairoFontFamily)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(40.dp))
            }
        }

        SavedBadgeOverlay(
            visible = savedVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        )
    }
}

sealed class TestState {
    data object Idle : TestState()
    data object Loading : TestState()
    data class Success(val ms: Long) : TestState()
    data class Error(val message: String) : TestState()
}
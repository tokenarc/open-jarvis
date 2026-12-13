package com.openjarvis.voice

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.openjarvis.util.SecurePrefsHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Unified VoiceManager orchestrating:
 * - Independent Arabic/English Speech Recognition (ar-EG default)
 * - Fish Audio primary TTS + Android TTS automatic fallback
 * - Secure EncryptedSharedPreferences persistence for voice/backend settings
 */
class VoiceManager(private val context: Context) {

    companion object {
        private const val TAG = "VoiceManager"
        private const val PREFS_NAME = "voice_prefs"

        private const val KEY_VOICE_ENABLED = "voice_enabled"
        private const val KEY_STT_MODE = "stt_mode"
        private const val KEY_STT_LANGUAGE = "stt_language"
        private const val KEY_SPEAK_RESULTS = "speak_results"
        private const val KEY_TTS_PROVIDER = "tts_provider"
        private const val KEY_FISH_VOICE_ID = "fish_voice_id"
        private const val KEY_FISH_VOICE_NAME = "fish_voice_name"
        private const val KEY_FISH_MODEL = "fish_model"
        private const val KEY_TTS_SPEED = "tts_speed"
        private const val KEY_TTS_VOLUME_DB = "tts_volume_db"
        private const val KEY_TTS_STREAMING = "tts_streaming"
        private const val KEY_BACKEND_URL = "backend_base_url"
        private const val KEY_CLIENT_TOKEN = "client_auth_token"
        private const val KEY_DIRECT_FISH_TOKEN = "direct_fish_token"

        const val PROVIDER_FISH_AUDIO = "fish_audio"
        const val PROVIDER_ANDROID_TTS = "android_tts"
    }

    private val prefs: SharedPreferences = SecurePrefsHelper.get(context, PREFS_NAME)

    private val sttEngine: STTEngine = AndroidSTTEngine(context)
    private val fishProvider = FishAudioProvider(context)
    private val androidFallbackProvider = AndroidTtsFallbackProvider(context)

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var speakJob: Job? = null

    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _activeTtsLabel = MutableStateFlow("Fish Audio")
    val activeTtsLabel: StateFlow<String> = _activeTtsLabel.asStateFlow()

    private val _lastFallbackNotice = MutableStateFlow<String?>(null)
    val lastFallbackNotice: StateFlow<String?> = _lastFallbackNotice.asStateFlow()

    sealed class VoiceState {
        object Idle : VoiceState()
        object Recording : VoiceState()
        object Transcribing : VoiceState()
        data class Result(val text: String) : VoiceState()
        data class Speaking(val providerName: String) : VoiceState()
        data class Error(val message: String, val type: SttError.Type? = null) : VoiceState()
    }

    init {
        sttEngine.setLanguage(getSttLanguage())
        scope.launch {
            sttEngine.audioLevelState.collect { level ->
                _audioLevel.value = level
            }
        }
        scope.launch {
            sttEngine.partialTextState.collect { partial ->
                _partialTranscript.value = partial
            }
        }
    }

    fun initialize() {
        sttEngine.setLanguage(getSttLanguage())
    }

    fun isVoiceEnabled(): Boolean = prefs.getBoolean(KEY_VOICE_ENABLED, true)

    fun setVoiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOICE_ENABLED, enabled).apply()
    }

    fun getSTTMode(): STTMode {
        val mode = prefs.getString(KEY_STT_MODE, STTMode.PUSH_TO_TALK.name)
        return runCatching { STTMode.valueOf(mode ?: STTMode.PUSH_TO_TALK.name) }
            .getOrDefault(STTMode.PUSH_TO_TALK)
    }

    fun setSTTMode(mode: STTMode) {
        prefs.edit().putString(KEY_STT_MODE, mode.name).apply()
    }

    fun getSttLanguage(): SttLanguage {
        val code = prefs.getString(KEY_STT_LANGUAGE, SttLanguage.AR_EG.bcp47)
        return SttLanguage.fromCode(code)
    }

    fun setSttLanguage(language: SttLanguage) {
        prefs.edit().putString(KEY_STT_LANGUAGE, language.bcp47).apply()
        sttEngine.setLanguage(language)
    }

    fun isSpeakResultsEnabled(): Boolean = prefs.getBoolean(KEY_SPEAK_RESULTS, true)

    fun setSpeakResultsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SPEAK_RESULTS, enabled).apply()
    }

    fun getSelectedTtsProviderId(): String =
        prefs.getString(KEY_TTS_PROVIDER, PROVIDER_FISH_AUDIO) ?: PROVIDER_FISH_AUDIO

    fun setSelectedTtsProviderId(providerId: String) {
        prefs.edit().putString(KEY_TTS_PROVIDER, providerId).apply()
    }

    fun getSpeechRate(): Float = prefs.getFloat(KEY_TTS_SPEED, 1.0f)

    fun setSpeechRate(rate: Float) {
        prefs.edit().putFloat(KEY_TTS_SPEED, rate.coerceIn(0.5f, 2.0f)).apply()
    }

    fun getVolumeDb(): Float = prefs.getFloat(KEY_TTS_VOLUME_DB, 0.0f)

    fun setVolumeDb(volumeDb: Float) {
        prefs.edit().putFloat(KEY_TTS_VOLUME_DB, volumeDb.coerceIn(-20.0f, 20.0f)).apply()
    }

    fun getFishVoiceId(): String = prefs.getString(KEY_FISH_VOICE_ID, "") ?: ""

    fun getFishVoiceName(): String =
        prefs.getString(KEY_FISH_VOICE_NAME, "Default Egyptian Arabic") ?: "Default Egyptian Arabic"

    fun setFishVoice(id: String, name: String) {
        prefs.edit()
            .putString(KEY_FISH_VOICE_ID, id.trim())
            .putString(KEY_FISH_VOICE_NAME, name.trim())
            .apply()
    }

    fun getFishModel(): String = prefs.getString(KEY_FISH_MODEL, "s2-pro") ?: "s2-pro"

    fun setFishModel(model: String) {
        prefs.edit().putString(KEY_FISH_MODEL, model.trim().ifBlank { "s2-pro" }).apply()
    }

    fun isStreamingEnabled(): Boolean = prefs.getBoolean(KEY_TTS_STREAMING, true)

    fun setStreamingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS_STREAMING, enabled).apply()
    }

    fun getBackendBaseUrl(): String = prefs.getString(KEY_BACKEND_URL, "") ?: ""

    fun setBackendBaseUrl(url: String) {
        prefs.edit().putString(KEY_BACKEND_URL, url.trim()).apply()
    }

    fun getClientAuthToken(): String = prefs.getString(KEY_CLIENT_TOKEN, "") ?: ""

    fun setClientAuthToken(token: String) {
        prefs.edit().putString(KEY_CLIENT_TOKEN, token.trim()).apply()
    }

    fun getDirectFishToken(): String = prefs.getString(KEY_DIRECT_FISH_TOKEN, "") ?: ""

    fun setDirectFishToken(token: String) {
        prefs.edit().putString(KEY_DIRECT_FISH_TOKEN, token.trim()).apply()
    }

    fun hasFishAudioConfiguration(): Boolean {
        return getBackendBaseUrl().isNotBlank() || getDirectFishToken().isNotBlank()
    }

    fun buildTtsConfig(): TtsConfig {
        return TtsConfig(
            voiceId = getFishVoiceId(),
            speed = getSpeechRate(),
            volumeDb = getVolumeDb(),
            model = getFishModel(),
            useStreaming = isStreamingEnabled(),
            backendBaseUrl = getBackendBaseUrl(),
            clientAuthToken = getClientAuthToken(),
            directApiToken = getDirectFishToken()
        )
    }

    fun startListening(onRecognized: ((String) -> Unit)? = null) {
        if (!isVoiceEnabled()) {
            _state.value = VoiceState.Error("Voice assistant is disabled in settings")
            return
        }

        stopSpeaking()
        sttEngine.setLanguage(getSttLanguage())
        _partialTranscript.value = ""
        _state.value = VoiceState.Recording

        sttEngine.startListening(
            onPartial = { partial ->
                _partialTranscript.value = partial
            },
            onResult = { text ->
                if (!text.isNullOrBlank()) {
                    _partialTranscript.value = text
                    _state.value = VoiceState.Result(text)
                    onRecognized?.invoke(text)
                } else {
                    _state.value = VoiceState.Error(
                        message = "No speech detected",
                        type = SttError.Type.NO_SPEECH_OR_NOISE
                    )
                }
            },
            onError = { err ->
                _state.value = VoiceState.Error(err.message, err.type)
            }
        )
    }

    fun stopListening(): String? {
        val text = sttEngine.stop()
        _state.value = if (!text.isNullOrBlank()) {
            _partialTranscript.value = text
            VoiceState.Result(text)
        } else {
            VoiceState.Idle
        }
        return text
    }

    fun startListeningWithVAD(onRecognized: ((String) -> Unit)? = null) {
        startListening(onRecognized)
    }

    fun speak(text: String, languageCode: String? = null) {
        if (!isSpeakResultsEnabled() || text.isBlank()) return

        val resolvedLang = languageCode ?: detectLanguageTag(text)
        val config = buildTtsConfig()
        val preferFish = getSelectedTtsProviderId() == PROVIDER_FISH_AUDIO

        speakJob?.cancel()
        speakJob = scope.launch {
            _lastFallbackNotice.value = null
            if (preferFish && hasFishAudioConfiguration()) {
                _activeTtsLabel.value = fishProvider.displayName
                _state.value = VoiceState.Speaking(fishProvider.displayName)
                val fishResult = fishProvider.speak(text, config, resolvedLang)
                if (fishResult.isSuccess) {
                    if (_state.value is VoiceState.Speaking) {
                        _state.value = VoiceState.Idle
                    }
                    return@launch
                }
                val reason = fishResult.exceptionOrNull()?.message ?: "Fish Audio unavailable"
                Log.w(TAG, "Falling back to Android TTS: $reason")
                _lastFallbackNotice.value = reason
            }

            _activeTtsLabel.value = androidFallbackProvider.displayName
            _state.value = VoiceState.Speaking(androidFallbackProvider.displayName)
            val fallbackResult = androidFallbackProvider.speak(text, config, resolvedLang)
            if (fallbackResult.isFailure) {
                Log.w(TAG, "Android fallback TTS failed")
            }
            if (_state.value is VoiceState.Speaking) {
                _state.value = VoiceState.Idle
            }
        }
    }

    suspend fun fetchFishVoices(): Result<List<TtsVoice>> {
        return fishProvider.listVoices(buildTtsConfig())
    }

    suspend fun testFishAudioVoice(sampleText: String, languageCode: String = "ar-EG"): Result<Long> {
        val config = buildTtsConfig()
        return fishProvider.testVoice(sampleText, config, languageCode)
    }

    suspend fun testFallbackVoice(sampleText: String, languageCode: String = "ar-EG"): Result<Long> {
        return androidFallbackProvider.testVoice(sampleText, buildTtsConfig(), languageCode)
    }

    fun stopSpeaking() {
        speakJob?.cancel()
        speakJob = null
        fishProvider.stop()
        androidFallbackProvider.stop()
        if (_state.value is VoiceState.Speaking) {
            _state.value = VoiceState.Idle
        }
    }

    fun resetState() {
        if (_state.value is VoiceState.Result || _state.value is VoiceState.Error) {
            _state.value = VoiceState.Idle
        }
    }

    private fun detectLanguageTag(text: String): String {
        val hasArabic = text.any { it in '\u0600'..'\u06FF' }
        return if (hasArabic) {
            val sttLang = getSttLanguage()
            if (sttLang == SttLanguage.AR_GENERAL) "ar-SA" else "ar-EG"
        } else {
            "en-US"
        }
    }

    fun release() {
        speakJob?.cancel()
        sttEngine.release()
        fishProvider.release()
        androidFallbackProvider.release()
        scope.cancel()
    }
}
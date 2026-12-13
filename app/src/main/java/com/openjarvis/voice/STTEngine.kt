package com.openjarvis.voice

import kotlinx.coroutines.flow.StateFlow

enum class SttLanguage(
    val bcp47: String,
    val fallbackBcp47: String?,
    val labelAr: String,
    val labelEn: String
) {
    AR_EG("ar-EG", "ar-SA", "مصرى (ar-EG)", "Egyptian (ar-EG)"),
    AR_GENERAL("ar-SA", "ar", "عربي (ar-SA)", "Arabic (ar-SA)"),
    EN_US("en-US", null, "English (en-US)", "English (en-US)");

    companion object {
        fun fromCode(code: String?): SttLanguage {
            return entries.firstOrNull { it.bcp47.equals(code, ignoreCase = true) } ?: AR_EG
        }
    }
}

enum class STTMode {
    PUSH_TO_TALK,
    AUTO_VAD
}

interface STTEngine {
    val isListeningState: StateFlow<Boolean>
    val partialTextState: StateFlow<String>
    val audioLevelState: StateFlow<Float>

    fun setLanguage(language: SttLanguage)
    fun getLanguage(): SttLanguage

    fun startListening(
        onPartial: (String) -> Unit = {},
        onResult: (String?) -> Unit,
        onError: (SttError) -> Unit
    )

    fun stop(): String?
    fun isListening(): Boolean
    fun release()
}

data class SttError(
    val code: Int,
    val type: Type,
    val message: String
) {
    enum class Type {
        PERMISSION_DENIED,
        NO_SPEECH_OR_NOISE,
        SILENCE_TIMEOUT,
        NETWORK,
        BUSY,
        UNAVAILABLE,
        AUDIO_ERROR,
        UNKNOWN
    }
}
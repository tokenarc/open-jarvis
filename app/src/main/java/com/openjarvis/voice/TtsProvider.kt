package com.openjarvis.voice

import kotlinx.coroutines.flow.StateFlow

data class TtsVoice(
    val id: String,
    val name: String,
    val language: String,
    val dialect: String,
    val description: String = "",
    val isCustom: Boolean = false
)

data class TtsConfig(
    val voiceId: String = "",
    val speed: Float = 1.0f,
    val volumeDb: Float = 0.0f,
    val model: String = "s2-pro",
    val useStreaming: Boolean = true,
    val backendBaseUrl: String = "",
    val clientAuthToken: String = "",
    val directApiToken: String = ""
)

sealed class TtsPlaybackState {
    object Idle : TtsPlaybackState()
    object Synthesizing : TtsPlaybackState()
    object Speaking : TtsPlaybackState()
    data class Error(val message: String) : TtsPlaybackState()
}

interface TtsProvider {
    val providerId: String
    val displayName: String
    val playbackState: StateFlow<TtsPlaybackState>

    suspend fun speak(
        text: String,
        config: TtsConfig,
        languageCode: String = "ar-EG"
    ): Result<Unit>

    suspend fun listVoices(config: TtsConfig): Result<List<TtsVoice>>

    suspend fun testVoice(
        sampleText: String,
        config: TtsConfig,
        languageCode: String = "ar-EG"
    ): Result<Long>

    fun stop()
    fun release()
}

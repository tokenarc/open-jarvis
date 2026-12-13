package com.openjarvis.voice

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fallback TTS provider backed by Android's on-device TextToSpeech engine.
 * Used automatically when Fish Audio is unreachable or selected by the user.
 */
class AndroidTtsFallbackProvider(context: Context) : TtsProvider {

    override val providerId: String = "android_tts"
    override val displayName: String = "Android TTS (Fallback)"

    private val engine = AndroidTTSEngine(context)

    private val _playbackState = MutableStateFlow<TtsPlaybackState>(TtsPlaybackState.Idle)
    override val playbackState: StateFlow<TtsPlaybackState> = _playbackState.asStateFlow()

    override suspend fun speak(
        text: String,
        config: TtsConfig,
        languageCode: String
    ): Result<Unit> {
        if (!engine.isEngineReady()) {
            val msg = "Android TTS engine is not ready"
            _playbackState.value = TtsPlaybackState.Error(msg)
            return Result.failure(IllegalStateException(msg))
        }

        engine.setSpeechRate(config.speed)
        // Map -20..+20 dB to 0.2..1.0 Android TTS volume
        val linearVol = ((config.volumeDb + 20f) / 25f).coerceIn(0.2f, 1.0f)
        engine.setVolume(linearVol)

        _playbackState.value = TtsPlaybackState.Speaking
        val ok = engine.speakAndAwait(text, languageCode)
        _playbackState.value = if (ok) {
            TtsPlaybackState.Idle
        } else {
            TtsPlaybackState.Error("Android TTS failed to speak")
        }
        return if (ok) Result.success(Unit)
        else Result.failure(IllegalStateException("Android TTS playback error"))
    }

    override suspend fun listVoices(config: TtsConfig): Result<List<TtsVoice>> {
        return Result.success(
            listOf(
                TtsVoice("android-ar-eg", "Android Arabic (Egypt)", "ar", "ar-EG"),
                TtsVoice("android-ar", "Android Arabic (Standard)", "ar", "ar"),
                TtsVoice("android-en-us", "Android English (US)", "en", "en-US")
            )
        )
    }

    override suspend fun testVoice(
        sampleText: String,
        config: TtsConfig,
        languageCode: String
    ): Result<Long> {
        val start = System.currentTimeMillis()
        return speak(sampleText, config, languageCode).map {
            System.currentTimeMillis() - start
        }
    }

    override fun stop() {
        engine.stop()
        _playbackState.value = TtsPlaybackState.Idle
    }

    override fun release() {
        engine.release()
        _playbackState.value = TtsPlaybackState.Idle
    }
}

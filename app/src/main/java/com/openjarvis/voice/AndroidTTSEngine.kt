package com.openjarvis.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Upgraded Android system TTS engine supporting Egyptian Arabic (ar-EG), Arabic fallback (ar),
 * English (en-US), speech rate, volume, and utterance state callbacks.
 */
class AndroidTTSEngine(private val context: Context) {

    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady = false
    private var speechRate = 1.0f
    private var pitch = 1.0f
    private var volume = 1.0f
    private var activeLocale: Locale = Locale("ar", "EG")

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeakingState: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val pendingCallbacks = mutableMapOf<String, (Boolean) -> Unit>()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                applyLanguage(activeLocale)
                tts?.setSpeechRate(speechRate)
                tts?.setPitch(pitch)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        utteranceId?.let { id ->
                            pendingCallbacks.remove(id)?.invoke(true)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        utteranceId?.let { id ->
                            pendingCallbacks.remove(id)?.invoke(false)
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                        utteranceId?.let { id ->
                            pendingCallbacks.remove(id)?.invoke(false)
                        }
                    }
                })
            } else {
                Log.w(TAG, "Android TextToSpeech init failed with status=$status")
            }
        }
    }

    fun setLanguage(languageCode: String) {
        activeLocale = when {
            languageCode.startsWith("ar-EG", ignoreCase = true) -> Locale("ar", "EG")
            languageCode.startsWith("ar", ignoreCase = true) -> Locale("ar")
            else -> Locale.US
        }
        if (isReady) {
            applyLanguage(activeLocale)
        }
    }

    private fun applyLanguage(desired: Locale) {
        val engine = tts ?: return
        val res = engine.setLanguage(desired)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (desired.language == "ar") {
                val fallbackAr = engine.setLanguage(Locale("ar"))
                if (fallbackAr == TextToSpeech.LANG_MISSING_DATA || fallbackAr == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.US)
                }
            } else {
                engine.setLanguage(Locale.US)
            }
        }
    }

    fun speak(text: String, languageCode: String? = null) {
        if (!isReady) return
        val clean = sanitize(text)
        if (clean.isBlank()) return

        if (languageCode != null) {
            setLanguage(languageCode)
        } else {
            val hasArabic = clean.any { it in '\u0600'..'\u06FF' }
            setLanguage(if (hasArabic) "ar-EG" else "en-US")
        }

        val utteranceId = "jarvis_${UUID.randomUUID()}"
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f))
        }
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    suspend fun speakAndAwait(text: String, languageCode: String? = null): Boolean =
        withContext(Dispatchers.Main) {
            if (!isReady) return@withContext false
            val clean = sanitize(text)
            if (clean.isBlank()) return@withContext true

            if (languageCode != null) {
                setLanguage(languageCode)
            } else {
                val hasArabic = clean.any { it in '\u0600'..'\u06FF' }
                setLanguage(if (hasArabic) "ar-EG" else "en-US")
            }

            suspendCancellableCoroutine { continuation ->
                val utteranceId = "jarvis_${UUID.randomUUID()}"
                pendingCallbacks[utteranceId] = { success ->
                    if (continuation.isActive) {
                        continuation.resume(success)
                    }
                }
                continuation.invokeOnCancellation {
                    pendingCallbacks.remove(utteranceId)
                    stop()
                }
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f))
                }
                val result = tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                if (result != TextToSpeech.SUCCESS) {
                    pendingCallbacks.remove(utteranceId)
                    if (continuation.isActive) continuation.resume(false)
                }
            }
        }

    fun speakQueued(text: String) {
        if (!isReady) return
        val clean = sanitize(text)
        if (clean.isBlank()) return
        val utteranceId = "jarvis_${UUID.randomUUID()}"
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f))
        }
        tts?.speak(clean, TextToSpeech.QUEUE_ADD, params, utteranceId)
    }

    fun stop() {
        _isSpeaking.value = false
        pendingCallbacks.clear()
        tts?.stop()
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.5f, 2.0f)
        tts?.setSpeechRate(speechRate)
    }

    fun setVolume(vol: Float) {
        volume = vol.coerceIn(0.0f, 1.0f)
    }

    fun setPitch(pitchValue: Float) {
        pitch = pitchValue.coerceIn(0.5f, 2.0f)
        tts?.setPitch(pitch)
    }

    fun getSpeechRate(): Float = speechRate
    fun getPitch(): Float = pitch
    fun isSpeaking(): Boolean = tts?.isSpeaking ?: false
    fun isEngineReady(): Boolean = isReady

    fun release() {
        pendingCallbacks.clear()
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }

    private fun sanitize(text: String): String {
        return text
            .replace(Regex("\\[\\{.*?\\}\\]", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("[\\[\\]{}\"`*_#]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    companion object {
        private const val TAG = "AndroidTTSEngine"
    }
}
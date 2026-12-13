package com.openjarvis.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Arabic-first Android SpeechRecognizer engine.
 * - Independent of system Locale (defaults to ar-EG Egyptian Arabic).
 * - Automatically retries once with Arabic fallback (ar-SA) if ar-EG is unsupported by device recognizer.
 * - Handles silence, background noise, busy state, and missing permissions cleanly on Main thread.
 */
class AndroidSTTEngine(private val context: Context) : STTEngine {

    companion object {
        const val SILENCE_TIMEOUT_MS = 2200L
        const val MINIMUM_SPEECH_MS = 3500L
    }

    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isListening = MutableStateFlow(false)
    override val isListeningState: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialText = MutableStateFlow("")
    override val partialTextState: StateFlow<String> = _partialText.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    override val audioLevelState: StateFlow<Float> = _audioLevel.asStateFlow()

    private var currentLanguage: SttLanguage = SttLanguage.AR_EG
    private var activeLanguageTag: String = SttLanguage.AR_EG.bcp47
    private var hasRetriedFallback = false

    private var currentPartialCallback: ((String) -> Unit)? = null
    private var currentCallback: ((String?) -> Unit)? = null
    private var currentErrorCallback: ((SttError) -> Unit)? = null
    private var latestText: String? = null

    override fun setLanguage(language: SttLanguage) {
        currentLanguage = language
        activeLanguageTag = language.bcp47
    }

    override fun getLanguage(): SttLanguage = currentLanguage

    private fun ensureRecognizerOnMain(): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return false
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            recognizer?.setRecognitionListener(createListener())
        }
        return recognizer != null
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
            _audioLevel.value = 0.05f
        }

        override fun onBeginningOfSpeech() {
            _isListening.value = true
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Normalize typical speech RMS (-2..12 dB) into 0..1 for UI waveform
            val normalized = ((rmsdB + 2f) / 14f).coerceIn(0.05f, 1f)
            _audioLevel.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _isListening.value = false
            _audioLevel.value = 0f
        }

        override fun onError(error: Int) {
            _isListening.value = false
            _audioLevel.value = 0f

            // If partial text was already captured before silence/noise cutoff, accept it
            val partial = latestText?.trim()
            if (!partial.isNullOrBlank() &&
                (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
            ) {
                val cb = currentCallback
                clearCallbacks()
                cb?.invoke(partial)
                return
            }

            // Fallback from ar-EG to ar-SA if primary Egyptian dialect tag failed on device
            val fallbackTag = currentLanguage.fallbackBcp47
            val isLanguageOrMatchFailure = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (isLanguageOrMatchFailure && !hasRetriedFallback && fallbackTag != null) {
                hasRetriedFallback = true
                activeLanguageTag = fallbackTag
                launchRecognizerIntent(fallbackTag)
                return
            }

            val mapped = mapError(error)
            val errCb = currentErrorCallback
            clearCallbacks()
            errCb?.invoke(mapped)
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _audioLevel.value = 0f
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim() ?: latestText?.trim()
            val cb = currentCallback
            val errCb = currentErrorCallback
            clearCallbacks()

            if (!text.isNullOrBlank()) {
                _partialText.value = text
                cb?.invoke(text)
            } else {
                errCb?.invoke(
                    SttError(
                        code = SpeechRecognizer.ERROR_NO_MATCH,
                        type = SttError.Type.NO_SPEECH_OR_NOISE,
                        message = "No speech detected"
                    )
                )
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
            if (!partial.isNullOrBlank()) {
                latestText = partial
                _partialText.value = partial
                currentPartialCallback?.invoke(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    override fun startListening(
        onPartial: (String) -> Unit,
        onResult: (String?) -> Unit,
        onError: (SttError) -> Unit
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            onError(
                SttError(
                    code = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                    type = SttError.Type.PERMISSION_DENIED,
                    message = "Microphone permission required"
                )
            )
            return
        }

        mainHandler.post {
            if (!ensureRecognizerOnMain()) {
                onError(
                    SttError(
                        code = -1,
                        type = SttError.Type.UNAVAILABLE,
                        message = "Speech recognition service unavailable on this device"
                    )
                )
                return@post
            }

            currentPartialCallback = onPartial
            currentCallback = onResult
            currentErrorCallback = onError
            latestText = null
            _partialText.value = ""
            hasRetriedFallback = false
            activeLanguageTag = currentLanguage.bcp47

            launchRecognizerIntent(activeLanguageTag)
        }
    }

    private fun launchRecognizerIntent(languageTag: String) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, MINIMUM_SPEECH_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_TIMEOUT_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
        }
        try {
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            _isListening.value = false
            currentErrorCallback?.invoke(
                SttError(
                    code = SpeechRecognizer.ERROR_CLIENT,
                    type = SttError.Type.UNKNOWN,
                    message = e.message ?: "Failed to start speech recognizer"
                )
            )
            clearCallbacks()
        }
    }

    override fun stop(): String? {
        _isListening.value = false
        _audioLevel.value = 0f
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
        }
        return latestText?.trim()
    }

    override fun isListening(): Boolean = _isListening.value

    override fun release() {
        _isListening.value = false
        _audioLevel.value = 0f
        clearCallbacks()
        mainHandler.post {
            runCatching {
                recognizer?.cancel()
                recognizer?.destroy()
            }
            recognizer = null
        }
    }

    private fun clearCallbacks() {
        currentPartialCallback = null
        currentCallback = null
        currentErrorCallback = null
    }

    private fun mapError(error: Int): SttError {
        return when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SttError(
                error, SttError.Type.PERMISSION_DENIED, "Microphone permission denied"
            )
            SpeechRecognizer.ERROR_NO_MATCH -> SttError(
                error, SttError.Type.NO_SPEECH_OR_NOISE, "No clear speech recognized"
            )
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SttError(
                error, SttError.Type.SILENCE_TIMEOUT, "Listening timed out due to silence"
            )
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> SttError(
                error, SttError.Type.NETWORK, "Speech recognition network error"
            )
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SttError(
                error, SttError.Type.BUSY, "Speech recognizer busy"
            )
            SpeechRecognizer.ERROR_AUDIO -> SttError(
                error, SttError.Type.AUDIO_ERROR, "Microphone audio error"
            )
            else -> SttError(
                error, SttError.Type.UNKNOWN, "Speech recognition error ($error)"
            )
        }
    }
}
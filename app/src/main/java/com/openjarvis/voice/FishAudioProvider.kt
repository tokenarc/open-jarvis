package com.openjarvis.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.util.Log
import com.openjarvis.llm.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Primary TTS provider integrating the official Fish Audio API (https://docs.fish.audio/).
 *
 * Security model:
 * - Never embeds Fish Audio credentials in the APK.
 * - Prefers authenticated backend proxy (`<backendBaseUrl>/api/tts` & `/api/tts/voices`)
 *   so provider secrets remain server-side.
 * - Optionally accepts a user-supplied Fish Audio token stored in EncryptedSharedPreferences
 *   for direct developer testing if no backend proxy URL is set.
 * - Never logs authorization tokens or raw headers.
 */
class FishAudioProvider(private val context: Context) : TtsProvider {

    override val providerId: String = "fish_audio"
    override val displayName: String = "Fish Audio"

    private val _playbackState = MutableStateFlow<TtsPlaybackState>(TtsPlaybackState.Idle)
    override val playbackState: StateFlow<TtsPlaybackState> = _playbackState.asStateFlow()

    private val isCancelled = AtomicBoolean(false)

    @Volatile
    private var activeCall: okhttp3.Call? = null

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null

    override suspend fun speak(
        text: String,
        config: TtsConfig,
        languageCode: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanText = sanitizeForSpeech(text)
        if (cleanText.isBlank()) {
            return@withContext Result.success(Unit)
        }

        stop()
        isCancelled.set(false)
        _playbackState.value = TtsPlaybackState.Synthesizing

        runCatching {
            val useBackend = config.backendBaseUrl.isNotBlank()
            if (!useBackend && config.directApiToken.isBlank()) {
                throw IllegalStateException("Fish Audio backend URL or API token is not configured")
            }

            val format = if (config.useStreaming) "pcm" else "mp3"
            val sampleRate = if (format == "pcm") PCM_SAMPLE_RATE else MP3_SAMPLE_RATE

            val endpoint = if (useBackend) {
                "${config.backendBaseUrl.trimEnd('/')}/api/tts"
            } else {
                "$FISH_API_BASE/v1/tts"
            }

            val payload = JSONObject().apply {
                put("text", cleanText)
                if (config.voiceId.isNotBlank()) {
                    put("reference_id", config.voiceId.trim())
                }
                put("format", format)
                put("sample_rate", sampleRate)
                put("language", languageCode)
                put("prosody", JSONObject().apply {
                    put("speed", config.speed.coerceIn(0.5f, 2.0f).toDouble())
                    put("volume", config.volumeDb.coerceIn(-20.0f, 20.0f).toDouble())
                })
            }.toString()

            val requestBuilder = Request.Builder()
                .url(endpoint)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", if (format == "pcm") "application/octet-stream" else "audio/mpeg")
                .post(payload.toRequestBody("application/json".toMediaType()))

            if (useBackend) {
                if (config.clientAuthToken.isNotBlank()) {
                    requestBuilder.addHeader("Authorization", "Bearer ${config.clientAuthToken}")
                    requestBuilder.addHeader("X-Client-Token", config.clientAuthToken)
                }
                requestBuilder.addHeader("X-TTS-Model", config.model)
            } else {
                requestBuilder.addHeader("Authorization", "Bearer ${config.directApiToken}")
                if (config.model.isNotBlank()) {
                    requestBuilder.addHeader("model", config.model)
                }
            }

            val call = HttpClient.streamingClient.newCall(requestBuilder.build())
            activeCall = call

            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val safeError = parseSafeError(response.code, response.body?.string())
                    throw IOException(safeError)
                }

                val body = response.body ?: throw IOException("Empty audio response from Fish Audio")
                val contentType = response.header("Content-Type")?.lowercase().orEmpty()

                if (format == "pcm" && !contentType.contains("mpeg") && !contentType.contains("mp3")) {
                    streamPcmToAudioTrack(body.byteStream(), sampleRate)
                } else {
                    playBufferedMp3(body.byteStream())
                }
            }

            if (!isCancelled.get()) {
                _playbackState.value = TtsPlaybackState.Idle
            }
        }.onFailure { err ->
            if (err is CancellationException || isCancelled.get()) {
                _playbackState.value = TtsPlaybackState.Idle
            } else {
                val msg = mapNetworkError(err)
                Log.w(TAG, "FishAudio synthesis failed: $msg")
                _playbackState.value = TtsPlaybackState.Error(msg)
            }
        }
    }

    private fun streamPcmToAudioTrack(inputStream: java.io.InputStream, sampleRate: Int) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(8192)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(audioAttributes)
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeAudioTrack = track
        val buffer = ByteArray(4096)
        var hasCarryByte = false
        var carryByte: Byte = 0
        var started = false

        try {
            track.play()
            while (!isCancelled.get()) {
                val read = inputStream.read(buffer)
                if (read == -1) break
                if (read == 0) continue

                if (!started) {
                    started = true
                    _playbackState.value = TtsPlaybackState.Speaking
                }

                // Keep 16-bit PCM frame alignment across arbitrary chunk boundaries
                val writeBuffer: ByteArray
                val writeLength: Int
                if (hasCarryByte) {
                    val combined = ByteArray(read + 1)
                    combined[0] = carryByte
                    System.arraycopy(buffer, 0, combined, 1, read)
                    if (combined.size % 2 != 0) {
                        carryByte = combined[combined.size - 1]
                        hasCarryByte = true
                        writeLength = combined.size - 1
                    } else {
                        hasCarryByte = false
                        writeLength = combined.size
                    }
                    writeBuffer = combined
                } else {
                    if (read % 2 != 0) {
                        carryByte = buffer[read - 1]
                        hasCarryByte = true
                        writeLength = read - 1
                    } else {
                        writeLength = read
                    }
                    writeBuffer = buffer
                }

                if (writeLength > 0 && !isCancelled.get()) {
                    track.write(writeBuffer, 0, writeLength)
                }
            }
            if (!isCancelled.get() && started) {
                track.stop()
            }
        } finally {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                }
                track.release()
            }
            if (activeAudioTrack === track) {
                activeAudioTrack = null
            }
        }
    }

    private suspend fun playBufferedMp3(inputStream: java.io.InputStream) {
        val tempFile = File.createTempFile("fish_tts_", ".mp3", context.cacheDir)
        try {
            tempFile.outputStream().use { output ->
                val buf = ByteArray(8192)
                while (!isCancelled.get()) {
                    val read = inputStream.read(buf)
                    if (read == -1) break
                    output.write(buf, 0, read)
                }
            }
            if (isCancelled.get() || tempFile.length() == 0L) return

            _playbackState.value = TtsPlaybackState.Speaking
            playFileWithMediaPlayer(tempFile)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun playFileWithMediaPlayer(file: File) =
        suspendCancellableCoroutine { continuation ->
            val player = MediaPlayer()
            activeMediaPlayer = player

            val cleanup = {
                runCatching {
                    if (player.isPlaying) player.stop()
                    player.reset()
                    player.release()
                }
                if (activeMediaPlayer === player) {
                    activeMediaPlayer = null
                }
            }

            continuation.invokeOnCancellation {
                cleanup()
            }

            try {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                player.setDataSource(file.absolutePath)
                player.setOnPreparedListener { mp ->
                    if (isCancelled.get()) {
                        cleanup()
                        if (continuation.isActive) continuation.resume(Unit)
                    } else {
                        mp.start()
                    }
                }
                player.setOnCompletionListener {
                    cleanup()
                    if (continuation.isActive) continuation.resume(Unit)
                }
                player.setOnErrorListener { _, what, extra ->
                    cleanup()
                    if (continuation.isActive) {
                        continuation.resumeWithException(IOException("Audio playback error ($what/$extra)"))
                    }
                    true
                }
                player.prepareAsync()
            } catch (e: Exception) {
                cleanup()
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }

    override suspend fun listVoices(config: TtsConfig): Result<List<TtsVoice>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val useBackend = config.backendBaseUrl.isNotBlank()
                if (!useBackend && config.directApiToken.isBlank()) {
                    return@runCatching DEFAULT_ARABIC_VOICES
                }

                val endpoint = if (useBackend) {
                    "${config.backendBaseUrl.trimEnd('/')}/api/tts/voices?language=ar"
                } else {
                    "$FISH_API_BASE/model?language=ar&page_size=20"
                }

                val builder = Request.Builder()
                    .url(endpoint)
                    .get()

                if (useBackend) {
                    if (config.clientAuthToken.isNotBlank()) {
                        builder.addHeader("Authorization", "Bearer ${config.clientAuthToken}")
                        builder.addHeader("X-Client-Token", config.clientAuthToken)
                    }
                } else {
                    builder.addHeader("Authorization", "Bearer ${config.directApiToken}")
                }

                HttpClient.client.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException(parseSafeError(response.code, response.body?.string()))
                    }
                    val body = response.body?.string().orEmpty()
                    val parsed = parseVoicesResponse(body)
                    if (parsed.isEmpty()) DEFAULT_ARABIC_VOICES else parsed
                }
            }
        }

    override suspend fun testVoice(
        sampleText: String,
        config: TtsConfig,
        languageCode: String
    ): Result<Long> {
        val start = System.currentTimeMillis()
        val result = speak(sampleText, config, languageCode)
        return result.map { System.currentTimeMillis() - start }
    }

    override fun stop() {
        isCancelled.set(true)
        runCatching { activeCall?.cancel() }
        activeCall = null

        runCatching {
            activeAudioTrack?.let { track ->
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                }
                track.release()
            }
        }
        activeAudioTrack = null

        runCatching {
            activeMediaPlayer?.let { player ->
                if (player.isPlaying) player.stop()
                player.reset()
                player.release()
            }
        }
        activeMediaPlayer = null
        _playbackState.value = TtsPlaybackState.Idle
    }

    override fun release() {
        stop()
    }

    private fun parseVoicesResponse(body: String): List<TtsVoice> {
        if (body.isBlank()) return emptyList()
        return try {
            val root = JSONObject(body)
            val items: JSONArray = when {
                root.has("items") -> root.getJSONArray("items")
                root.has("voices") -> root.getJSONArray("voices")
                else -> JSONArray()
            }
            (0 until items.length()).mapNotNull { index ->
                val obj = items.optJSONObject(index) ?: return@mapNotNull null
                val id = obj.optString("_id").ifBlank { obj.optString("id") }
                if (id.isBlank()) return@mapNotNull null
                val title = obj.optString("title").ifBlank { obj.optString("name", id) }
                val description = obj.optString("description", "")
                val langs = obj.optJSONArray("languages")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it) }
                }.orEmpty()
                val language = obj.optString("language").ifBlank { langs.firstOrNull() ?: "ar" }
                val dialect = obj.optString("dialect").ifBlank {
                    if (title.contains("egypt", ignoreCase = true) || description.contains("مصري")) "ar-EG"
                    else language
                }
                TtsVoice(
                    id = id,
                    name = title,
                    language = language,
                    dialect = dialect,
                    description = description
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to parse voice list JSON")
            emptyList()
        }
    }

    private fun parseSafeError(code: Int, body: String?): String {
        val serverMsg = try {
            if (!body.isNullOrBlank()) {
                val json = JSONObject(body)
                json.optString("error").ifBlank { json.optString("message", "") }
            } else ""
        } catch (_: Exception) {
            ""
        }
        return when (code) {
            401, 403 -> "Fish Audio authentication failed (HTTP $code)"
            429 -> "Fish Audio rate limit reached (HTTP 429)"
            in 500..599 -> "Fish Audio service unavailable (HTTP $code)"
            else -> if (serverMsg.isNotBlank()) "Fish Audio error ($code): ${serverMsg.take(120)}"
            else "Fish Audio HTTP $code"
        }
    }

    private fun mapNetworkError(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "Fish Audio request timed out"
        is IOException -> error.message ?: "Network error contacting Fish Audio"
        else -> error.message ?: "Fish Audio playback failed"
    }

    private fun sanitizeForSpeech(text: String): String {
        return text
            .replace(Regex("\\[\\{.*?\\}\\]", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("[`*_#]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    companion object {
        private const val TAG = "FishAudioProvider"
        private const val FISH_API_BASE = "https://api.fish.audio"
        private const val PCM_SAMPLE_RATE = 24000
        private const val MP3_SAMPLE_RATE = 44100

        /**
         * Curated presets and custom voice ID support.
         * Users can enter any Fish Audio voice reference_id or fetch live voices via backend /api/tts/voices.
         */
        val DEFAULT_ARABIC_VOICES = listOf(
            TtsVoice(
                id = "",
                name = "Default Fish Audio Voice (Server Preset)",
                language = "ar",
                dialect = "ar-EG",
                description = "Uses the default Egyptian Arabic voice configured on your Fish Audio backend"
            ),
            TtsVoice(
                id = "s2-pro-ar-eg-custom",
                name = "Custom Voice ID (Configure in Settings)",
                language = "ar",
                dialect = "ar-EG",
                description = "Paste any Fish Audio reference_id from fish.audio/app/discovery",
                isCustom = true
            )
        )
    }
}

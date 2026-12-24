package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.hub.CustomApiClient
import com.example.hub.CustomApiStore
import com.example.hub.VoiceEngineMode
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.math.sqrt

private const val TTS_TAG = "KairoNeuralTts"
private const val GEMINI_TTS_PRIMARY = "gemini-3.1-flash-tts-preview"
private const val GEMINI_TTS_FALLBACK = "gemini-2.5-flash-preview-tts"
private const val TTS_SAMPLE_RATE = 24_000
private const val TTS_TIMEOUT_MS = 16_000L
private const val LEVEL_THROTTLE_MS = 75L

/**
 * Multi-tier Neural Voice Engine for text chat "Speak" playback:
 * - Honors the user's Voice Engine choice (GEMINI vs UNIVERSAL_AI) independently of text API key!
 * - Universal AI Bridge TTS (`/api/v1/audio/speech`, `/api/tts`, `/api/v1/tts`) -> MP3/WAV via MediaPlayer
 * - Gemini Neural TTS (`gemini-3.1-flash-tts-preview` -> `gemini-2.5-flash-preview-tts`) -> PCM24k AudioTrack
 * - Automatic cross-fallback between Universal AI <-> Gemini before ever using Android device TTS
 * - Throttled RMS level callbacks (75ms) to keep UI thread cool and battery-friendly
 */
class GeminiNeuralTtsEngine(
    private val context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onAudioLevelChanged: (Float) -> Unit = {},
    private val apiStore: CustomApiStore? = null
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val epoch = AtomicLong(0L)
    private var playJob: Job? = null
    @Volatile private var activeTrack: AudioTrack? = null
    @Volatile private var activePlayer: MediaPlayer? = null

    private var sysTts: TextToSpeech? = null
    private var sysReady = false
    private val utteranceWaiters = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    init {
        sysTts = TextToSpeech(appContext) { status ->
            sysReady = status == TextToSpeech.SUCCESS
            if (sysReady) {
                sysTts?.language = Locale("en", "IN")
                sysTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakingChanged(true)
                        onAudioLevelChanged(0.5f)
                    }

                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let { utteranceWaiters.remove(it)?.complete(Unit) }
                        onSpeakingChanged(false)
                        onAudioLevelChanged(0f)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let { utteranceWaiters.remove(it)?.complete(Unit) }
                        onSpeakingChanged(false)
                        onAudioLevelChanged(0f)
                    }
                })
            }
        }
    }

    fun speak(rawText: String, persona: KairoVoiceOption) {
        val cleaned = cleanSpeechText(rawText)
        if (cleaned.isBlank()) return
        stop()
        val myEpoch = epoch.incrementAndGet()
        playJob = scope.launch {
            playSpeechPipeline(myEpoch, cleaned, persona, preferredEngine = null, awaitFallback = false)
        }
    }

    suspend fun speakAndAwait(
        rawText: String,
        persona: KairoVoiceOption,
        preferredEngine: VoiceEngineMode? = null
    ) {
        val cleaned = cleanSpeechText(rawText)
        if (cleaned.isBlank()) return
        stop()
        val myEpoch = epoch.incrementAndGet()
        playSpeechPipeline(myEpoch, cleaned, persona, preferredEngine = preferredEngine, awaitFallback = true)
    }

    private fun cleanSpeechText(rawText: String): String =
        rawText
            .replace(Regex("[*#`_~>]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(550)

    private suspend fun playSpeechPipeline(
        myEpoch: Long,
        cleaned: String,
        persona: KairoVoiceOption,
        preferredEngine: VoiceEngineMode?,
        awaitFallback: Boolean
    ) {
        onSpeakingChanged(true)
        onAudioLevelChanged(0.22f)

        val preferred = preferredEngine ?: apiStore?.loadVoiceEngineMode() ?: VoiceEngineMode.GEMINI
        val order = if (preferred == VoiceEngineMode.UNIVERSAL_AI) {
            listOf(VoiceEngineMode.UNIVERSAL_AI, VoiceEngineMode.GEMINI)
        } else {
            listOf(VoiceEngineMode.GEMINI, VoiceEngineMode.UNIVERSAL_AI)
        }

        var playedNeural = false
        for (engine in order) {
            if (epoch.get() != myEpoch) return
            playedNeural = try {
                when (engine) {
                    VoiceEngineMode.UNIVERSAL_AI -> tryPlayUniversalAiTts(myEpoch, cleaned, persona)
                    VoiceEngineMode.GEMINI -> tryPlayGeminiTts(myEpoch, cleaned, persona)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TTS_TAG, "$engine TTS unavailable: ${e.message}")
                false
            }
            if (playedNeural) break
        }

        if (epoch.get() != myEpoch) return
        if (playedNeural) {
            onSpeakingChanged(false)
            onAudioLevelChanged(0f)
        } else {
            Log.w(TTS_TAG, "Both neural engines unavailable; using tuned device fallback.")
            speakWithTunedFallback(cleaned, persona, awaitFallback)
        }
    }

    private suspend fun tryPlayUniversalAiTts(
        myEpoch: Long,
        text: String,
        persona: KairoVoiceOption
    ): Boolean {
        val bridge = apiStore?.universalBridgeConfig() ?: return false
        val result = CustomApiClient.synthesizeUniversalSpeech(
            config = bridge,
            text = text,
            voiceId = persona.id,
            isFemale = persona.gender == VoiceGender.FEMALE
        ) ?: return false
        if (epoch.get() != myEpoch) return true

        val (bytes, mime) = result
        return if (mime.contains("pcm") || mime.contains("l16")) {
            playPcm24k(myEpoch, stripWavHeaderIfPresent(bytes))
            true
        } else {
            playEncodedAudio(myEpoch, bytes, if (mime.contains("wav")) "wav" else "mp3")
        }
    }

    private suspend fun tryPlayGeminiTts(
        myEpoch: Long,
        text: String,
        persona: KairoVoiceOption
    ): Boolean {
        for (modelName in listOf(GEMINI_TTS_PRIMARY, GEMINI_TTS_FALLBACK)) {
            if (epoch.get() != myEpoch) return true
            val pcm = runCatching { fetchGeminiTtsPcm(modelName, text, persona) }
                .onFailure { Log.w(TTS_TAG, "$modelName failed: ${it.message}") }
                .getOrNull()
            if (pcm != null && pcm.isNotEmpty()) {
                if (epoch.get() != myEpoch) return true
                playPcm24k(myEpoch, pcm)
                return true
            }
        }
        return false
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun fetchGeminiTtsPcm(
        modelName: String,
        text: String,
        persona: KairoVoiceOption
    ): ByteArray? = withTimeout(TTS_TIMEOUT_MS) {
        val model = Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(voice = Voice(persona.id))
            }
        )
        val response = model.generateContent(text)
        val parts = response.candidates.firstOrNull()?.content?.parts.orEmpty()
        val audioChunks = parts.filterIsInstance<InlineDataPart>()
            .filter { it.mimeType.startsWith("audio/") && it.inlineData.isNotEmpty() }
        if (audioChunks.isEmpty()) return@withTimeout null
        val total = audioChunks.sumOf { it.inlineData.size }
        val merged = ByteArray(total)
        var offset = 0
        for (c in audioChunks) {
            System.arraycopy(c.inlineData, 0, merged, offset, c.inlineData.size)
            offset += c.inlineData.size
        }
        stripWavHeaderIfPresent(merged)
    }

    private suspend fun playEncodedAudio(myEpoch: Long, bytes: ByteArray, ext: String): Boolean {
        val tempFile = File.createTempFile("kairo_tts_", ".$ext", appContext.cacheDir)
        return try {
            tempFile.writeBytes(bytes)
            if (epoch.get() != myEpoch) return true

            val levelJob = scope.launch {
                var tick = 0
                while (epoch.get() == myEpoch) {
                    val pulse = if (tick % 3 == 0) 0.72f else if (tick % 3 == 1) 0.42f else 0.58f
                    onAudioLevelChanged(pulse)
                    tick++
                    delay(120L)
                }
            }
            try {
                suspendCancellableCoroutine<Boolean> { cont ->
                    val mp = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        setDataSource(tempFile.absolutePath)
                        setOnPreparedListener { it.start() }
                        setOnCompletionListener {
                            if (cont.isActive) cont.resume(true)
                        }
                        setOnErrorListener { _, _, _ ->
                            if (cont.isActive) cont.resume(false)
                            true
                        }
                    }
                    activePlayer = mp
                    cont.invokeOnCancellation {
                        runCatching {
                            mp.stop()
                            mp.release()
                        }
                        if (activePlayer === mp) activePlayer = null
                    }
                    runCatching { mp.prepareAsync() }.onFailure {
                        if (cont.isActive) cont.resume(false)
                    }
                }
            } finally {
                levelJob.cancel()
                activePlayer?.let { mp ->
                    runCatching { mp.release() }
                }
                activePlayer = null
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun stripWavHeaderIfPresent(data: ByteArray): ByteArray {
        return if (data.size > 44 &&
            data[0] == 'R'.code.toByte() &&
            data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() &&
            data[3] == 'F'.code.toByte()
        ) {
            data.copyOfRange(44, data.size)
        } else {
            data
        }
    }

    private fun playPcm24k(myEpoch: Long, pcm: ByteArray) {
        val minBuf = AudioTrack.getMinBufferSize(
            TTS_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(TTS_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeTrack = track
        track.play()
        try {
            var offset = 0
            var lastEmitMs = 0L
            while (offset < pcm.size && epoch.get() == myEpoch) {
                val slice = minOf(2048, pcm.size - offset)
                val written = track.write(pcm, offset, slice)
                if (written <= 0) break
                val now = System.currentTimeMillis()
                if (now - lastEmitMs >= LEVEL_THROTTLE_MS) {
                    lastEmitMs = now
                    onAudioLevelChanged(computeRms(pcm, offset, written))
                }
                offset += written
            }
            if (epoch.get() == myEpoch) {
                Thread.sleep(160L)
            }
        } finally {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
                track.release()
            }
            if (activeTrack === track) activeTrack = null
        }
    }

    private suspend fun speakWithTunedFallback(
        text: String,
        persona: KairoVoiceOption,
        awaitDone: Boolean
    ) {
        val tts = sysTts
        if (!sysReady || tts == null) {
            onSpeakingChanged(false)
            onAudioLevelChanged(0f)
            return
        }
        runCatching {
            val wantedGender = if (persona.gender == VoiceGender.FEMALE) "female" else "male"
            val match = tts.voices?.firstOrNull { v ->
                val langOk = v.locale.language == "hi" || (v.locale.language == "en" && v.locale.country == "IN")
                val nameOk = v.name.lowercase().contains(wantedGender) ||
                    (persona.gender == VoiceGender.FEMALE && v.name.lowercase().let { "ene" in it || "end" in it || "hin-x-hie" in it || "ind" in it })
                langOk && nameOk
            }
            if (match != null) tts.voice = match
        }
        tts.setPitch(persona.ttsPitch)
        tts.setSpeechRate(persona.ttsRate)
        val uttId = "kairo_${System.currentTimeMillis()}"
        if (awaitDone) {
            val waiter = CompletableDeferred<Unit>()
            utteranceWaiters[uttId] = waiter
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId)
            try {
                withTimeout(25_000L) { waiter.await() }
            } catch (_: Exception) {
                utteranceWaiters.remove(uttId)
            }
        } else {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId)
        }
    }

    fun stop() {
        epoch.incrementAndGet()
        playJob?.cancel()
        playJob = null
        utteranceWaiters.values.forEach { it.complete(Unit) }
        utteranceWaiters.clear()
        activePlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        activePlayer = null
        activeTrack?.let { trk ->
            runCatching {
                if (trk.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    trk.pause()
                    trk.flush()
                    trk.stop()
                }
                trk.release()
            }
        }
        activeTrack = null
        runCatching { sysTts?.stop() }
        onSpeakingChanged(false)
        onAudioLevelChanged(0f)
    }

    fun release() {
        stop()
        runCatching { sysTts?.shutdown() }
        sysTts = null
        scope.cancel()
    }

    private fun computeRms(pcm: ByteArray, offset: Int, length: Int): Float {
        if (length < 2) return 0.18f
        var sumSq = 0.0
        var count = 0
        var i = offset
        val end = (offset + length - 1).coerceAtMost(pcm.size - 1)
        while (i < end) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val norm = ((hi shl 8) or lo) / 32768.0
            sumSq += norm * norm
            count++
            i += 2
        }
        if (count == 0) return 0.18f
        return (sqrt(sumSq / count).toFloat() * 3.8f).coerceIn(0.14f, 1f)
    }
}

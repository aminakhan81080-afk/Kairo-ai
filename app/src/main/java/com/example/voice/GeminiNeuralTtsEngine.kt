package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

private const val TTS_TAG = "KairoNeuralTts"
private const val GEMINI_TTS_MODEL = "gemini-3.1-flash-tts-preview"
private const val TTS_SAMPLE_RATE = 24_000
private const val TTS_TIMEOUT_MS = 18_000L

/**
 * Dual-tier Voice Engine for normal text chat:
 * 1. Primary: Native Gemini Neural TTS (`gemini-3.1-flash-tts-preview`) for expressive human voice!
 * 2. Fallback: Persona-tuned Android TextToSpeech (male/female voice matching + pitch/rate) if offline/unavailable.
 */
class GeminiNeuralTtsEngine(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onAudioLevelChanged: (Float) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val epoch = AtomicLong(0L)
    private var playJob: Job? = null
    @Volatile private var activeTrack: AudioTrack? = null

    private var sysTts: TextToSpeech? = null
    private var sysReady = false

    init {
        sysTts = TextToSpeech(context.applicationContext) { status ->
            sysReady = status == TextToSpeech.SUCCESS
            if (sysReady) {
                sysTts?.language = Locale("en", "IN")
                sysTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakingChanged(true)
                        onAudioLevelChanged(0.55f)
                    }

                    override fun onDone(utteranceId: String?) {
                        onSpeakingChanged(false)
                        onAudioLevelChanged(0f)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        onSpeakingChanged(false)
                        onAudioLevelChanged(0f)
                    }
                })
            }
        }
    }

    fun speak(rawText: String, persona: KairoVoiceOption) {
        val cleaned = rawText
            .replace(Regex("[*#`_~>]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(550)
        if (cleaned.isBlank()) return

        stop()
        val myEpoch = epoch.incrementAndGet()
        playJob = scope.launch {
            onSpeakingChanged(true)
            onAudioLevelChanged(0.22f)
            val neuralSuccess = try {
                val pcmBytes = fetchGeminiTtsPcm(cleaned, persona)
                if (epoch.get() != myEpoch) return@launch
                if (pcmBytes != null && pcmBytes.isNotEmpty()) {
                    playPcm24k(myEpoch, pcmBytes)
                    true
                } else {
                    false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TTS_TAG, "Neural TTS unavailable, falling back to tuned device voice: ${e.message}")
                false
            }

            if (epoch.get() != myEpoch) return@launch
            if (neuralSuccess) {
                onSpeakingChanged(false)
                onAudioLevelChanged(0f)
            } else {
                speakWithTunedFallback(cleaned, persona)
            }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun fetchGeminiTtsPcm(text: String, persona: KairoVoiceOption): ByteArray? =
        withTimeout(TTS_TIMEOUT_MS) {
            val model = Firebase.ai.generativeModel(
                modelName = GEMINI_TTS_MODEL,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(voice = Voice(persona.id))
                }
            )
            val prompt = """
                Delivery Style: ${persona.voiceDirection}
                Speak the following text naturally in expressive Hinglish/English with genuine human emotion, soft breathing, and natural pauses (never read the instructions aloud):
                $text
            """.trimIndent()
            val response = model.generateContent(prompt)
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
            while (offset < pcm.size && epoch.get() == myEpoch) {
                val slice = minOf(2048, pcm.size - offset)
                val written = track.write(pcm, offset, slice)
                if (written <= 0) break
                onAudioLevelChanged(computeRms(pcm, offset, written))
                offset += written
            }
            // Wait briefly for tail drain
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

    private fun speakWithTunedFallback(text: String, persona: KairoVoiceOption) {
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
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kairo_${System.currentTimeMillis()}")
    }

    fun stop() {
        epoch.incrementAndGet()
        playJob?.cancel()
        playJob = null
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

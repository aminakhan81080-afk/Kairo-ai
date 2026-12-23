package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ActivityDetectionConfig
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveGenerationConfig
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveServerSetupComplete
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveServerToolCallCancellation
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RealtimeInputConfig
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.activityDetectionConfig
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.realtimeInputConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh

private const val TAG = "KairoLiveVoice"
private const val LIVE_MODEL_PRIMARY = "gemini-4-live"
private const val LIVE_MODEL_FALLBACK = "gemini-3.8-live"
private const val LIVE_CONNECT_TIMEOUT_MS = 14_000L
private const val MIC_SAMPLE_RATE = 16_000
private const val PLAYBACK_SAMPLE_RATE = 24_000
private const val MIC_CHUNK_BYTES = 1280 // 40ms mono PCM16 at 16kHz
private const val GAIN_SPEAKER = 3.0
private const val GAIN_HEADSET = 1.9
private const val BOOST_SPEAKER_MB = 1200
private const val BOOST_HEADSET_MB = 600

enum class LiveVoiceState(val badge: String) {
    IDLE("READY"),
    CONNECTING("CONNECTING"),
    LISTENING("LISTENING"),
    SPEAKING("SPEAKING"),
    RUNNING_TOOL("ACTION"),
    MUTED("MUTED"),
    ERROR("ERROR")
}

data class KairoVoiceOption(
    val id: String,
    val label: String,
    val vibe: String
)

val KAIRO_LIVE_VOICES = listOf(
    KairoVoiceOption("Zephyr", "Zephyr", "Natural"),
    KairoVoiceOption("Aoede", "Aoede", "Warm"),
    KairoVoiceOption("Puck", "Puck", "Energetic"),
    KairoVoiceOption("Kore", "Kore", "Calm"),
    KairoVoiceOption("Charon", "Charon", "Deep"),
    KairoVoiceOption("Fenrir", "Fenrir", "Bold")
)

/**
 * Full-duplex bidirectional Gemini Live Voice Session via native Firebase AI Logic.
 * Only activates while the user opens the Live Voice screen (Play-policy compliant).
 */
@OptIn(PublicPreviewAPI::class)
class KairoLiveVoiceSession(
    private val context: Context
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(LiveVoiceState.IDLE)
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    private val _selectedVoice = MutableStateFlow(KAIRO_LIVE_VOICES.first())
    val selectedVoice: StateFlow<KairoVoiceOption> = _selectedVoice.asStateFlow()

    private val _userTranscript = MutableStateFlow("")
    val userTranscript: StateFlow<String> = _userTranscript.asStateFlow()

    private val _aiTranscript = MutableStateFlow("")
    val aiTranscript: StateFlow<String> = _aiTranscript.asStateFlow()

    private val _statusBadge = MutableStateFlow("Gemini 4 Live Ready")
    val statusBadge: StateFlow<String> = _statusBadge.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    var onTurnCompleted: ((userText: String, aiText: String) -> Unit)? = null
    var onExecuteDeviceCommand: (suspend (command: String) -> String)? = null
    var onRememberFact: (suspend (title: String, detail: String) -> String)? = null

    private val isMutedFlag = AtomicBoolean(false)
    private val isModelSpeaking = AtomicBoolean(false)
    private val sessionGen = AtomicLong(0L)
    private val playbackEpoch = AtomicLong(0L)
    private val goAwayRequested = AtomicBoolean(false)

    @Volatile private var activeJob: Job? = null
    @Volatile private var liveSession: LiveSession? = null
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var playbackChannel: Channel<Pair<Long, ByteArray>>? = null

    private var aec: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var externalHeadsetConnected = false
    private var lastSystemPrompt = ""
    private var lastContextSummary = ""
    private var reconnectCount = 0

    fun setVoice(voice: KairoVoiceOption) {
        _selectedVoice.value = voice
        if (_state.value != LiveVoiceState.IDLE && _state.value != LiveVoiceState.ERROR) {
            start(lastSystemPrompt, lastContextSummary, voice)
        }
    }

    fun toggleMute() {
        val next = !isMutedFlag.get()
        isMutedFlag.set(next)
        _muted.value = next
        if (next && _state.value == LiveVoiceState.LISTENING) {
            _state.value = LiveVoiceState.MUTED
        } else if (!next && _state.value == LiveVoiceState.MUTED) {
            _state.value = LiveVoiceState.LISTENING
        }
    }

    fun start(
        systemPrompt: String,
        recentContext: String,
        voice: KairoVoiceOption = _selectedVoice.value
    ) {
        lastSystemPrompt = systemPrompt
        lastContextSummary = recentContext
        _selectedVoice.value = voice
        _errorMessage.value = null
        isMutedFlag.set(false)
        _muted.value = false
        reconnectCount = 0
        launchInternal(systemPrompt, recentContext, voice)
    }

    private fun launchInternal(
        systemPrompt: String,
        recentContext: String,
        voice: KairoVoiceOption
    ) {
        val myGen = sessionGen.incrementAndGet()
        activeJob?.cancel()
        cleanupLiveConnectionOnly()
        releaseAudioResources()

        _state.value = LiveVoiceState.CONNECTING
        _statusBadge.value = "Connecting Gemini Live..."
        _userTranscript.value = ""
        _aiTranscript.value = ""
        _audioLevel.value = 0.08f
        goAwayRequested.set(false)

        activeJob = sessionScope.launch {
            try {
                val mergedPrompt = buildString {
                    appendLine(systemPrompt.ifBlank { "You are Kairo, a natural, warm, sharp AI voice companion." })
                    appendLine("Reply naturally like a real phone call: concise, conversational, fluent in Hinglish or English to match the user.")
                    appendLine("Use run_device_action for safe device shortcuts (flashlight, battery, alarm, timer, opening apps, logging quick expenses).")
                    appendLine("Use remember_fact whenever the user asks you to remember a preference or note.")
                    if (recentContext.isNotBlank()) {
                        appendLine()
                        appendLine("RECENT CHAT CONTEXT:")
                        appendLine(recentContext.take(1200))
                    }
                }

                val liveConfig = liveGenerationConfig {
                    responseModality = ResponseModality.AUDIO
                    speechConfig = SpeechConfig(voice = Voice(voice.id))
                    inputAudioTranscription = AudioTranscriptionConfig()
                    outputAudioTranscription = AudioTranscriptionConfig()
                    realtimeInputConfig = realtimeInputConfig {
                        activityHandling = RealtimeInputConfig.ActivityHandling.INTERRUPT
                        automaticActivityDetection = activityDetectionConfig {
                            startSensitivity = ActivityDetectionConfig.Sensitivity.HIGH
                            endSensitivity = ActivityDetectionConfig.Sensitivity.LOW
                            prefixPaddingMs = 600
                            silenceDurationMs = 500
                        }
                    }
                }

                val tools = listOf(
                    Tool.functionDeclarations(
                        listOf(
                            FunctionDeclaration(
                                name = "run_device_action",
                                description = "Execute a safe local phone shortcut like toggling flashlight, checking battery, logging a quick expense (e.g., 'chai 40'), or launching an app/alarm.",
                                parameters = mapOf(
                                    "command" to Schema.string(description = "Short natural command to run.")
                                )
                            ),
                            FunctionDeclaration(
                                name = "remember_fact",
                                description = "Save a personal fact, note, or preference to Kairo memory when the user says remember this.",
                                parameters = mapOf(
                                    "title" to Schema.string(description = "Short 2-5 word title"),
                                    "detail" to Schema.string(description = "Exact fact or note to remember")
                                )
                            )
                        )
                    )
                )

                val sysContent = content("system") { text(mergedPrompt) }
                val (session, modelName) = connectWithFailover(liveConfig, tools, sysContent)
                if (isStale(myGen)) {
                    runCatching { session.close() }
                    return@launch
                }

                liveSession = session
                val modelBadge = if (modelName == LIVE_MODEL_PRIMARY) "Gemini 4 Live" else "Gemini 3.8 Live"
                _statusBadge.value = "$modelBadge • ${voice.label}"
                _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                _audioLevel.value = 0.14f

                configureAudioRouting()
                val queue = Channel<Pair<Long, ByteArray>>(capacity = 128)
                playbackChannel = queue

                val playbackJob = launch(Dispatchers.IO) { runPlaybackLoop(myGen, queue) }
                val captureJob = launch(Dispatchers.IO) { runMicCaptureLoop(myGen, session) }
                val receiveJob = launch(Dispatchers.IO) { runReceiveLoop(myGen, session, queue, modelBadge, voice.label) }

                receiveJob.join()
                captureJob.cancel()
                playbackJob.cancel()

                if (!isStale(myGen) && goAwayRequested.getAndSet(false) && reconnectCount < 2) {
                    reconnectCount++
                    Log.i(TAG, "Auto-reconnecting Live session after GoAway (#$reconnectCount)")
                    launchInternal(systemPrompt, recentContext, voice)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isStale(myGen)) {
                    val msg = e.localizedMessage ?: e.javaClass.simpleName
                    Log.e(TAG, "Live voice error: $msg", e)
                    _errorMessage.value = msg
                    _statusBadge.value = "Live Connection Error"
                    _state.value = LiveVoiceState.ERROR
                    cleanupLiveConnectionOnly()
                    releaseAudioResources()
                }
            } finally {
                if (!isStale(myGen)) {
                    isModelSpeaking.set(false)
                    releaseAudioResources()
                    if (_state.value != LiveVoiceState.ERROR) {
                        _state.value = LiveVoiceState.IDLE
                    }
                    _audioLevel.value = 0f
                }
            }
        }
    }

    private suspend fun connectWithFailover(
        liveConfig: LiveGenerationConfig,
        tools: List<Tool>,
        systemInstruction: Content
    ): Pair<LiveSession, String> {
        var firstError: Exception? = null
        for (modelName in listOf(LIVE_MODEL_PRIMARY, LIVE_MODEL_FALLBACK)) {
            try {
                val model = Firebase.ai.liveModel(
                    modelName = modelName,
                    generationConfig = liveConfig,
                    tools = tools,
                    systemInstruction = systemInstruction
                )
                val session = withTimeout(LIVE_CONNECT_TIMEOUT_MS) { model.connect() }
                return session to modelName
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Live model $modelName failed: ${e.message}")
                if (firstError == null) firstError = e
            }
        }
        throw firstError ?: IllegalStateException("Could not connect to Gemini Live.")
    }

    private fun configureAudioRouting() {
        try {
            previousAudioMode = audioManager.mode
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            externalHeadsetConnected = devices.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (!externalHeadsetConnected) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        runCatching { audioManager.setCommunicationDevice(speaker) }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                }
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                focusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio routing warning", e)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runMicCaptureLoop(myGen: Long, session: LiveSession) {
        val minBuf = AudioRecord.getMinBufferSize(
            MIC_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(MIC_CHUNK_BYTES * 2)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MIC_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            throw IllegalStateException("Microphone could not initialize for Live Voice.")
        }
        audioRecord = record
        val sid = record.audioSessionId
        if (AcousticEchoCanceler.isAvailable()) {
            aec = runCatching { AcousticEchoCanceler.create(sid)?.apply { enabled = true } }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching { NoiseSuppressor.create(sid)?.apply { enabled = true } }.getOrNull()
        }
        if (AutomaticGainControl.isAvailable()) {
            agc = runCatching { AutomaticGainControl.create(sid)?.apply { enabled = true } }.getOrNull()
        }

        val buffer = ByteArray(MIC_CHUNK_BYTES)
        val silence = ByteArray(MIC_CHUNK_BYTES)
        record.startRecording()
        try {
            while (currentCoroutineContext().isActive && !isStale(myGen) && !session.isClosed()) {
                val read = record.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                if (read <= 0) {
                    delay(10L)
                    continue
                }
                if (isMutedFlag.get()) {
                    runCatching { session.sendAudioRealtime(InlineData(silence, "audio/pcm")) }
                    _audioLevel.value = 0.04f
                    continue
                }
                val pcm = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                if (!isModelSpeaking.get()) {
                    _audioLevel.value = computeRms(pcm, 0, pcm.size)
                }
                try {
                    session.sendAudioRealtime(InlineData(pcm, "audio/pcm"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (session.isClosed() || isStale(myGen)) break
                    Log.w(TAG, "sendAudioRealtime warning: ${e.message}")
                    delay(40L)
                }
            }
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
            if (audioRecord === record) audioRecord = null
        }
    }

    private suspend fun runPlaybackLoop(
        myGen: Long,
        channel: Channel<Pair<Long, ByteArray>>
    ) {
        val minBuf = AudioTrack.getMinBufferSize(
            PLAYBACK_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(PLAYBACK_SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
            }
            .build().apply { setVolume(AudioTrack.getMaxVolume()) }

        loudnessEnhancer = runCatching {
            LoudnessEnhancer(track.audioSessionId).apply {
                setTargetGain(if (externalHeadsetConnected) BOOST_HEADSET_MB else BOOST_SPEAKER_MB)
                enabled = true
            }
        }.getOrNull()

        audioTrack = track
        track.play()
        try {
            for ((chunkEpoch, rawPcm) in channel) {
                if (isStale(myGen)) break
                if (chunkEpoch != playbackEpoch.get()) continue
                val gain = if (externalHeadsetConnected) GAIN_HEADSET else GAIN_SPEAKER
                val boosted = softAmplifyPcm16(rawPcm, gain)
                var offset = 0
                while (offset < boosted.size && !isStale(myGen) && chunkEpoch == playbackEpoch.get()) {
                    val slice = minOf(2048, boosted.size - offset)
                    val written = track.write(boosted, offset, slice)
                    if (written <= 0) break
                    _audioLevel.value = computeRms(boosted, offset, written).coerceAtLeast(0.32f)
                    offset += written
                }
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
            if (audioTrack === track) audioTrack = null
        }
    }

    private suspend fun runReceiveLoop(
        myGen: Long,
        session: LiveSession,
        queue: Channel<Pair<Long, ByteArray>>,
        modelBadge: String,
        voiceLabel: String
    ) {
        val userTurn = StringBuilder()
        val aiTurn = StringBuilder()
        session.receive().collect { message ->
            if (isStale(myGen)) return@collect
            when (message) {
                is LiveServerSetupComplete -> {
                    _statusBadge.value = "$modelBadge • $voiceLabel"
                    _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                }

                is LiveServerContent -> {
                    if (message.interrupted) {
                        flushPlayback()
                        _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                    }
                    val inText = message.inputTranscription?.text
                    if (!inText.isNullOrEmpty()) {
                        userTurn.append(inText)
                        _userTranscript.value = userTurn.toString().trim()
                        if (!isModelSpeaking.get()) {
                            _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                        }
                    }
                    val outText = message.outputTranscription?.text
                    if (!outText.isNullOrEmpty()) {
                        aiTurn.append(outText)
                        _aiTranscript.value = aiTurn.toString().trim()
                    }
                    val epoch = playbackEpoch.get()
                    for (part in message.content?.parts.orEmpty()) {
                        if (part is InlineDataPart && part.inlineData.isNotEmpty()) {
                            if (!isModelSpeaking.getAndSet(true)) {
                                _state.value = LiveVoiceState.SPEAKING
                            }
                            queue.trySend(epoch to part.inlineData)
                        }
                    }
                    if (message.turnComplete) {
                        isModelSpeaking.set(false)
                        _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                        val u = userTurn.toString().trim()
                        val a = aiTurn.toString().trim()
                        if (u.isNotBlank() || a.isNotBlank()) {
                            onTurnCompleted?.invoke(u, a)
                        }
                        userTurn.clear()
                        aiTurn.clear()
                    }
                }

                is LiveServerToolCall -> {
                    val calls = message.functionCalls
                    if (calls.isNotEmpty()) {
                        handleToolCalls(myGen, session, calls, modelBadge, voiceLabel)
                    }
                }

                is LiveServerToolCallCancellation -> {
                    _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                }

                is LiveServerGoAway -> {
                    goAwayRequested.set(true)
                }
            }
        }
    }

    private suspend fun handleToolCalls(
        myGen: Long,
        session: LiveSession,
        calls: List<FunctionCallPart>,
        modelBadge: String,
        voiceLabel: String
    ) {
        _state.value = LiveVoiceState.RUNNING_TOOL
        val responses = mutableListOf<FunctionResponsePart>()
        for (call in calls) {
            if (isStale(myGen)) return
            val result = when (call.name) {
                "run_device_action" -> {
                    val cmd = call.args["command"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    _statusBadge.value = "Running: ${cmd.take(26)}"
                    if (cmd.isNotBlank()) {
                        runCatching { onExecuteDeviceCommand?.invoke(cmd) }
                            .getOrElse { "Action failed: ${it.message}" }
                            ?: "Device command ready."
                    } else "Empty command."
                }

                "remember_fact" -> {
                    val title = call.args["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val detail = call.args["detail"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (title.isNotBlank() && detail.isNotBlank()) {
                        runCatching { onRememberFact?.invoke(title, detail) }
                            .getOrElse { "Save failed: ${it.message}" }
                            ?: "Saved to Kairo Memory."
                    } else "Missing memory title or detail."
                }

                else -> "Unsupported tool: ${call.name}"
            }
            responses += FunctionResponsePart(
                name = call.name,
                response = JsonObject(mapOf("result" to JsonPrimitive(result))),
                id = call.id
            )
        }
        if (!isStale(myGen) && !session.isClosed()) {
            runCatching { session.sendFunctionResponse(responses) }
            _statusBadge.value = "$modelBadge • $voiceLabel"
            _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
        }
    }

    fun sendTextPrompt(text: String) {
        val active = liveSession ?: return
        val clean = text.trim()
        if (active.isClosed() || clean.isBlank()) return
        sessionScope.launch {
            _userTranscript.value = clean
            runCatching { active.send(clean, turnComplete = true) }
        }
    }

    fun sendVisionBitmap(bitmap: Bitmap, prompt: String = "Describe what you see clearly in 2-3 short lines.") {
        val active = liveSession ?: return
        if (active.isClosed()) return
        sessionScope.launch {
            val scaled = scaleBitmap(bitmap, 768)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
            val bytes = baos.toByteArray()
            _userTranscript.value = "Shared a photo"
            runCatching {
                active.send(
                    content("user") {
                        inlineData(bytes, "image/jpeg")
                        text(prompt)
                    },
                    turnComplete = true
                )
            }
        }
    }

    private fun flushPlayback() {
        playbackEpoch.incrementAndGet()
        isModelSpeaking.set(false)
        playbackChannel?.let { ch -> while (ch.tryReceive().isSuccess) { } }
        audioTrack?.let { trk ->
            runCatching {
                if (trk.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    trk.pause()
                    trk.flush()
                    trk.play()
                }
            }
        }
    }

    fun stop() {
        sessionGen.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        cleanupLiveConnectionOnly()
        releaseAudioResources()
        isModelSpeaking.set(false)
        _audioLevel.value = 0f
        _state.value = LiveVoiceState.IDLE
        _statusBadge.value = "Gemini 4 Live Ready"
    }

    fun release() {
        stop()
        sessionScope.cancel()
    }

    private fun cleanupLiveConnectionOnly() {
        val s = liveSession
        liveSession = null
        if (s != null) {
            sessionScope.launch { runCatching { s.close() } }
        }
        playbackChannel?.close()
        playbackChannel = null
    }

    private fun releaseAudioResources() {
        runCatching { aec?.release() }; aec = null
        runCatching { noiseSuppressor?.release() }; noiseSuppressor = null
        runCatching { agc?.release() }; agc = null
        runCatching { loudnessEnhancer?.release() }; loudnessEnhancer = null

        audioRecord?.let { rec ->
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        audioRecord = null

        audioTrack?.let { trk ->
            runCatching {
                if (trk.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    trk.pause()
                    trk.flush()
                    trk.stop()
                }
                trk.release()
            }
        }
        audioTrack = null

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = previousAudioMode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        }
    }

    private fun isStale(myGen: Long): Boolean = sessionGen.get() != myGen

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun softAmplifyPcm16(pcm: ByteArray, gain: Double): ByteArray {
        val out = ByteArray(pcm.size)
        var i = 0
        while (i + 1 < pcm.size) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val norm = (sample / 32768.0) * gain
            val limited = if (abs(norm) <= 0.78) norm else tanh(norm) * 0.98
            val clamped = (limited * 32767.0).toInt().coerceIn(-32768, 32767)
            out[i] = (clamped and 0xFF).toByte()
            out[i + 1] = ((clamped shr 8) and 0xFF).toByte()
            i += 2
        }
        return out
    }

    private fun computeRms(pcm: ByteArray, offset: Int, length: Int): Float {
        if (length < 2) return 0.1f
        var sumSq = 0.0
        var count = 0
        var i = offset
        val end = (offset + length - 1).coerceAtMost(pcm.size - 1)
        while (i < end) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val norm = sample / 32768.0
            sumSq += norm * norm
            count++
            i += 2
        }
        if (count == 0) return 0.1f
        return (sqrt(sumSq / count).toFloat() * 3.8f).coerceIn(0.08f, 1f)
    }
}

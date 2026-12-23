package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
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
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.example.hub.CustomApiClient
import com.example.hub.CustomApiStore
import com.example.hub.VoiceEngineMode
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh

private const val TAG = "KairoLiveVoice"
private const val LIVE_MODEL_PRIMARY = "gemini-4-live"
private const val LIVE_MODEL_FALLBACK = "gemini-3.8-live"
private const val LIVE_CONNECT_TIMEOUT_MS = 14_000L
private const val MIC_SAMPLE_RATE = 16_000
private const val PLAYBACK_SAMPLE_RATE = 24_000
private const val PLAYBACK_BYTES_PER_MS = 48L // 24kHz * 2 bytes/sample = 48 bytes/ms
private const val MIC_CHUNK_BYTES = 1280 // 40ms mono PCM16 at 16kHz
// Clean distortion-free studio gains so hardware AEC isn't saturated on speakerphone
private const val GAIN_SPEAKER = 1.45
private const val GAIN_HEADSET = 1.65
private const val BOOST_SPEAKER_MB = 300
private const val BOOST_HEADSET_MB = 400
private const val SPEAKER_TAIL_GUARD_MS = 550L
private const val HEADSET_TAIL_GUARD_MS = 120L
private const val AUDIO_LEVEL_THROTTLE_MS = 80L

enum class LiveVoiceState(val badge: String) {
    IDLE("READY"),
    CONNECTING("CONNECTING"),
    LISTENING("LISTENING"),
    SPEAKING("SPEAKING"),
    RUNNING_TOOL("ACTION"),
    MUTED("MUTED"),
    ERROR("ERROR")
}

/**
 * Full-duplex bidirectional Gemini Live Voice Session via native Firebase AI Logic.
 * Only activates while the user opens the Live Voice screen (Play-policy compliant).
 */
@OptIn(PublicPreviewAPI::class)
class KairoLiveVoiceSession(
    private val context: Context,
    private val apiStore: CustomApiStore? = null
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wsClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(LiveVoiceState.IDLE)
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    private val _selectedVoice = MutableStateFlow(KAIRO_LIVE_VOICES.first())
    val selectedVoice: StateFlow<KairoVoiceOption> = _selectedVoice.asStateFlow()

    private val _voiceEngineMode = MutableStateFlow(
        apiStore?.loadVoiceEngineMode() ?: VoiceEngineMode.GEMINI
    )
    val voiceEngineMode: StateFlow<VoiceEngineMode> = _voiceEngineMode.asStateFlow()

    private val _userTranscript = MutableStateFlow("")
    val userTranscript: StateFlow<String> = _userTranscript.asStateFlow()

    private val _aiTranscript = MutableStateFlow("")
    val aiTranscript: StateFlow<String> = _aiTranscript.asStateFlow()

    private val _statusBadge = MutableStateFlow(
        if (_voiceEngineMode.value == VoiceEngineMode.UNIVERSAL_AI) "Universal AI Live Ready" else "Gemini 4 Live Ready"
    )
    val statusBadge: StateFlow<String> = _statusBadge.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _muted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _isHeadsetMode = MutableStateFlow(false)
    val isHeadsetMode: StateFlow<Boolean> = _isHeadsetMode.asStateFlow()

    private val _echoGuardActive = MutableStateFlow(false)
    val echoGuardActive: StateFlow<Boolean> = _echoGuardActive.asStateFlow()

    var onTurnCompleted: ((userText: String, aiText: String) -> Unit)? = null
    var onExecuteDeviceCommand: (suspend (command: String) -> String)? = null
    var onRememberFact: (suspend (title: String, detail: String) -> String)? = null

    private val isMutedFlag = AtomicBoolean(false)
    private val isModelSpeaking = AtomicBoolean(false)
    private val isActivelyPlayingAudio = AtomicBoolean(false)
    private val turnCompletePendingDrain = AtomicBoolean(false)
    private val queuedAudioChunks = AtomicInteger(0)
    private val expectedDrainFinishMs = AtomicLong(0L)
    private val tailEchoGuardUntilMs = AtomicLong(0L)
    private val sessionGen = AtomicLong(0L)
    private val playbackEpoch = AtomicLong(0L)
    private val goAwayRequested = AtomicBoolean(false)

    @Volatile private var activeJob: Job? = null
    @Volatile private var liveSession: LiveSession? = null
    @Volatile private var universalWs: WebSocket? = null
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var playbackChannel: Channel<Pair<Long, ByteArray>>? = null
    @Volatile private var externalHeadsetConnected = false

    private var aec: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var deviceCallback: AudioDeviceCallback? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var lastSystemPrompt = ""
    private var lastContextSummary = ""
    private var reconnectCount = 0

    fun setVoice(voice: KairoVoiceOption) {
        _selectedVoice.value = voice
        if (_state.value != LiveVoiceState.IDLE && _state.value != LiveVoiceState.ERROR) {
            start(lastSystemPrompt, lastContextSummary, voice)
        }
    }

    fun setVoiceEngineMode(mode: VoiceEngineMode) {
        if (_voiceEngineMode.value == mode) return
        _voiceEngineMode.value = mode
        apiStore?.saveVoiceEngineMode(mode)
        if (_state.value == LiveVoiceState.IDLE || _state.value == LiveVoiceState.ERROR) {
            _statusBadge.value = if (mode == VoiceEngineMode.UNIVERSAL_AI) {
                "Universal AI Live Ready"
            } else {
                "Gemini 4 Live Ready"
            }
            _errorMessage.value = null
            if (_state.value == LiveVoiceState.ERROR) {
                _state.value = LiveVoiceState.IDLE
            }
        } else {
            start(lastSystemPrompt, lastContextSummary, _selectedVoice.value)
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

        val activeMode = _voiceEngineMode.value
        _state.value = LiveVoiceState.CONNECTING
        _statusBadge.value = if (activeMode == VoiceEngineMode.UNIVERSAL_AI) {
            "Connecting Universal AI Live..."
        } else {
            "Connecting Gemini Live..."
        }
        _userTranscript.value = ""
        _aiTranscript.value = ""
        _audioLevel.value = 0.08f
        goAwayRequested.set(false)

        activeJob = sessionScope.launch {
            try {
                val mergedPrompt = buildString {
                    appendLine(voice.genderGrammarRule)
                    appendLine()
                    appendLine(voice.personaPrompt)
                    if (systemPrompt.isNotBlank()) {
                        appendLine()
                        appendLine("USER CONTEXT & PREFERENCES:")
                        appendLine(systemPrompt.take(650))
                    }
                    appendLine()
                    appendLine("Reply naturally like a real phone call: concise, expressive, warm, and fluent in Hinglish or English to match the user.")
                    appendLine("SPEECH LISTENING ACCURACY: The user speaks natural Indian English, Hindi, and Hinglish (mixed Hindi + English like 'bhai Rahul ko whatsapp kar', 'kya kar rahi ho', 'aaj weather kaisa hai'). Interpret Hindi/Hinglish accents and proper Indian names accurately without hallucinating unrelated English words.")
                    appendLine("Use run_device_action immediately whenever the user asks to message someone on WhatsApp (e.g. 'whatsapp Rahul hello' or 'Begum ko message karo'), call a contact ('call Rahul'), send SMS ('sms Rahul hello'), open an app ('open instagram' / 'open spotify' / 'open settings'), tap/click something on screen ('tap Begum', 'click Send'), read what is on screen ('read screen'), scroll ('scroll down'/'scroll up'), type text ('type hello'), search YouTube/Maps ('youtube lofi' / 'maps mumbai'), set an alarm, toggle flashlight, check battery/time, go Home/Back/Recents/Notifications, or log an expense.")
                    appendLine("Use remember_fact whenever the user asks you to remember a preference or note.")
                    if (recentContext.isNotBlank()) {
                        appendLine()
                        appendLine("RECENT CHAT CONTEXT (note: follow ONLY the current gender rule below even if old chat used a different voice):")
                        appendLine(recentContext.take(1000))
                    }
                    appendLine()
                    appendLine(voice.genderGrammarRule)
                }

                if (activeMode == VoiceEngineMode.UNIVERSAL_AI) {
                    runUniversalLiveSession(myGen, mergedPrompt, voice)
                    return@launch
                }

                val liveConfig = liveGenerationConfig {
                    responseModality = ResponseModality.AUDIO
                    speechConfig = SpeechConfig(voice = Voice(voice.id))
                    inputAudioTranscription = AudioTranscriptionConfig()
                    outputAudioTranscription = AudioTranscriptionConfig()
                    realtimeInputConfig = realtimeInputConfig {
                        activityHandling = RealtimeInputConfig.ActivityHandling.INTERRUPT
                        automaticActivityDetection = activityDetectionConfig {
                            startSensitivity = ActivityDetectionConfig.Sensitivity.LOW
                            endSensitivity = ActivityDetectionConfig.Sensitivity.LOW
                            prefixPaddingMs = 450
                            silenceDurationMs = 750
                        }
                    }
                }

                val tools = listOf(
                    Tool.functionDeclarations(
                        listOf(
                            FunctionDeclaration(
                                name = "run_device_action",
                                description = "Execute a real Android phone action: send/open WhatsApp chat by name or number ('whatsapp Rahul hello' or 'Begum ko message karo'), call/dial a contact ('call Rahul'), send SMS ('sms Rahul hi'), tap/click visible label on screen ('tap Begum', 'click Send'), read visible screen text ('read screen'), scroll ('scroll down' or 'scroll up'), type into active field ('type hello'), open any app ('open instagram', 'open telegram', 'open spotify', 'open youtube', 'open chrome', 'open camera', 'open gmail', 'open whatsapp', 'open settings'), search YouTube or Maps ('youtube song', 'maps cafe'), set alarm ('alarm 7:30 am'), toggle flashlight ('torch on/off'), global actions ('go home', 'go back', 'recents', 'notifications'), check battery/time/date, or log expense ('chai 40').",
                                parameters = mapOf(
                                    "command" to Schema.string(description = "Clean short action command like 'Begum ko message karo', 'whatsapp Rahul kal milte hain', 'tap Begum', 'read screen', 'scroll down', 'type hello', 'call Mom', or 'go home'.")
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
                    resetPlaybackState()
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

    private suspend fun runUniversalLiveSession(
        myGen: Long,
        mergedPrompt: String,
        voice: KairoVoiceOption
    ) {
        val bridgeConfig = apiStore?.universalBridgeConfig()
            ?: throw IllegalStateException("Universal AI Bridge URL missing. Set it in Hub → AI APIs or switch to Gemini Voice.")
        val wsUrl = CustomApiClient.buildUniversalLiveVoiceWsUrl(bridgeConfig)
            ?: throw IllegalStateException("Universal AI Bridge URL must start with https:// (Hub → AI APIs).")

        val opened = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        val queue = Channel<Pair<Long, ByteArray>>(capacity = 128)
        val userTurn = StringBuilder()
        val aiTurn = StringBuilder()

        val rb = Request.Builder().url(wsUrl)
        val key = bridgeConfig.apiKey.trim()
        if (key.isNotBlank()) {
            rb.addHeader("Authorization", "Bearer $key")
            rb.addHeader("x-api-key", key)
        }

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (isStale(myGen)) {
                    runCatching { webSocket.close(1000, "stale") }
                    return
                }
                val setupPayload = JSONObject().apply {
                    put("type", "setup")
                    put("voice", voice.id)
                    put("gender", if (voice.gender == VoiceGender.FEMALE) "female" else "male")
                    put("systemPrompt", mergedPrompt)
                    put("sampleRate", MIC_SAMPLE_RATE)
                    put("outputSampleRate", PLAYBACK_SAMPLE_RATE)
                    put("model", bridgeConfig.model.ifBlank { "auto" })
                }
                webSocket.send(setupPayload.toString())
                opened.complete(Unit)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (isStale(myGen)) return
                enqueueUniversalAudio(bytes.toByteArray(), queue)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (isStale(myGen)) return
                runCatching {
                    val obj = JSONObject(text)
                    val err = obj.optString("error").ifBlank { obj.optString("errorMessage") }
                    if (err.isNotBlank()) {
                        _errorMessage.value = err
                        _statusBadge.value = "Universal AI Live Error"
                        _state.value = LiveVoiceState.ERROR
                        if (!opened.isCompleted) opened.completeExceptionally(IllegalStateException(err))
                        closed.complete(Unit)
                        return
                    }
                    val type = obj.optString("type").lowercase()
                    if (type == "interrupted" || obj.optBoolean("interrupted", false)) {
                        val now = System.currentTimeMillis()
                        val speakerEchoProtected = !externalHeadsetConnected &&
                            (isActivelyPlayingAudio.get() || now < tailEchoGuardUntilMs.get())
                        if (!speakerEchoProtected) {
                            flushPlayback()
                            _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                        }
                    }
                    val uChunk = obj.optString("userTranscript")
                        .ifBlank { obj.optString("inputTranscript") }
                        .ifBlank { obj.optString("input_transcription") }
                    if (uChunk.isNotBlank()) {
                        if (uChunk.length > userTurn.length && uChunk.startsWith(userTurn.toString())) {
                            userTurn.clear()
                        }
                        userTurn.append(uChunk)
                        _userTranscript.value = userTurn.toString().trim()
                    }
                    val aChunk = obj.optString("aiTranscript")
                        .ifBlank { obj.optString("outputTranscript") }
                        .ifBlank { obj.optString("output_transcription") }
                        .ifBlank { obj.optString("transcript") }
                        .ifBlank { obj.optString("text") }
                    if (aChunk.isNotBlank() && type != "user_transcript") {
                        if (aChunk.length > aiTurn.length && aChunk.startsWith(aiTurn.toString())) {
                            aiTurn.clear()
                        }
                        aiTurn.append(aChunk)
                        _aiTranscript.value = aiTurn.toString().trim()
                    }
                    val audioB64 = obj.optString("audio")
                        .ifBlank { obj.optString("audioBase64") }
                        .ifBlank { obj.optString("pcm") }
                        .ifBlank { obj.optString("data").takeIf { type.contains("audio") }.orEmpty() }
                    if (audioB64.isNotBlank()) {
                        val clean = audioB64.substringAfter("base64,", audioB64)
                        val pcm = Base64.decode(clean, Base64.DEFAULT)
                        if (pcm.isNotEmpty()) enqueueUniversalAudio(pcm, queue)
                    }
                    if (type == "tool_call" || obj.has("toolCall")) {
                        val toolObj = obj.optJSONObject("toolCall") ?: obj
                        val name = toolObj.optString("name")
                        val callId = toolObj.optString("id", "u_call")
                        val cmd = toolObj.optJSONObject("args")?.optString("command")
                            ?: toolObj.optString("command")
                        if (name == "run_device_action" && cmd.isNotBlank()) {
                            sessionScope.launch {
                                _state.value = LiveVoiceState.RUNNING_TOOL
                                _statusBadge.value = "Running: ${cmd.take(24)}"
                                val res = runCatching { onExecuteDeviceCommand?.invoke(cmd) }
                                    .getOrElse { "Action failed: ${it.message}" } ?: "Done."
                                val reply = JSONObject().apply {
                                    put("type", "tool_response")
                                    put("id", callId)
                                    put("name", name)
                                    put("result", res)
                                }
                                webSocket.send(reply.toString())
                                if (!isStale(myGen)) {
                                    _statusBadge.value = "Universal AI • ${voice.label}"
                                    _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                                }
                            }
                        }
                    }
                    if (type == "turn_complete" || obj.optBoolean("turnComplete", false)) {
                        val hasAudioLeft = queuedAudioChunks.get() > 0 ||
                            System.currentTimeMillis() < expectedDrainFinishMs.get()
                        if (hasAudioLeft) {
                            turnCompletePendingDrain.set(true)
                        } else {
                            turnCompletePendingDrain.set(false)
                            isActivelyPlayingAudio.set(false)
                            isModelSpeaking.set(false)
                            _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                        }
                        val u = userTurn.toString().trim()
                        val a = aiTurn.toString().trim()
                        if (u.isNotBlank() || a.isNotBlank()) {
                            onTurnCompleted?.invoke(u, a)
                        }
                        userTurn.clear()
                        aiTurn.clear()
                    }
                }.onFailure { err ->
                    Log.w(TAG, "Universal WS message parse warning: ${err.message}")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val hint = if (response != null && response.code == 404) {
                    "Universal AI Bridge does not expose /api/live-voice yet (HTTP 404). Switch to Gemini Voice above."
                } else {
                    t.localizedMessage ?: "Universal AI Live connection failed."
                }
                if (!opened.isCompleted) {
                    opened.completeExceptionally(IllegalStateException(hint))
                } else if (!isStale(myGen)) {
                    _errorMessage.value = hint
                    _statusBadge.value = "Universal AI Live Error"
                    _state.value = LiveVoiceState.ERROR
                }
                closed.complete(Unit)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.complete(Unit)
            }
        }

        val ws = wsClient.newWebSocket(rb.build(), listener)
        universalWs = ws
        withTimeout(LIVE_CONNECT_TIMEOUT_MS) { opened.await() }
        if (isStale(myGen)) {
            runCatching { ws.close(1000, "stale") }
            return
        }

        _statusBadge.value = "Universal AI • ${voice.label}"
        _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
        _audioLevel.value = 0.14f

        configureAudioRouting()
        playbackChannel = queue
        val scope = kotlinx.coroutines.coroutineScope {
            val playbackJob = launch(Dispatchers.IO) { runPlaybackLoop(myGen, queue) }
            val captureJob = launch(Dispatchers.IO) {
                runMicCaptureLoopInternal(
                    myGen = myGen,
                    isOpen = { !closed.isCompleted },
                    sendAudio = { pcm ->
                        val b64 = Base64.encodeToString(pcm, Base64.NO_WRAP)
                        val msg = JSONObject().apply {
                            put("type", "audio")
                            put("mimeType", "audio/pcm;rate=$MIC_SAMPLE_RATE")
                            put("data", b64)
                        }
                        ws.send(msg.toString())
                    }
                )
            }
            closed.await()
            captureJob.cancel()
            playbackJob.cancel()
        }
        @Suppress("UNUSED_EXPRESSION")
        scope
    }

    private fun enqueueUniversalAudio(pcm: ByteArray, queue: Channel<Pair<Long, ByteArray>>) {
        turnCompletePendingDrain.set(false)
        if (!isModelSpeaking.getAndSet(true)) {
            _state.value = LiveVoiceState.SPEAKING
            if (!externalHeadsetConnected) {
                _echoGuardActive.value = true
            }
        }
        val epoch = playbackEpoch.get()
        if (queue.trySend(epoch to pcm).isSuccess) {
            queuedAudioChunks.incrementAndGet()
        }
    }

    private fun detectExternalHeadset(): Boolean {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
    }

    private fun refreshAudioRoutingForDeviceChange() {
        val connected = detectExternalHeadset()
        externalHeadsetConnected = connected
        _isHeadsetMode.value = connected
        runCatching {
            loudnessEnhancer?.setTargetGain(if (connected) BOOST_HEADSET_MB else BOOST_SPEAKER_MB)
        }
        runCatching {
            if (!connected) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        audioManager.setCommunicationDevice(speaker)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
        }
        if (connected) {
            _echoGuardActive.value = false
        }
    }

    private fun configureAudioRouting() {
        try {
            previousAudioMode = audioManager.mode
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            refreshAudioRoutingForDeviceChange()
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    refreshAudioRoutingForDeviceChange()
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    refreshAudioRoutingForDeviceChange()
                }
            }
            deviceCallback = cb
            audioManager.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))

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

    private suspend fun runMicCaptureLoop(myGen: Long, session: LiveSession) {
        runMicCaptureLoopInternal(
            myGen = myGen,
            isOpen = { !session.isClosed() },
            sendAudio = { pcm -> session.sendAudioRealtime(InlineData(pcm, "audio/pcm")) }
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun runMicCaptureLoopInternal(
        myGen: Long,
        isOpen: () -> Boolean,
        sendAudio: suspend (ByteArray) -> Unit
    ) {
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
            // Keep AGC off on speakerphone so it does not pump room hiss or speaker echo tail
            agc = runCatching {
                AutomaticGainControl.create(sid)?.apply { enabled = externalHeadsetConnected }
            }.getOrNull()
        }

        val buffer = ByteArray(MIC_CHUNK_BYTES)
        val silence = ByteArray(MIC_CHUNK_BYTES)
        var dcPrevIn = 0f
        var dcPrevOut = 0f
        var lastLevelPushMs = 0L

        record.startRecording()
        try {
            while (currentCoroutineContext().isActive && !isStale(myGen) && isOpen()) {
                val read = record.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                if (read <= 0) {
                    delay(10L)
                    continue
                }
                val now = System.currentTimeMillis()
                // Clear speaking state smoothly only after actual AudioTrack drain finishes
                if (turnCompletePendingDrain.get() &&
                    queuedAudioChunks.get() <= 0 &&
                    now >= expectedDrainFinishMs.get()
                ) {
                    turnCompletePendingDrain.set(false)
                    isActivelyPlayingAudio.set(false)
                    isModelSpeaking.set(false)
                    if (_state.value == LiveVoiceState.SPEAKING) {
                        _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                    }
                } else if (isActivelyPlayingAudio.get() &&
                    queuedAudioChunks.get() <= 0 &&
                    now >= expectedDrainFinishMs.get()
                ) {
                    isActivelyPlayingAudio.set(false)
                }

                // Speakerphone Echo Guard: gate mic to pure silence while Kairo speaks + tail decay
                // Headset mode stays full-duplex so user can talk over Kairo naturally anytime.
                val speakingOrTail = isModelSpeaking.get() ||
                    isActivelyPlayingAudio.get() ||
                    now < tailEchoGuardUntilMs.get()
                val echoLocked = !externalHeadsetConnected && speakingOrTail
                if (_echoGuardActive.value != echoLocked) {
                    _echoGuardActive.value = echoLocked
                }

                if (isMutedFlag.get() || echoLocked) {
                    runCatching { sendAudio(silence) }
                    if (isMutedFlag.get() && now - lastLevelPushMs >= AUDIO_LEVEL_THROTTLE_MS) {
                        lastLevelPushMs = now
                        _audioLevel.value = 0.04f
                    }
                    continue
                }

                val pcm = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                // Single-pole DC blocker removes mic DC offset & sub-bass rumble cleanly
                var i = 0
                while (i + 1 < pcm.size) {
                    val lo = pcm[i].toInt() and 0xFF
                    val hi = pcm[i + 1].toInt()
                    val sample = ((hi shl 8) or lo).toFloat()
                    val filtered = (sample - dcPrevIn) + (0.995f * dcPrevOut)
                    dcPrevIn = sample
                    dcPrevOut = filtered
                    val outSample = filtered.toInt().coerceIn(-32768, 32767)
                    pcm[i] = (outSample and 0xFF).toByte()
                    pcm[i + 1] = ((outSample shr 8) and 0xFF).toByte()
                    i += 2
                }

                if (!isModelSpeaking.get() && now - lastLevelPushMs >= AUDIO_LEVEL_THROTTLE_MS) {
                    lastLevelPushMs = now
                    _audioLevel.value = computeRms(pcm, 0, pcm.size)
                }
                try {
                    sendAudio(pcm)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isOpen() || isStale(myGen)) break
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
        var lastPlaybackLevelMs = 0L
        try {
            for ((chunkEpoch, rawPcm) in channel) {
                if (isStale(myGen)) break
                if (chunkEpoch != playbackEpoch.get()) {
                    queuedAudioChunks.updateAndGet { (it - 1).coerceAtLeast(0) }
                    continue
                }
                isActivelyPlayingAudio.set(true)
                val gain = if (externalHeadsetConnected) GAIN_HEADSET else GAIN_SPEAKER
                val boosted = softAmplifyPcm16(rawPcm, gain)
                var offset = 0
                while (offset < boosted.size && !isStale(myGen) && chunkEpoch == playbackEpoch.get()) {
                    val slice = minOf(2048, boosted.size - offset)
                    val written = track.write(boosted, offset, slice)
                    if (written <= 0) break
                    val now = System.currentTimeMillis()
                    val chunkMs = (written / PLAYBACK_BYTES_PER_MS).coerceAtLeast(1L)
                    val newFinish = maxOf(expectedDrainFinishMs.get(), now) + chunkMs
                    expectedDrainFinishMs.set(newFinish)
                    val tailMs = if (externalHeadsetConnected) HEADSET_TAIL_GUARD_MS else SPEAKER_TAIL_GUARD_MS
                    tailEchoGuardUntilMs.set(newFinish + tailMs)
                    if (now - lastPlaybackLevelMs >= AUDIO_LEVEL_THROTTLE_MS) {
                        lastPlaybackLevelMs = now
                        _audioLevel.value = computeRms(boosted, offset, written).coerceAtLeast(0.32f)
                    }
                    offset += written
                }
                queuedAudioChunks.updateAndGet { (it - 1).coerceAtLeast(0) }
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
                        val now = System.currentTimeMillis()
                        val speakerEchoProtected = !externalHeadsetConnected &&
                            (isActivelyPlayingAudio.get() || now < tailEchoGuardUntilMs.get())
                        if (!speakerEchoProtected) {
                            flushPlayback()
                            _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                        } else {
                            Log.d(TAG, "Ignored stray speakerphone echo interrupt during active playback.")
                        }
                    }
                    val inText = message.inputTranscription?.text
                    if (!inText.isNullOrEmpty()) {
                        userTurn.append(inText)
                        _userTranscript.value = userTurn.toString().trim()
                        if (!isModelSpeaking.get() && !isActivelyPlayingAudio.get()) {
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
                            turnCompletePendingDrain.set(false)
                            if (!isModelSpeaking.getAndSet(true)) {
                                _state.value = LiveVoiceState.SPEAKING
                                if (!externalHeadsetConnected) {
                                    _echoGuardActive.value = true
                                }
                            }
                            if (queue.trySend(epoch to part.inlineData).isSuccess) {
                                queuedAudioChunks.incrementAndGet()
                            }
                        }
                    }
                    if (message.turnComplete) {
                        val hasAudioLeft = queuedAudioChunks.get() > 0 ||
                            System.currentTimeMillis() < expectedDrainFinishMs.get()
                        if (hasAudioLeft) {
                            // Let runMicCaptureLoop clear speaking/echo guard right after the last syllable drains
                            turnCompletePendingDrain.set(true)
                        } else {
                            turnCompletePendingDrain.set(false)
                            isActivelyPlayingAudio.set(false)
                            isModelSpeaking.set(false)
                            _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
                        }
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
        val clean = text.trim()
        if (clean.isBlank()) return
        val ws = universalWs
        if (ws != null) {
            sessionScope.launch {
                _userTranscript.value = clean
                val payload = JSONObject().apply {
                    put("type", "text")
                    put("text", clean)
                    put("turnComplete", true)
                }
                runCatching { ws.send(payload.toString()) }
            }
            return
        }
        val active = liveSession ?: return
        if (active.isClosed()) return
        sessionScope.launch {
            _userTranscript.value = clean
            runCatching { active.send(clean, turnComplete = true) }
        }
    }

    fun sendVisionBitmap(bitmap: Bitmap, prompt: String = "Describe what you see clearly in 2-3 short lines.") {
        val ws = universalWs
        if (ws != null) {
            sessionScope.launch {
                val scaled = scaleBitmap(bitmap, 768)
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                _userTranscript.value = "Shared a photo"
                val payload = JSONObject().apply {
                    put("type", "image")
                    put("mimeType", "image/jpeg")
                    put("data", b64)
                    put("prompt", prompt)
                    put("turnComplete", true)
                }
                runCatching { ws.send(payload.toString()) }
            }
            return
        }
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

    /**
     * Manual 1-tap interrupt for speakerphone mode so users can cut Kairo off anytime
     * while keeping speakerphone echo guard enabled to stop accidental self-interruption.
     */
    fun forceInterruptAndListen() {
        flushPlayback()
        _echoGuardActive.value = false
        _state.value = if (isMutedFlag.get()) LiveVoiceState.MUTED else LiveVoiceState.LISTENING
        _audioLevel.value = 0.14f
    }

    private fun resetPlaybackState() {
        isModelSpeaking.set(false)
        isActivelyPlayingAudio.set(false)
        turnCompletePendingDrain.set(false)
        queuedAudioChunks.set(0)
        expectedDrainFinishMs.set(0L)
        tailEchoGuardUntilMs.set(0L)
        _echoGuardActive.value = false
    }

    private fun flushPlayback() {
        playbackEpoch.incrementAndGet()
        resetPlaybackState()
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
        resetPlaybackState()
        _audioLevel.value = 0f
        _state.value = LiveVoiceState.IDLE
        _statusBadge.value = if (_voiceEngineMode.value == VoiceEngineMode.UNIVERSAL_AI) {
            "Universal AI Live Ready"
        } else {
            "Gemini 4 Live Ready"
        }
    }

    fun release() {
        stop()
        sessionScope.cancel()
    }

    private fun cleanupLiveConnectionOnly() {
        val ws = universalWs
        universalWs = null
        if (ws != null) {
            runCatching { ws.close(1000, "closed") }
        }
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
            deviceCallback?.let { audioManager.unregisterAudioDeviceCallback(it) }
            deviceCallback = null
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

    /**
     * Linear studio output with clean peak safety limiter above 0.88 (zero harmonic distortion
     * on consonants so hardware AEC stays locked without clipping speakerphone output).
     */
    private fun softAmplifyPcm16(pcm: ByteArray, gain: Double): ByteArray {
        val out = ByteArray(pcm.size)
        var i = 0
        while (i + 1 < pcm.size) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val norm = (sample / 32768.0) * gain
            val mag = abs(norm)
            val limited = if (mag <= 0.88) norm else sign(norm) * (0.88 + 0.11 * tanh((mag - 0.88) / 0.11))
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

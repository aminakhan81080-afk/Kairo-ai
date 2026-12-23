package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.LocalEnterFloatingPip
import com.example.R
import com.example.device.SafeIntents
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidObsidian
import com.example.hub.VoiceEngineMode
import com.example.voice.KAIRO_LIVE_VOICES
import com.example.voice.KairoLiveVoiceSession
import com.example.voice.LiveVoiceState
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun LiveVoiceOverlay(
    session: KairoLiveVoiceSession,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onVoiceSelected: (com.example.voice.KairoVoiceOption) -> Unit = {}
) {
    val context = LocalContext.current
    val enterFloatingPip = LocalEnterFloatingPip.current
    val state by session.state.collectAsStateWithLifecycle()
    val selectedVoice by session.selectedVoice.collectAsStateWithLifecycle()
    val voiceEngineMode by session.voiceEngineMode.collectAsStateWithLifecycle()
    val statusBadge by session.statusBadge.collectAsStateWithLifecycle()
    val userTranscript by session.userTranscript.collectAsStateWithLifecycle()
    val aiTranscript by session.aiTranscript.collectAsStateWithLifecycle()
    val errorMsg by session.errorMessage.collectAsStateWithLifecycle()
    val audioLevel by session.audioLevel.collectAsStateWithLifecycle()
    val muted by session.muted.collectAsStateWithLifecycle()
    val isHeadsetMode by session.isHeadsetMode.collectAsStateWithLifecycle()
    val echoGuardActive by session.echoGuardActive.collectAsStateWithLifecycle()

    var showCaptions by remember { mutableStateOf(true) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var quickText by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val bmp: Bitmap? = SafeIntents.decodeScaledBitmap(context, uri, 768)
            if (bmp != null) session.sendVisionBitmap(bmp)
        }
    }

    LaunchedEffect(state) {
        if (state == LiveVoiceState.CONNECTING) elapsedSec = 0
        while (state == LiveVoiceState.LISTENING || state == LiveVoiceState.SPEAKING || state == LiveVoiceState.MUTED || state == LiveVoiceState.RUNNING_TOOL) {
            delay(1000L)
            elapsedSec++
        }
    }

    BackHandler { onClose() }

    val accent by animateColorAsState(
        targetValue = when (state) {
            LiveVoiceState.SPEAKING -> ElectricCyan
            LiveVoiceState.LISTENING -> SignalEmerald
            LiveVoiceState.RUNNING_TOOL -> PlasmaViolet
            LiveVoiceState.CONNECTING -> PlasmaViolet
            LiveVoiceState.MUTED -> Color(0xFFF59E0B)
            LiveVoiceState.ERROR -> AlertCoral
            LiveVoiceState.IDLE -> ElectricCyan
        },
        animationSpec = tween(280),
        label = "live_accent"
    )

    val liveScale by animateFloatAsState(
        targetValue = 1f + (audioLevel.coerceIn(0f, 1f) * 0.16f),
        animationSpec = tween(90),
        label = "orb_level_scale"
    )

    val isRingActive = state == LiveVoiceState.CONNECTING ||
        state == LiveVoiceState.LISTENING ||
        state == LiveVoiceState.SPEAKING ||
        state == LiveVoiceState.RUNNING_TOOL
    val spin: Float
    val breathe: Float
    if (isRingActive) {
        val transition = rememberInfiniteTransition(label = "live_ring")
        val animSpin by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
            label = "ring_spin"
        )
        val animBreathe by transition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "ring_breathe"
        )
        spin = animSpin
        breathe = animBreathe
    } else {
        spin = 0f
        breathe = 1f
    }

    val timerText = remember(elapsedSec) {
        String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF060A13), VoidObsidian, Color(0xFF090F1E))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .align(Alignment.Center)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "KAIRO LIVE",
                        style = MaterialTheme.typography.titleLarge,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$statusBadge • $timerText",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { enterFloatingPip() },
                        modifier = Modifier.testTag("live_pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Float Kairo in mini window",
                            tint = ElectricCyan
                        )
                    }
                    StatusBadge(text = state.badge, color = accent)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Voice Selector Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KAIRO_LIVE_VOICES.forEach { voice ->
                    val active = selectedVoice.id == voice.id
                    Surface(
                        onClick = {
                            session.setVoice(voice)
                            onVoiceSelected(voice)
                        },
                        color = if (active) CyanContainer else SurfaceElevated,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, if (active) ElectricCyan else OutlineSubtle),
                        modifier = Modifier.testTag("live_voice_${voice.id.lowercase()}")
                    ) {
                        Text(
                            text = voice.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) ElectricCyan else TextSecondary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Voice Engine Toggle (independent of whichever text-chat API key is active)
            Surface(
                color = SurfaceSlate,
                shape = CircleShape,
                border = BorderStroke(1.dp, OutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VoiceEngineMode.entries.forEach { mode ->
                        val active = voiceEngineMode == mode
                        val tag = if (mode == VoiceEngineMode.GEMINI) "live_engine_gemini" else "live_engine_universal"
                        Surface(
                            onClick = { session.setVoiceEngineMode(mode) },
                            color = if (active) {
                                if (mode == VoiceEngineMode.GEMINI) CyanContainer else PlasmaViolet.copy(alpha = 0.25f)
                            } else {
                                Color.Transparent
                            },
                            shape = CircleShape,
                            border = if (active) {
                                BorderStroke(
                                    1.dp,
                                    if (mode == VoiceEngineMode.GEMINI) ElectricCyan else PlasmaViolet
                                )
                            } else null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(tag)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) {
                                        if (mode == VoiceEngineMode.GEMINI) ElectricCyan else Color(0xFFD8B4FE)
                                    } else {
                                        TextSecondary
                                    },
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Hero Reactive Live Orb
            Box(
                modifier = Modifier.size(250.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val baseR = size.minDimension / 2f - 8f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.28f), Color.Transparent),
                            center = c,
                            radius = baseR * (0.95f + audioLevel * 0.25f)
                        ),
                        radius = baseR * (0.95f + audioLevel * 0.25f),
                        center = c
                    )
                    drawArc(
                        color = accent.copy(alpha = 0.85f),
                        startAngle = spin,
                        sweepAngle = 125f,
                        useCenter = false,
                        topLeft = Offset(c.x - baseR + 12f, c.y - baseR + 12f),
                        size = Size((baseR - 12f) * 2f, (baseR - 12f) * 2f),
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = PlasmaViolet.copy(alpha = 0.7f),
                        startAngle = spin + 180f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(c.x - baseR + 22f, c.y - baseR + 22f),
                        size = Size((baseR - 22f) * 2f, (baseR - 22f) * 2f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(176.dp)
                        .scale(if (state == LiveVoiceState.CONNECTING) breathe else liveScale)
                        .clip(CircleShape)
                        .border(2.5.dp, Brush.linearGradient(listOf(accent, PlasmaViolet)), CircleShape)
                        .background(VoidObsidian)
                        .clickable(enabled = state == LiveVoiceState.SPEAKING) {
                            session.forceInterruptAndListen()
                        }
                        .testTag("live_avatar_interrupt"),
                    contentAlignment = Alignment.Center
                ) {
                    com.example.ui.components.AnimatedTalkingAvatar(
                        closedResId = selectedVoice.avatarClosedResId,
                        openResId = selectedVoice.avatarOpenResId,
                        isSpeaking = state == LiveVoiceState.SPEAKING,
                        isListening = state == LiveVoiceState.LISTENING,
                        audioLevel = audioLevel,
                        contentDescription = "${selectedVoice.displayName} Live Avatar",
                        modifier = Modifier.fillMaxSize()
                    )
                    if (state == LiveVoiceState.CONNECTING) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(VoidObsidian.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = ElectricCyan, strokeWidth = 3.dp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Audio Routing & Echo Guard Badge
            Surface(
                color = SurfaceElevated,
                shape = CircleShape,
                border = BorderStroke(
                    1.dp,
                    when {
                        isHeadsetMode -> SignalEmerald.copy(alpha = 0.55f)
                        echoGuardActive -> ElectricCyan.copy(alpha = 0.65f)
                        else -> OutlineSubtle
                    }
                )
            ) {
                Text(
                    text = when {
                        isHeadsetMode -> "Full-Duplex • Headset Connected"
                        echoGuardActive -> "Echo Guard ON • Speaker Protected"
                        else -> "Speaker Echo Guard • Ready"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        isHeadsetMode -> SignalEmerald
                        echoGuardActive -> ElectricCyan
                        else -> TextSecondary
                    },
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = when (state) {
                    LiveVoiceState.CONNECTING -> if (voiceEngineMode == VoiceEngineMode.UNIVERSAL_AI) {
                        "Opening Universal AI Live channel..."
                    } else {
                        "Opening clean Gemini Live channel..."
                    }
                    LiveVoiceState.LISTENING -> "Speak naturally in Hindi, Hinglish, or English."
                    LiveVoiceState.SPEAKING -> if (isHeadsetMode) {
                        "Kairo is speaking (speak anytime to interrupt)."
                    } else {
                        "Kairo is speaking (tap avatar to interrupt)."
                    }
                    LiveVoiceState.RUNNING_TOOL -> "Executing your live action..."
                    LiveVoiceState.MUTED -> "Microphone muted — tap Mic to resume."
                    LiveVoiceState.ERROR -> errorMsg ?: "Could not connect to Live Voice."
                    LiveVoiceState.IDLE -> "Ready for Live Voice."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state == LiveVoiceState.ERROR) AlertCoral else TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.weight(1f))

            // Live Captions Card
            AnimatedVisibility(visible = showCaptions && (userTranscript.isNotBlank() || aiTranscript.isNotBlank())) {
                GlassCard(borderColor = accent.copy(alpha = 0.35f)) {
                    if (userTranscript.isNotBlank()) {
                        Text("YOU", style = MaterialTheme.typography.labelSmall, color = SignalEmerald, fontWeight = FontWeight.Bold)
                        Text(userTranscript, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 3)
                    }
                    if (userTranscript.isNotBlank() && aiTranscript.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (aiTranscript.isNotBlank()) {
                        Text("KAIRO", style = MaterialTheme.typography.labelSmall, color = ElectricCyan, fontWeight = FontWeight.Bold)
                        Text(aiTranscript, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 4)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick Text Inject Bar inside Live Call
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = quickText,
                    onValueChange = { quickText = it },
                    placeholder = { Text("Type inside live call...", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = OutlineSubtle,
                        focusedContainerColor = SurfaceSlate,
                        unfocusedContainerColor = SurfaceSlate,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("live_quick_text")
                )
                Surface(
                    color = ElectricCyan,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (quickText.isNotBlank()) {
                                session.sendTextPrompt(quickText)
                                quickText = ""
                            }
                        }
                        .testTag("live_quick_send")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send text to live call", tint = VoidObsidian, modifier = Modifier.size(20.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Call Control Dock
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = SurfaceElevated,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier.size(54.dp)
                ) {
                    IconButton(
                        onClick = { showCaptions = !showCaptions },
                        modifier = Modifier.testTag("live_captions_toggle")
                    ) {
                        Icon(
                            imageVector = if (showCaptions) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                            contentDescription = if (showCaptions) "Hide captions" else "Show captions",
                            tint = if (showCaptions) ElectricCyan else TextSecondary
                        )
                    }
                }

                Surface(
                    color = SurfaceElevated,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, PlasmaViolet.copy(alpha = 0.55f)),
                    modifier = Modifier.size(54.dp)
                ) {
                    IconButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.testTag("live_vision_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ImageSearch,
                            contentDescription = "Share photo in live call",
                            tint = PlasmaViolet
                        )
                    }
                }

                if (state == LiveVoiceState.ERROR) {
                    Surface(
                        color = SignalEmerald,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onRetry)
                            .testTag("live_retry_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reconnect live call", tint = VoidObsidian, modifier = Modifier.size(28.dp))
                        }
                    }
                } else {
                    Surface(
                        color = if (muted) Color(0xFFF59E0B) else SignalEmerald,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable { session.toggleMute() }
                            .testTag("live_mute_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = if (muted) "Unmute microphone" else "Mute microphone",
                                tint = VoidObsidian,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                Surface(
                    color = AlertCoral,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose)
                        .testTag("live_end_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.CallEnd, contentDescription = "End live voice call", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

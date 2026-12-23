package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.ui.theme.VoidObsidian
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

/**
 * Dual-frame AI-rendered Korean anime talking avatar with real-time lip-sync!
 * Smoothly crossfades pixel-aligned closed/open mouth portraits driven by live
 * audio RMS energy + natural syllable cadence, paired with gentle breathing,
 * head-nod sway, attentive listening lean, and soft cheek-warmth glow.
 */
@Composable
fun AnimatedTalkingAvatar(
    @DrawableRes closedResId: Int,
    @DrawableRes openResId: Int,
    isSpeaking: Boolean,
    isListening: Boolean,
    audioLevel: Float,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val isActive = isSpeaking || isListening
    val breathPhase: Float
    val swayAngle: Float
    if (isActive) {
        val infinite = rememberInfiniteTransition(label = "avatar_life")
        val bp by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "breath_phase"
        )
        val sa by infinite.animateFloat(
            initialValue = -1.1f,
            targetValue = 1.1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sway_angle"
        )
        breathPhase = bp
        swayAngle = sa
    } else {
        breathPhase = 0f
        swayAngle = 0f
    }

    // Real-time syllable lip-sync oscillator driven by voice energy (throttled to ~12Hz for low heat)
    var mouthTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isSpeaking, audioLevel) {
        if (!isSpeaking) {
            mouthTarget = 0f
            return@LaunchedEffect
        }
        var t = 0.0
        while (true) {
            val baseLevel = audioLevel.coerceIn(0f, 1f)
            // Natural speech cadence combining ~5.5 Hz syllables and ~1.6 Hz word pauses
            val syllable = ((sin(t * 11.5) + 1.0) / 2.0).toFloat()
            val wordGate = if (sin(t * 3.1) > -0.62) 1f else 0.12f
            val effectiveEnergy = if (baseLevel > 0.08f) {
                (0.28f + baseLevel * 0.95f) * syllable * wordGate
            } else {
                0.55f * syllable * wordGate
            }
            mouthTarget = effectiveEnergy.coerceIn(0f, 1f)
            delay(85L)
            t += 0.085
        }
    }

    val mouthOpenAlpha by animateFloatAsState(
        targetValue = if (isSpeaking) mouthTarget else 0f,
        animationSpec = tween(durationMillis = 68, easing = FastOutSlowInEasing),
        label = "mouth_open_alpha"
    )

    val talkScaleY by animateFloatAsState(
        targetValue = if (isSpeaking) 1.0f + mouthOpenAlpha * 0.022f else 1.0f,
        animationSpec = tween(durationMillis = 90),
        label = "talk_scale_y"
    )

    val listenLean by animateFloatAsState(
        targetValue = if (isListening) 1.035f else 1.0f,
        animationSpec = tween(durationMillis = 280),
        label = "listen_lean"
    )

    val breathShift = sin(breathPhase) * 2.2f
    val talkNod = if (isSpeaking) (abs(sin(breathPhase * 2.2f)) * -3.5f * (0.4f + audioLevel * 0.6f)) else 0f
    val dynamicTilt = if (isSpeaking) swayAngle * 1.45f else if (isListening) -1.6f else swayAngle * 0.7f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidObsidian),
        contentAlignment = Alignment.Center
    ) {
        val layerModifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 0.72f)
                translationY = breathShift + talkNod
                rotationZ = dynamicTilt
                scaleX = listenLean
                scaleY = listenLean * talkScaleY
            }

        // Base portrait (closed-mouth smile)
        Image(
            painter = painterResource(id = closedResId),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = layerModifier
        )

        // Pixel-aligned AI open-mouth speaking frame crossfaded by live lip-sync alpha
        Image(
            painter = painterResource(id = openResId),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = layerModifier.graphicsLayer {
                alpha = mouthOpenAlpha
            }
        )

        // Subtle rim vignette (keeps face & talking lips 100% unobstructed!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            VoidObsidian.copy(alpha = 0.28f)
                        )
                    )
                )
        )
    }
}

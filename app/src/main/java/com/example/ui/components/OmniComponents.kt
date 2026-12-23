package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AvatarState
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSlate
import com.example.ui.theme.VoidObsidian
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun OmniOrbStage(
    avatarState: AvatarState,
    orbSize: Dp = 188.dp,
    avatarClosedResId: Int = R.drawable.img_avatar_aanya,
    avatarOpenResId: Int = R.drawable.img_avatar_aanya_open,
    audioLevel: Float = 0f,
    modifier: Modifier = Modifier
) {
    val accentColor by animateColorAsState(
        targetValue = when (avatarState) {
            AvatarState.IDLE -> ElectricCyan
            AvatarState.LISTENING -> SignalEmerald
            AvatarState.THINKING -> PlasmaViolet
            AvatarState.SPEAKING -> ElectricCyan
            AvatarState.PILOTING -> PlasmaViolet
            AvatarState.ALERT -> AlertCoral
        },
        animationSpec = tween(350),
        label = "avatar_accent"
    )

    val isAnimating = avatarState != AvatarState.IDLE
    val spin: Float
    val pulse: Float
    val wavePhase: Float
    if (isAnimating) {
        val transition = rememberInfiniteTransition(label = "orb_anim")
        val s by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (avatarState) {
                        AvatarState.THINKING, AvatarState.ALERT -> 2600
                        else -> 4800
                    },
                    easing = LinearEasing
                )
            ),
            label = "orb_spin"
        )
        val p by transition.animateFloat(
            initialValue = 0.98f,
            targetValue = 1.045f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (avatarState) {
                        AvatarState.ALERT -> 520
                        AvatarState.SPEAKING -> 680
                        else -> 980
                    },
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_pulse"
        )
        val w by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(960, easing = LinearEasing)),
            label = "wave_phase"
        )
        spin = s
        pulse = p
        wavePhase = w
    } else {
        spin = 28f
        pulse = 1f
        wavePhase = 0f
    }
    val speakingBoost = if (avatarState == AvatarState.SPEAKING || avatarState == AvatarState.LISTENING) {
        1f + (audioLevel.coerceIn(0f, 1f) * 0.08f)
    } else 1f

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(orbSize + 44.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = size.minDimension / 2f - 8f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = 0.22f + audioLevel * 0.16f), Color.Transparent),
                        center = center,
                        radius = baseRadius * (1.04f + audioLevel * 0.12f)
                    ),
                    radius = baseRadius * (1.04f + audioLevel * 0.12f),
                    center = center
                )

                drawArc(
                    color = accentColor.copy(alpha = 0.78f),
                    startAngle = spin,
                    sweepAngle = 115f,
                    useCenter = false,
                    topLeft = Offset(center.x - baseRadius, center.y - baseRadius),
                    size = androidx.compose.ui.geometry.Size(baseRadius * 2, baseRadius * 2),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = PlasmaViolet.copy(alpha = 0.55f),
                    startAngle = spin + 180f,
                    sweepAngle = 85f,
                    useCenter = false,
                    topLeft = Offset(center.x - baseRadius, center.y - baseRadius),
                    size = androidx.compose.ui.geometry.Size(baseRadius * 2, baseRadius * 2),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            Box(
                modifier = Modifier
                    .size(orbSize)
                    .scale(pulse * speakingBoost)
                    .clip(CircleShape)
                    .border(
                        width = 2.dp,
                        brush = Brush.linearGradient(listOf(accentColor, PlasmaViolet)),
                        shape = CircleShape
                    )
                    .background(VoidObsidian),
                contentAlignment = Alignment.Center
            ) {
                AnimatedTalkingAvatar(
                    closedResId = avatarClosedResId,
                    openResId = avatarOpenResId,
                    isSpeaking = avatarState == AvatarState.SPEAKING,
                    isListening = avatarState == AvatarState.LISTENING,
                    audioLevel = audioLevel,
                    contentDescription = "Kairo AI Companion Avatar",
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Surface(
            color = accentColor.copy(alpha = 0.12f),
            shape = CircleShape,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (avatarState == AvatarState.LISTENING ||
                    avatarState == AvatarState.SPEAKING ||
                    avatarState == AvatarState.THINKING ||
                    avatarState == AvatarState.ALERT
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (i in 0 until 5) {
                            val h = (5f + 9f * ((sin(wavePhase + i * 0.9f) + 1f) / 2f)).dp
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(h)
                                    .clip(CircleShape)
                                    .background(accentColor)
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                }
                Text(
                    text = avatarState.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = OutlineSubtle,
    containerColor: Color = SurfaceSlate.copy(alpha = 0.9f),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun TelemetryPill(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color = ElectricCyan,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column {
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun StatusBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.14f),
        shape = CircleShape,
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun GlowingPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    accent: Color = ElectricCyan
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = VoidObsidian,
            disabledContainerColor = accent.copy(alpha = 0.3f),
            disabledContentColor = VoidObsidian.copy(alpha = 0.6f)
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

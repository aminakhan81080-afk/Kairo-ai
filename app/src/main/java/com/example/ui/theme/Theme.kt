package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val OmniDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = VoidObsidian,
    primaryContainer = CyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = PlasmaViolet,
    onSecondary = TextPrimary,
    secondaryContainer = VioletContainer,
    onSecondaryContainer = VioletSoft,
    tertiary = SignalEmerald,
    onTertiary = VoidObsidian,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = SignalEmerald,
    error = AlertCoral,
    onError = TextPrimary,
    errorContainer = CoralContainer,
    onErrorContainer = AlertCoral,
    background = VoidObsidian,
    onBackground = TextPrimary,
    surface = SurfaceSlate,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = OutlineSubtle,
    outlineVariant = SurfaceHighlight
)

val OmniShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun OmniTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = OmniDarkColorScheme,
        typography = OmniTypography,
        shapes = OmniShapes,
        content = content
    )
}

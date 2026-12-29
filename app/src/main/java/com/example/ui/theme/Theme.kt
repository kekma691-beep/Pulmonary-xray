package com.example.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalSemanticColors = staticCompositionLocalOf { DarkSemanticColors }

val ExpressiveSpring = spring<Float>(
    stiffness = 380f,
    dampingRatio = 0.65f,
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun PulseXrayTheme(
    darkTheme: Boolean = true,
    palette: AccentPalette = AccentPalette.LAVENDER,
    content: @Composable () -> Unit,
) {
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors
    val colorSpring = spring<Color>(stiffness = 380f, dampingRatio = 0.78f)

    val primary by animateColorAsState(
        targetValue = if (darkTheme) palette.darkPrimary else palette.lightPrimary,
        animationSpec = colorSpring,
        label = "primary",
    )
    val onPrimary by animateColorAsState(
        targetValue = if (darkTheme) palette.darkOnPrimary else palette.lightOnPrimary,
        animationSpec = colorSpring,
        label = "onPrimary",
    )
    val primaryContainer by animateColorAsState(
        targetValue = if (darkTheme) palette.darkPrimaryContainer else palette.lightPrimaryContainer,
        animationSpec = colorSpring,
        label = "primaryContainer",
    )
    val onPrimaryContainer by animateColorAsState(
        targetValue = if (darkTheme) palette.darkOnPrimaryContainer else palette.lightOnPrimaryContainer,
        animationSpec = colorSpring,
        label = "onPrimaryContainer",
    )
    val secondary by animateColorAsState(
        targetValue = if (darkTheme) palette.darkSecondary else palette.lightSecondary,
        animationSpec = colorSpring,
        label = "secondary",
    )
    val secondaryContainer by animateColorAsState(
        targetValue = if (darkTheme) palette.darkSecondaryContainer else palette.lightSecondaryContainer,
        animationSpec = colorSpring,
        label = "secondaryContainer",
    )

    val colorScheme: ColorScheme = if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = Color(0xFF0A192F),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = Color(0xFFD8E8FF),
            tertiary = semantic.connected,
            onTertiary = semantic.onConnected,
            tertiaryContainer = semantic.connectedContainer,
            onTertiaryContainer = semantic.connected,
            background = semantic.surface,
            onBackground = Color(0xFFF0F2F8),
            surface = semantic.surface,
            onSurface = Color(0xFFF0F2F8),
            surfaceVariant = semantic.surfaceContainerHigh,
            onSurfaceVariant = Color(0xFFA6AFC2),
            surfaceContainerLowest = semantic.surfaceLowest,
            surfaceContainerLow = Color(0xFF12151C),
            surfaceContainer = semantic.surfaceContainer,
            surfaceContainerHigh = semantic.surfaceContainerHigh,
            surfaceContainerHighest = semantic.surfaceContainerHighest,
            outline = Color(0xFF42495D),
            outlineVariant = semantic.outlineSubtle,
            error = semantic.danger,
            onError = semantic.onDanger,
            errorContainer = semantic.dangerContainer,
            onErrorContainer = semantic.danger,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = Color(0xFF0E2A47),
            tertiary = semantic.connected,
            onTertiary = semantic.onConnected,
            tertiaryContainer = semantic.connectedContainer,
            onTertiaryContainer = Color(0xFF065F46),
            background = semantic.surface,
            onBackground = Color(0xFF11141C),
            surface = semantic.surface,
            onSurface = Color(0xFF11141C),
            surfaceVariant = semantic.surfaceContainerHigh,
            onSurfaceVariant = Color(0xFF535D70),
            surfaceContainerLowest = semantic.surfaceLowest,
            surfaceContainerLow = Color(0xFFFAFBFE),
            surfaceContainer = semantic.surfaceContainer,
            surfaceContainerHigh = semantic.surfaceContainerHigh,
            surfaceContainerHighest = semantic.surfaceContainerHighest,
            outline = Color(0xFFAAB4C6),
            outlineVariant = semantic.outlineSubtle,
            error = semantic.danger,
            onError = semantic.onDanger,
            errorContainer = semantic.dangerContainer,
            onErrorContainer = Color(0xFF991B1B),
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = ExpressiveShapes,
            content = content,
        )
    }
}

object PulseTheme {
    val semantic: SemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSemanticColors.current
}

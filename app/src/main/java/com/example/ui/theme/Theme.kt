package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.ThemeMode

@Immutable
data class QuadCallExtraColors(
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val cardBorder: Color,
    val answerGreen: Color,
    val endCallRed: Color,
    val mutedText: Color
)

val LocalQuadCallColors = staticCompositionLocalOf {
    QuadCallExtraColors(
        outgoingBubble = Color(0xFF3730A3),
        incomingBubble = Color(0xFF1E293B),
        cardBorder = Color(0xFF232D4B),
        answerGreen = Color(0xFF16A34A),
        endCallRed = Color(0xFFEF4444),
        mutedText = Color(0xFF94A3B8)
    )
}

// Midnight Indigo & Cyan (Dark Theme)
private val MidnightIndigoDarkScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),            // Electric Cyan Accent
    onPrimary = Color(0xFF0B1020),          // Deep Navy text on Cyan buttons
    primaryContainer = Color(0xFF3730A3),   // Deep Indigo
    onPrimaryContainer = Color(0xFFF8FAFC),
    secondary = Color(0xFF818CF8),          // Soft Indigo highlight
    onSecondary = Color(0xFF0B1020),
    background = Color(0xFF0B1020),         // Deep Navy Background
    onBackground = Color(0xFFF8FAFC),       // Crisp White Text
    surface = Color(0xFF141B2D),            // Card, Top Bar & Bottom Nav Surface
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B),     // Search Bar & Secondary Cards
    onSurfaceVariant = Color(0xFF94A3B8),   // Secondary Text
    outline = Color(0xFF232D4B),            // Subtle Borders & Dividers
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF)
)

// Clean Light Theme (for Light Mode toggle in Settings)
private val QuadCallLightScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF0F172A),
    secondary = Color(0xFF4F46E5),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF)
)

private val DarkExtraColors = QuadCallExtraColors(
    outgoingBubble = Color(0xFF3730A3),     // Deep Indigo Outgoing Bubble
    incomingBubble = Color(0xFF1E293B),     // Slate Incoming Bubble
    cardBorder = Color(0xFF232D4B),
    answerGreen = Color(0xFF16A34A),
    endCallRed = Color(0xFFEF4444),
    mutedText = Color(0xFF94A3B8)
)

private val LightExtraColors = QuadCallExtraColors(
    outgoingBubble = Color(0xFF2563EB),
    incomingBubble = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFE2E8F0),
    answerGreen = Color(0xFF16A34A),
    endCallRed = Color(0xFFDC2626),
    mutedText = Color(0xFF64748B)
)

val QuadCallShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun QuadCallTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = if (useDarkTheme) MidnightIndigoDarkScheme else QuadCallLightScheme
    val extraColors = if (useDarkTheme) DarkExtraColors else LightExtraColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !useDarkTheme
                    isAppearanceLightNavigationBars = !useDarkTheme
                }
            }
        }
    }

    CompositionLocalProvider(LocalQuadCallColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = QuadCallShapes,
            content = content
        )
    }
}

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
    val mutedText: Color,
    val glassSurface: Color,
    val cyanGlow: Color,
    val homeBgTop: Color,
    val homeBgMid: Color,
    val homeBgBottom: Color,
    val homeCard: Color,
    val homeCardBorder: Color,
    val homeActionGradTop: Color,
    val homeActionGradBottom: Color,
    val homeActionBorder: Color,
    val homeChatGradStart: Color,
    val homeChatGradEnd: Color,
    val homeChatBorder: Color,
    val homeAvatarGradStart: Color,
    val homeAvatarGradEnd: Color,
    val homeAvatarBorder: Color,
    val homeSilver: Color,
    val homeCyan: Color,
    val homeNavBg: Color,
    val homeNavSelectedPill: Color
)

val LocalQuadCallColors = staticCompositionLocalOf {
    QuadCallExtraColors(
        outgoingBubble = GlassPrimaryContainer,
        incomingBubble = GlassSurfaceContainerHigh,
        cardBorder = GlassSecondary.copy(alpha = 0.45f),
        answerGreen = CallAnswerGreen,
        endCallRed = CallDeclineRed,
        mutedText = GlassOnSurfaceVariant,
        glassSurface = GlassSurfaceContainer.copy(alpha = 0.72f),
        cyanGlow = GlassSecondary,
        homeBgTop = HomeBgTop,
        homeBgMid = HomeBgMid,
        homeBgBottom = HomeBgBottom,
        homeCard = HomeCardSurface,
        homeCardBorder = HomeCardBorder,
        homeActionGradTop = HomeActionGradTop,
        homeActionGradBottom = HomeActionGradBottom,
        homeActionBorder = HomeActionBorder,
        homeChatGradStart = HomeChatGradStart,
        homeChatGradEnd = HomeChatGradEnd,
        homeChatBorder = HomeChatBorder,
        homeAvatarGradStart = HomeAvatarGradStart,
        homeAvatarGradEnd = HomeAvatarGradEnd,
        homeAvatarBorder = HomeAvatarBorder,
        homeSilver = HomeSilver,
        homeCyan = HomeCyan,
        homeNavBg = HomeNavBg,
        homeNavSelectedPill = HomeNavSelectedPill
    )
}

// QuadCall Futuristic Glassmorphism Dark Scheme
private val GlassmorphismDarkScheme = darkColorScheme(
    primary = GlassPrimary,
    onPrimary = GlassOnPrimary,
    primaryContainer = GlassPrimaryContainer,
    onPrimaryContainer = GlassOnPrimaryContainer,
    inversePrimary = GlassInversePrimary,
    secondary = GlassSecondary,
    onSecondary = GlassOnSecondary,
    secondaryContainer = GlassSecondaryContainer,
    onSecondaryContainer = GlassOnSecondaryContainer,
    tertiary = GlassTertiary,
    onTertiary = GlassOnTertiary,
    tertiaryContainer = GlassTertiaryContainer,
    onTertiaryContainer = GlassOnTertiaryContainer,
    background = GlassBackground,
    onBackground = GlassOnBackground,
    surface = GlassSurfaceContainer,
    onSurface = GlassOnSurface,
    surfaceVariant = GlassSurfaceContainerHigh,
    onSurfaceVariant = GlassOnSurfaceVariant,
    surfaceContainerLowest = GlassSurfaceContainerLowest,
    surfaceContainerLow = GlassSurfaceContainerLow,
    surfaceContainer = GlassSurfaceContainer,
    surfaceContainerHigh = GlassSurfaceContainerHigh,
    surfaceContainerHighest = GlassSurfaceContainerHighest,
    surfaceBright = GlassSurfaceBright,
    outline = GlassOutline,
    outlineVariant = GlassOutlineVariant,
    inverseSurface = GlassInverseSurface,
    inverseOnSurface = GlassInverseOnSurface,
    error = GlassError,
    onError = GlassOnError,
    errorContainer = GlassErrorContainer,
    onErrorContainer = GlassOnErrorContainer
)

// Clean Light Theme (for Light Mode toggle in Settings)
private val QuadCallLightScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF)
)

private val DarkExtraColors = QuadCallExtraColors(
    outgoingBubble = GlassPrimaryContainer,
    incomingBubble = GlassSurfaceContainerHigh,
    cardBorder = GlassSecondary.copy(alpha = 0.45f),
    answerGreen = CallAnswerGreen,
    endCallRed = CallDeclineRed,
    mutedText = GlassOnSurfaceVariant,
    glassSurface = GlassSurfaceContainer.copy(alpha = 0.72f),
    cyanGlow = GlassSecondary,
    homeBgTop = HomeBgTop,
    homeBgMid = HomeBgMid,
    homeBgBottom = HomeBgBottom,
    homeCard = HomeCardSurface,
    homeCardBorder = HomeCardBorder,
    homeActionGradTop = HomeActionGradTop,
    homeActionGradBottom = HomeActionGradBottom,
    homeActionBorder = HomeActionBorder,
    homeChatGradStart = HomeChatGradStart,
    homeChatGradEnd = HomeChatGradEnd,
    homeChatBorder = HomeChatBorder,
    homeAvatarGradStart = HomeAvatarGradStart,
    homeAvatarGradEnd = HomeAvatarGradEnd,
    homeAvatarBorder = HomeAvatarBorder,
    homeSilver = HomeSilver,
    homeCyan = HomeCyan,
    homeNavBg = HomeNavBg,
    homeNavSelectedPill = HomeNavSelectedPill
)

private val LightExtraColors = QuadCallExtraColors(
    outgoingBubble = LightPrimary,
    incomingBubble = Color(0xFFFFFFFF),
    cardBorder = LightOutline,
    answerGreen = CallAnswerGreen,
    endCallRed = Color(0xFFDC2626),
    mutedText = LightOnSurfaceVariant,
    glassSurface = Color(0xFFFFFFFF).copy(alpha = 0.92f),
    cyanGlow = LightSecondary,
    homeBgTop = LightBackground,
    homeBgMid = LightSurfaceVariant,
    homeBgBottom = LightOutline,
    homeCard = LightSurface,
    homeCardBorder = LightOutline,
    homeActionGradTop = LightSurface,
    homeActionGradBottom = LightSurfaceVariant,
    homeActionBorder = LightOutline,
    homeChatGradStart = LightSurface,
    homeChatGradEnd = LightSurfaceVariant,
    homeChatBorder = LightOutline,
    homeAvatarGradStart = LightPrimary,
    homeAvatarGradEnd = Color(0xFF1E40AF),
    homeAvatarBorder = Color(0xFF93C5FD),
    homeSilver = LightOnSurfaceVariant,
    homeCyan = LightSecondary,
    homeNavBg = LightSurface,
    homeNavSelectedPill = LightSecondaryContainer
)

val QuadCallShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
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

    val colorScheme = if (useDarkTheme) GlassmorphismDarkScheme else QuadCallLightScheme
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

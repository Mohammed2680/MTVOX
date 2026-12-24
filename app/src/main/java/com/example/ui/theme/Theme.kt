package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import com.example.domain.model.ThemeMode

@Immutable
data class MtvoxExtendedColors(
    val isDark: Boolean,
    val wifi: Color,
    val mobile: Color,
    val upload: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningBorder: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val heroGradient: List<Color>,
    val heroBorder: Color,
    val chartGrid: Color,
    val chartTrack: Color,
    val gaugeStart: Color,
    val firewallActiveBg: Color,
    val firewallActiveOnBg: Color,
    val firewallActiveAccent: Color,
    val cardBorder: Color
)

private val LightExtendedColors = MtvoxExtendedColors(
    isDark = false,
    wifi = WifiBlue,
    mobile = MobileEmerald,
    upload = UploadAmber,
    warning = WarningAmber,
    warningContainer = WarningContainerLight,
    onWarningContainer = OnWarningContainerLight,
    warningBorder = Color(0xFFF5C97B),
    danger = DangerRed,
    dangerContainer = DangerContainerLight,
    onDangerContainer = OnDangerContainerLight,
    success = MintDeep,
    successContainer = MintContainer,
    onSuccessContainer = NavyDeep,
    heroGradient = listOf(NavyDeep, NavyPrimary, Color(0xFF163D80)),
    heroBorder = Color(0xFF234D96),
    chartGrid = Color(0x2852627C),
    chartTrack = Color(0x1652627C),
    gaugeStart = NavyPrimary,
    firewallActiveBg = NavyPrimary,
    firewallActiveOnBg = Color.White,
    firewallActiveAccent = MintAccent,
    cardBorder = OutlineVariantLight
)

private val DarkExtendedColors = MtvoxExtendedColors(
    isDark = true,
    wifi = WifiBlueDark,
    mobile = MobileEmeraldDark,
    upload = UploadAmberDark,
    warning = WarningAmberDark,
    warningContainer = WarningContainerDark,
    onWarningContainer = OnWarningContainerDark,
    warningBorder = Color(0xFF6B4C14),
    danger = DangerRedDark,
    dangerContainer = DangerContainerDark,
    onDangerContainer = OnDangerContainerDark,
    success = MobileEmeraldDark,
    successContainer = SuccessContainerDark,
    onSuccessContainer = OnSuccessContainerDark,
    heroGradient = listOf(Color(0xFF0A1B3B), Color(0xFF0F2957), Color(0xFF123659)),
    heroBorder = MintAccent.copy(alpha = 0.24f),
    chartGrid = Color(0x269FB2CE),
    chartTrack = Color(0x169FB2CE),
    gaugeStart = WifiBlueDark,
    firewallActiveBg = Color(0xFF102A52),
    firewallActiveOnBg = TextPrimaryDark,
    firewallActiveAccent = MintAccent,
    cardBorder = OutlineVariantDark
)

val LocalMtvoxColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColors = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = Color.White,
    primaryContainer = NavySoft,
    onPrimaryContainer = NavyPrimary,
    secondary = MintDeep,
    onSecondary = Color.White,
    secondaryContainer = MintContainer,
    onSecondaryContainer = NavyDeep,
    tertiary = WifiBlue,
    onTertiary = Color.White,
    background = PearlBackground,
    onBackground = TextPrimaryLight,
    surface = PearlSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = PearlSurfaceContainer,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = PearlSurfaceLowest,
    surfaceContainerLow = PearlSurfaceLow,
    surfaceContainer = PearlSurfaceContainer,
    surfaceContainerHigh = PearlSurfaceHigh,
    surfaceContainerHighest = PearlSurfaceHighest,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = DangerRed,
    onError = Color.White,
    errorContainer = DangerContainerLight,
    onErrorContainer = OnDangerContainerLight
)

private val DarkColors = darkColorScheme(
    primary = MintAccent,
    onPrimary = NavyDeep,
    primaryContainer = NavyContainer,
    onPrimaryContainer = Color.White,
    secondary = MintVibrant,
    onSecondary = NavyDeep,
    secondaryContainer = SuccessContainerDark,
    onSecondaryContainer = OnSuccessContainerDark,
    tertiary = WifiBlueDark,
    onTertiary = NavyDeep,
    background = DarkBackground,
    onBackground = TextPrimaryDark,
    surface = DarkSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = DarkSurfaceLowest,
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkSurfaceHighest,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = DangerRedDark,
    onError = Color(0xFF3F0C0C),
    errorContainer = DangerContainerDark,
    onErrorContainer = OnDangerContainerDark
)

val MtvoxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object MtvoxThemeTokens {
    val colors: MtvoxExtendedColors
        @Composable get() = LocalMtvoxColors.current
}

@Composable
fun MtvoxTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    isArabic: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val extended = if (darkTheme) DarkExtendedColors else LightExtendedColors
    CompositionLocalProvider(LocalMtvoxColors provides extended) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = buildMtvoxTypography(isArabic),
            shapes = MtvoxShapes,
            content = content
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

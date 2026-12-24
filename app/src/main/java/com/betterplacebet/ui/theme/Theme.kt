package com.betterplacebet.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object TerminalColors {
    val Bg = Color(0xFF070B10)
    val Surface = Color(0xFF0F1622)
    val SurfaceElevated = Color(0xFF151F2E)
    val SurfaceHighlight = Color(0xFF1C2A3E)
    val Border = Color(0xFF223044)
    val Divider = Color(0xFF192434)

    val TextPrimary = Color(0xFFEDF2F8)
    val TextSecondary = Color(0xFF8C9CB2)
    val TextMuted = Color(0xFF5A6B82)

    val EvGreen = Color(0xFF00E676)
    val EvGreenBg = Color(0x2000E676)
    val MarginalAmber = Color(0xFFFFB300)
    val MarginalAmberBg = Color(0x22FFB300)
    val NegRed = Color(0xFFFF5252)
    val NegRedBg = Color(0x20FF5252)

    val SharpCyan = Color(0xFF38BDF8)
    val SharpCyanBg = Color(0x2038BDF8)
    val SteamPurple = Color(0xFFC084FC)
    val SteamPurpleBg = Color(0x24C084FC)
    val PolyBlue = Color(0xFF60A5FA)
    val PolyBlueBg = Color(0x2060A5FA)
}

private val TerminalDarkColorScheme = darkColorScheme(
    primary = TerminalColors.EvGreen,
    onPrimary = Color(0xFF042212),
    primaryContainer = Color(0xFF0D3A24),
    onPrimaryContainer = TerminalColors.EvGreen,
    secondary = TerminalColors.SharpCyan,
    onSecondary = Color(0xFF042030),
    secondaryContainer = Color(0xFF0E2F44),
    onSecondaryContainer = TerminalColors.SharpCyan,
    tertiary = TerminalColors.SteamPurple,
    onTertiary = Color(0xFF250938),
    background = TerminalColors.Bg,
    onBackground = TerminalColors.TextPrimary,
    surface = TerminalColors.Surface,
    onSurface = TerminalColors.TextPrimary,
    surfaceVariant = TerminalColors.SurfaceElevated,
    onSurfaceVariant = TerminalColors.TextSecondary,
    outline = TerminalColors.Border,
    outlineVariant = TerminalColors.Divider,
    error = TerminalColors.NegRed,
    onError = Color(0xFF2D0505)
)

val TabularMonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum",
    fontWeight = FontWeight.SemiBold,
    color = TerminalColors.TextPrimary
)

private val TerminalTypography = Typography(
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        letterSpacing = (-0.2).sp,
        color = TerminalColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        color = TerminalColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = 0.2.sp,
        color = TerminalColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = TerminalColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = TerminalColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.4.sp,
        color = TerminalColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 0.4.sp,
        color = TerminalColors.TextSecondary
    )
)

@Composable
fun BetterPlaceBetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TerminalDarkColorScheme,
        typography = TerminalTypography,
        content = content
    )
}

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

/**
 * Obsidian Terminal v3.1 — Institutional Signal-Only Color System.
 * 90% calm monochromatic obsidian/slate surfaces; color reserved strictly for trading signals:
 * - Emerald (#10B981): +EV, Profit, +CLV, Primary Execution CTA
 * - Ice Cyan (#38BDF8): Sharp/Fair Reference Odds & Active Navigation
 * - Coral Red (#F43F5E): LIVE Pulse, -EV Warning, Tilt Guard
 * - Muted Amber (#F59E0B) / Violet (#A855F7): HR Tax Drag / Steam Movement
 */
object TerminalColors {
    val Bg = Color(0xFF070A0F)
    val Surface = Color(0xFF0E141E)
    val SurfaceElevated = Color(0xFF131B29)
    val SurfaceHighlight = Color(0xFF1A2538)
    val HeroGlowTop = Color(0xFF0D241E)
    val HeroGlowCyan = Color(0xFF0C1E2E)
    val Border = Color(0xFF1D283A)
    val BorderSubtle = Color(0xFF162030)
    val Divider = Color(0xFF172131)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF8395AD)
    val TextMuted = Color(0xFF54647B)

    val EvGreen = Color(0xFF10B981)
    val EvGreenBright = Color(0xFF22C55E)
    val EvGreenBg = Color(0x1C10B981)
    val MarginalAmber = Color(0xFFF59E0B)
    val MarginalAmberBg = Color(0x1CF59E0B)
    val NegRed = Color(0xFFF43F5E)
    val NegRedBg = Color(0x1CF43F5E)

    val SharpCyan = Color(0xFF38BDF8)
    val SharpCyanBg = Color(0x1A38BDF8)
    val SteamPurple = Color(0xFFA855F7)
    val SteamPurpleBg = Color(0x1FA855F7)
    val PolyBlue = Color(0xFF60A5FA)
    val PolyBlueBg = Color(0x1C60A5FA)
}

private val TerminalDarkColorScheme = darkColorScheme(
    primary = TerminalColors.EvGreen,
    onPrimary = Color(0xFF021A11),
    primaryContainer = Color(0xFF0B2E22),
    onPrimaryContainer = TerminalColors.EvGreenBright,
    secondary = TerminalColors.SharpCyan,
    onSecondary = Color(0xFF041C2B),
    secondaryContainer = Color(0xFF0D273A),
    onSecondaryContainer = TerminalColors.SharpCyan,
    tertiary = TerminalColors.SteamPurple,
    onTertiary = Color(0xFF210933),
    background = TerminalColors.Bg,
    onBackground = TerminalColors.TextPrimary,
    surface = TerminalColors.Surface,
    onSurface = TerminalColors.TextPrimary,
    surfaceVariant = TerminalColors.SurfaceElevated,
    onSurfaceVariant = TerminalColors.TextSecondary,
    outline = TerminalColors.Border,
    outlineVariant = TerminalColors.Divider,
    error = TerminalColors.NegRed,
    onError = Color(0xFF2B050C)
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
        letterSpacing = (-0.3).sp,
        color = TerminalColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        letterSpacing = (-0.1).sp,
        color = TerminalColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = 0.1.sp,
        color = TerminalColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = TerminalColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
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
        letterSpacing = 0.5.sp,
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

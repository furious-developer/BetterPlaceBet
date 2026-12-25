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
 * Carbon & Champagne Emerald v4.1 — Luxury Minimalist Private-Bank Aesthetic.
 * 92% neutral carbon charcoal surfaces + crisp white & warm silver typography.
 * Color is strictly intentional:
 * - Emerald (#16C784): Genuine +EV, Profit, +CLV, Primary Execution CTA
 * - Champagne Gold (#D4AF6A): Luxury signature accents, active states, ARB & Hero sheen
 * - Muted Coral (#E5484D): LIVE pulse, Loss, Tilt Guard
 */
object TerminalColors {
    val Bg = Color(0xFF09090B)
    val Surface = Color(0xFF121216)
    val SurfaceElevated = Color(0xFF1A1A20)
    val SurfaceHighlight = Color(0xFF24242C)
    val SegmentedTrack = Color(0xFF0E0E12)
    val DockSurface = Color(0xFF16161C)

    val HeroGlowTop = Color(0xFF141D19) // Subtle deep emerald-carbon sheen
    val HeroGlowCyan = Color(0xFF1B1812) // Subtle warm champagne-carbon sheen
    val HeroGlowGold = Color(0xFF1D1A12)

    val Border = Color(0xFF23232A)
    val BorderSubtle = Color(0xFF1B1B22)
    val Divider = Color(0xFF1C1C23)

    val TextPrimary = Color(0xFFFAFAFA)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF676773)

    val ChampagneGold = Color(0xFFD4AF6A)
    val ChampagneGoldBg = Color(0x1CD4AF6A)
    val Platinum = Color(0xFFD4D4D8)

    val EvGreen = Color(0xFF16C784)
    val EvGreenBright = Color(0xFF22D394)
    val EvGreenBg = Color(0x1A16C784)

    val MarginalAmber = Color(0xFFE0A458)
    val MarginalAmberBg = Color(0x1CE0A458)

    val NegRed = Color(0xFFE5484D)
    val NegRedBg = Color(0x1AE5484D)

    // Mapped cleanly to Champagne Gold so all existing components stay cohesive without neon cyan clash
    val SharpCyan = Color(0xFFD4AF6A)
    val SharpCyanBg = Color(0x1CD4AF6A)

    val SteamPurple = Color(0xFFB084F5)
    val SteamPurpleBg = Color(0x1CB084F5)

    val PolyBlue = Color(0xFF7C9CE5)
    val PolyBlueBg = Color(0x1C7C9CE5)
}

private val TerminalDarkColorScheme = darkColorScheme(
    primary = TerminalColors.EvGreen,
    onPrimary = Color(0xFF03170F),
    primaryContainer = Color(0xFF102A20),
    onPrimaryContainer = TerminalColors.EvGreenBright,
    secondary = TerminalColors.ChampagneGold,
    onSecondary = Color(0xFF1E1708),
    secondaryContainer = Color(0xFF241E12),
    onSecondaryContainer = TerminalColors.ChampagneGold,
    tertiary = TerminalColors.SteamPurple,
    onTertiary = Color(0xFF1A0E2E),
    background = TerminalColors.Bg,
    onBackground = TerminalColors.TextPrimary,
    surface = TerminalColors.Surface,
    onSurface = TerminalColors.TextPrimary,
    surfaceVariant = TerminalColors.SurfaceElevated,
    onSurfaceVariant = TerminalColors.TextSecondary,
    outline = TerminalColors.Border,
    outlineVariant = TerminalColors.Divider,
    error = TerminalColors.NegRed,
    onError = Color(0xFF26080A)
)

val TabularMonoStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontFeatureSettings = "tnum",
    fontWeight = FontWeight.SemiBold,
    color = TerminalColors.TextPrimary
)

private val TerminalTypography = Typography(
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.5).sp,
        color = TerminalColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = (-0.2).sp,
        color = TerminalColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        letterSpacing = (-0.1).sp,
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
        letterSpacing = 0.3.sp,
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

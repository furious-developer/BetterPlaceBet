package com.betterplacebet.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.QuotaStatus
import com.betterplacebet.ui.theme.TabularMonoStyle
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

@Composable
fun TerminalCard(
    modifier: Modifier = Modifier,
    borderColor: Color = TerminalColors.BorderSubtle,
    containerColor: Color = TerminalColors.Surface,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(0.65.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

/**
 * Luxury metal/carbon hero card (Revolut Ultra / Private Bank style).
 */
@Composable
fun HeroTerminalCard(
    modifier: Modifier = Modifier,
    glowColor: Color = TerminalColors.HeroGlowGold,
    borderColor: Color = TerminalColors.ChampagneGold.copy(alpha = 0.25f),
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(glowColor, TerminalColors.Surface, TerminalColors.Surface)
                )
            )
            .border(0.75.dp, borderColor, RoundedCornerShape(22.dp))
            .padding(18.dp)
    ) {
        Column(content = content)
    }
}

/**
 * Smooth pulsing skeleton placeholder shown while refreshing matches or live feeds.
 */
@Composable
fun SkeletonMatchCard(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha = transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "shimmerAlpha"
    ).value

    TerminalCard(modifier = modifier, borderColor = TerminalColors.BorderSubtle) {
        Box(
            Modifier
                .fillMaxWidth(0.45f)
                .height(10.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(TerminalColors.SurfaceHighlight.copy(alpha = alpha))
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth(0.78f)
                .height(16.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(TerminalColors.SurfaceHighlight.copy(alpha = alpha))
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TerminalColors.SurfaceElevated.copy(alpha = alpha))
                )
            }
        }
    }
}

@Composable
fun TabularText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = TerminalColors.TextPrimary,
    fontSize: TextUnit = 13.sp,
    fontWeight: FontWeight = FontWeight.SemiBold
) {
    Text(
        text = text,
        modifier = modifier,
        style = TabularMonoStyle.copy(
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun TerminalBadge(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .border(0.6.dp, textColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = TabularMonoStyle.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = textColor
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EvPercentBadge(evPercent: Double, modifier: Modifier = Modifier) {
    val (color, bg) = when {
        evPercent >= 1.5 -> TerminalColors.EvGreen to TerminalColors.EvGreenBg
        evPercent >= -0.5 -> TerminalColors.MarginalAmber to TerminalColors.MarginalAmberBg
        else -> TerminalColors.NegRed to TerminalColors.NegRedBg
    }
    val sign = if (evPercent >= 0) "+" else ""
    TerminalBadge(
        text = "${sign}${String.format(Locale.US, "%.2f", evPercent)}% EV",
        textColor = color,
        backgroundColor = bg,
        modifier = modifier
    )
}

@Composable
fun ClvPercentBadge(clvPercent: Double, modifier: Modifier = Modifier) {
    val (color, bg) = when {
        clvPercent >= 0.5 -> TerminalColors.EvGreen to TerminalColors.EvGreenBg
        clvPercent >= -0.5 -> TerminalColors.MarginalAmber to TerminalColors.MarginalAmberBg
        else -> TerminalColors.NegRed to TerminalColors.NegRedBg
    }
    val sign = if (clvPercent >= 0) "+" else ""
    TerminalBadge(
        text = "CLV ${sign}${String.format(Locale.US, "%.2f", clvPercent)}%",
        textColor = color,
        backgroundColor = bg,
        modifier = modifier
    )
}

@Composable
fun LineMovementBadge(
    bookmaker: String,
    previousOdds: Double,
    currentOdds: Double,
    isSteam: Boolean,
    modifier: Modifier = Modifier
) {
    val dropping = currentOdds < previousOdds
    val arrow = if (dropping) "↓" else "↑"
    val (color, bg) = when {
        isSteam -> TerminalColors.SteamPurple to TerminalColors.SteamPurpleBg
        dropping -> TerminalColors.EvGreen to TerminalColors.EvGreenBg
        else -> TerminalColors.MarginalAmber to TerminalColors.MarginalAmberBg
    }
    val label = buildString {
        if (isSteam) append("STEAM · ")
        append("$bookmaker ${formatOdds(previousOdds)}→${formatOdds(currentOdds)} $arrow")
    }
    TerminalBadge(text = label, textColor = color, backgroundColor = bg, modifier = modifier)
}

@Composable
fun QuotaPill(quota: QuotaStatus, modifier: Modifier = Modifier) {
    val rem = quota.remaining
    val (color, bg) = when {
        rem == null -> TerminalColors.TextSecondary to TerminalColors.SurfaceElevated
        rem > 100 -> TerminalColors.SharpCyan to TerminalColors.SharpCyanBg
        rem > 30 -> TerminalColors.MarginalAmber to TerminalColors.MarginalAmberBg
        else -> TerminalColors.NegRed to TerminalColors.NegRedBg
    }
    val label = if (rem != null) "API $rem/${quota.monthlyLimit}" else "API --/${quota.monthlyLimit}"
    TerminalBadge(text = label, textColor = color, backgroundColor = bg, modifier = modifier)
}

@Composable
fun VenueChip(
    venue: BookmakerVenue,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val border = if (selected) TerminalColors.EvGreen else TerminalColors.Border
    val bg = if (selected) TerminalColors.EvGreenBg else TerminalColors.SurfaceElevated
    val fg = if (selected) TerminalColors.EvGreen else TerminalColors.TextSecondary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = venue.displayName,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1
            )
            if (venue.isCroatianDomestic) {
                Spacer(Modifier.width(4.dp))
                Text("HR", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TerminalColors.MarginalAmber)
            }
        }
    }
}

@Composable
fun TerminalBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color = if (isError) TerminalColors.NegRed else TerminalColors.EvGreen
    val bg = if (isError) TerminalColors.NegRedBg else TerminalColors.EvGreenBg
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            color = TerminalColors.TextPrimary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = color, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(Locale.US),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = TerminalColors.SharpCyan
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = TerminalColors.TextSecondary
            )
        }
    }
}

/**
 * Segmented Exposure Gauge showing Open Exposure relative to Total Bankroll and Portfolio Cap.
 */
@Composable
fun ExposureSegmentedBar(
    openExposureEur: Double,
    totalBankrollEur: Double,
    maxPortfolioExposurePercent: Double,
    modifier: Modifier = Modifier
) {
    val safeBankroll = totalBankrollEur.coerceAtLeast(1.0)
    val openPct = ((openExposureEur / safeBankroll) * 100.0).coerceIn(0.0, 100.0)
    val capPct = maxPortfolioExposurePercent.coerceIn(1.0, 100.0)
    val barColor = when {
        openPct >= capPct -> TerminalColors.NegRed
        openPct >= capPct * 0.7 -> TerminalColors.MarginalAmber
        else -> TerminalColors.EvGreen
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
        ) {
            // Background track
            drawRect(color = TerminalColors.Bg)
            // Portfolio Cap safe-zone shading
            val capX = (size.width * (capPct / 100.0).toFloat()).coerceIn(0f, size.width)
            drawRect(
                color = TerminalColors.SurfaceHighlight,
                topLeft = Offset.Zero,
                size = androidx.compose.ui.geometry.Size(capX, size.height)
            )
            // Active Open Exposure fill
            val openW = (size.width * (openPct / 100.0).toFloat()).coerceIn(0f, size.width)
            drawRect(
                color = barColor,
                topLeft = Offset.Zero,
                size = androidx.compose.ui.geometry.Size(openW, size.height)
            )
            // Cap marker line
            drawLine(
                color = TerminalColors.SharpCyan,
                start = Offset(capX, 0f),
                end = Offset(capX, size.height),
                strokeWidth = 3f
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "Otvoreno ${String.format(Locale.US, "%.1f", openPct)}%",
                fontSize = 10.sp,
                color = barColor,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Limit portfelja ${String.format(Locale.US, "%.0f", capPct)}%",
                fontSize = 10.sp,
                color = TerminalColors.SharpCyan
            )
        }
    }
}

/**
 * Standardizirana gornja traka za sve tabove — Pro Obsidian Terminal.
 */
@Composable
fun TerminalTopBar(
    title: String,
    subtitle: String? = null,
    titleColor: Color = TerminalColors.TextPrimary,
    leadingBadge: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth().background(TerminalColors.Bg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            fontSize = 11.sp,
                            color = TerminalColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                leadingBadge?.invoke()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = actions
            )
        }
    }
}

/**
 * Čisti tamni segmentirani prebacivač (Carbon & Champagne).
 */
@Composable
fun SegmentedPillBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = TerminalColors.TextPrimary
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TerminalColors.Surface)
            .border(0.6.dp, TerminalColors.BorderSubtle, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) TerminalColors.SurfaceHighlight else Color.Transparent)
                    .clickable { onSelect(idx) }
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) accentColor else TerminalColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Elegantna donja traka za aktivni Azuro listić — vidljiva samo kad je dodan ≥1 par.
 */
@Composable
fun AzuroFloatingDock(
    legCount: Int,
    combinedOdds: Double,
    onOpenSlip: () -> Unit,
    onClearSlip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(TerminalColors.DockSurface)
            .border(0.8.dp, TerminalColors.EvGreen.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenSlip)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(TerminalColors.EvGreen)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "$legCount",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF03170F)
                )
            }
            Column {
                Text(
                    text = "Azuro listić · 0% poreza",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TerminalColors.TextPrimary
                )
                TabularText(
                    text = "Ukupni tečaj ${formatOdds(combinedOdds)}",
                    fontSize = 12.sp,
                    color = TerminalColors.EvGreenBright
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Otvori",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = TerminalColors.ChampagneGold
            )
            IconButton(onClick = onClearSlip, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Isprazni listić", tint = TerminalColors.TextMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * Pure Compose Canvas dual-line chart displaying Cumulative Realized P/L (€)
 * and Cumulative Expected CLV Value (€) across chronologically ordered bets.
 */
@Composable
fun EquityAndClvChart(
    bets: List<BetRecord>,
    modifier: Modifier = Modifier
) {
    val chronological = bets.sortedBy { it.createdAtMs }
    val plPoints = mutableListOf(0.0)
    val clvPoints = mutableListOf(0.0)
    var runningPl = 0.0
    var runningClvEv = 0.0

    chronological.forEach { bet ->
        if (bet.status == BetStatus.WON || bet.status == BetStatus.LOST) {
            runningPl += bet.realizedProfitEur
        }
        val edgePct = bet.clvPercent ?: bet.evPercentAtPlacement ?: 0.0
        runningClvEv += bet.stakeEur * (edgePct / 100.0)
        plPoints.add(runningPl)
        clvPoints.add(runningClvEv)
    }

    val allValues = plPoints + clvPoints
    val minVal = (allValues.minOrNull() ?: 0.0).coerceAtMost(-5.0)
    val maxVal = (allValues.maxOrNull() ?: 0.0).coerceAtLeast(5.0)
    val range = (maxVal - minVal).coerceAtLeast(1.0)
    val plLineColor = if (runningPl >= 0.0) TerminalColors.EvGreen else TerminalColors.NegRed

    Column(modifier = modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("KRIVULJA PROFITA vs. OČEKIVANI CLV", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("● Ostvareni P/L", fontSize = 10.sp, color = plLineColor, fontWeight = FontWeight.SemiBold)
                Text("┄ Očekivani CLV", fontSize = 10.sp, color = TerminalColors.SharpCyan, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(TerminalColors.Bg)
                .border(0.6.dp, TerminalColors.Divider, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            if (chronological.isEmpty()) {
                Text(
                    text = "Spremi i zaključi oklade za prikaz krivulje profita i CLV-a",
                    fontSize = 11.sp,
                    color = TerminalColors.TextMuted,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    fun yFor(v: Double): Float = h - (((v - minVal) / range).toFloat() * h)

                    // Zero baseline
                    val zeroY = yFor(0.0)
                    drawLine(
                        color = TerminalColors.Border,
                        start = Offset(0f, zeroY),
                        end = Offset(w, zeroY),
                        strokeWidth = 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )

                    val stepX = if (plPoints.size > 1) w / (plPoints.size - 1).toFloat() else w

                    // Realized P/L path + subtle gradient fill
                    val plPath = Path()
                    val fillPath = Path()
                    plPoints.forEachIndexed { i, v ->
                        val x = i * stepX
                        val y = yFor(v)
                        if (i == 0) {
                            plPath.moveTo(x, y)
                            fillPath.moveTo(x, zeroY)
                            fillPath.lineTo(x, y)
                        } else {
                            plPath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo((plPoints.size - 1) * stepX, zeroY)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(plLineColor.copy(alpha = 0.25f), Color.Transparent)
                        )
                    )
                    drawPath(
                        path = plPath,
                        color = plLineColor,
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                    )

                    // Expected CLV path (dashed cyan)
                    val clvPath = Path()
                    clvPoints.forEachIndexed { i, v ->
                        val x = i * stepX
                        val y = yFor(v)
                        if (i == 0) clvPath.moveTo(x, y) else clvPath.lineTo(x, y)
                    }
                    drawPath(
                        path = clvPath,
                        color = TerminalColors.SharpCyan,
                        style = Stroke(
                            width = 2.5f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                        )
                    )
                }
            }
        }
    }
}

fun formatEur(value: Double): String = "€${String.format(Locale.US, "%.2f", value)}"
fun formatSignedEur(value: Double): String {
    val sign = if (value >= 0) "+" else "-"
    return "${sign}€${String.format(Locale.US, "%.2f", kotlin.math.abs(value))}"
}
fun formatOdds(value: Double): String = String.format(Locale.US, "%.2f", value)
fun formatOdds3(value: Double): String = String.format(Locale.US, "%.3f", value)

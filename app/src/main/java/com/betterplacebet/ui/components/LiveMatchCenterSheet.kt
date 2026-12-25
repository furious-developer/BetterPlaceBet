package com.betterplacebet.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.math.LiveInPlayModelEngine
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.LiveTapePoint
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.ui.theme.TerminalColors
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveMatchCenterSheet(
    card: MatchOddsCard,
    liveInfo: LiveMatchInfo?,
    tapePoints: List<LiveTapePoint>,
    isLoading: Boolean,
    onRefreshLive: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var replayIndex by remember(tapePoints.size) { mutableIntStateOf((tapePoints.size - 1).coerceAtLeast(0)) }
    val liveProjection = remember(card, liveInfo) { LiveInPlayModelEngine.project(card, liveInfo) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = TerminalColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Header
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("LIVE MATCH CENTAR", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.SharpCyan)
                        if (liveInfo?.isLive == true) {
                            TerminalBadge("● UŽIVO ${liveInfo.statusClock}", TerminalColors.NegRed, TerminalColors.NegRedBg)
                        } else if (liveInfo != null) {
                            TerminalBadge(liveInfo.statusClock, TerminalColors.TextSecondary, TerminalColors.SurfaceElevated)
                        }
                    }
                    Text("${card.leagueName} · Besplatni ESPN Live podaci (0 API kvote)", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                }
                IconButton(onClick = onRefreshLive, enabled = !isLoading) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TerminalColors.EvGreen)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Live", tint = TerminalColors.EvGreen)
                    }
                }
            }

            // Scoreboard Card
            TerminalCard(
                containerColor = TerminalColors.SurfaceElevated,
                borderColor = if (liveInfo?.isLive == true) TerminalColors.NegRed.copy(alpha = 0.6f) else TerminalColors.Border
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = card.homeTeam,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Start
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 10.dp)) {
                        TabularText(
                            text = if (liveInfo != null) "${liveInfo.homeScore}  -  ${liveInfo.awayScore}" else "vs",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (liveInfo?.isLive == true) TerminalColors.EvGreen else TerminalColors.TextPrimary
                        )
                        Text(
                            text = liveInfo?.statusClock ?: "Pre-Match / No Live Feed Yet",
                            fontSize = 10.sp,
                            color = TerminalColors.TextSecondary
                        )
                    }
                    Text(
                        text = card.awayTeam,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.End
                    )
                }
            }

            // Phase 2: Live In-Play Probability & Momentum Model (0 API Calls!)
            liveProjection?.let { proj ->
                TerminalCard(
                    containerColor = TerminalColors.SurfaceElevated,
                    borderColor = TerminalColors.SharpCyan.copy(alpha = 0.55f)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("LIVE IN-PLAY FAIR MODEL (0 API)", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.SharpCyan)
                        TerminalBadge(proj.elapsedLabel, TerminalColors.EvGreenBright, TerminalColors.EvGreenBg)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LiveFairProbTile(
                            label = card.homeTeam.take(11),
                            probPct = proj.homeWinProb * 100.0,
                            fairOdds = proj.homeFairOdds,
                            accent = TerminalColors.EvGreenBright,
                            modifier = Modifier.weight(1f)
                        )
                        if (proj.drawProb != null && proj.drawFairOdds != null) {
                            LiveFairProbTile(
                                label = "Draw (X)",
                                probPct = proj.drawProb * 100.0,
                                fairOdds = proj.drawFairOdds,
                                accent = TerminalColors.MarginalAmber,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        LiveFairProbTile(
                            label = card.awayTeam.take(11),
                            probPct = proj.awayWinProb * 100.0,
                            fairOdds = proj.awayFairOdds,
                            accent = TerminalColors.SharpCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (proj.overNext05FairOdds != null && proj.overNext15FairOdds != null) {
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "Sljedeći gol (Ov +0.5): Fair ${formatOdds(proj.overNext05FairOdds)}",
                                fontSize = 11.sp,
                                color = TerminalColors.TextSecondary
                            )
                            Text(
                                "Ov +1.5: Fair ${formatOdds(proj.overNext15FairOdds)}",
                                fontSize = 11.sp,
                                color = TerminalColors.TextSecondary
                            )
                        }
                    }
                    if (proj.momentumNoteHr.isNotBlank()) {
                        Spacer(Modifier.height(5.dp))
                        Text(proj.momentumNoteHr, fontSize = 11.sp, color = TerminalColors.TextSecondary)
                    }
                    proj.redCardNoteHr?.let { red ->
                        Spacer(Modifier.height(4.dp))
                        Text(red, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.NegRed)
                    }
                    proj.hedgeOrValueSignalHr?.let { sig ->
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(TerminalColors.EvGreenBg)
                                .border(0.75.dp, TerminalColors.EvGreen.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Text(sig, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreenBright)
                        }
                    }
                }
            }

            // 1-Tap Official Live Stream & Highlights Launcher (Split-Screen / PiP friendly)
            TerminalCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.PlayCircle, null, tint = TerminalColors.EvGreen, modifier = Modifier.size(16.dp))
                    Text("LIVE STREAM & VIDEO LAUNCHER (SPLIT-SCREEN / PiP)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Open official live TV or highlights in Samsung Pop-up / Split-Screen while keeping BetterPlaceBet open for live hedging.",
                    fontSize = 11.sp,
                    color = TerminalColors.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                val encodedQuery = remember(card.matchTitle) {
                    runCatching { URLEncoder.encode("${card.homeTeam} ${card.awayTeam} live highlights", "UTF-8") }
                        .getOrDefault("${card.homeTeam}+${card.awayTeam}")
                }
                val encodedMatch = remember(card.matchTitle) {
                    runCatching { URLEncoder.encode("${card.homeTeam} ${card.awayTeam}", "UTF-8") }
                        .getOrDefault(card.homeTeam)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StreamLaunchChip("SuperSport Live", TerminalColors.EvGreen) {
                        openExternalUrl(context, "https://www.supersport.hr/sport/uzivo")
                    }
                    StreamLaunchChip("Favbet Live", TerminalColors.SharpCyan) {
                        openExternalUrl(context, "https://www.favbet.hr/hr/live/")
                    }
                    StreamLaunchChip("YouTube Live", TerminalColors.NegRed) {
                        openExternalUrl(context, "https://www.youtube.com/results?search_query=$encodedQuery")
                    }
                    StreamLaunchChip("SofaScore", TerminalColors.PolyBlue) {
                        openExternalUrl(context, "https://www.sofascore.com/search?q=$encodedMatch")
                    }
                    StreamLaunchChip("Flashscore", TerminalColors.MarginalAmber) {
                        openExternalUrl(context, "https://www.flashscore.com/")
                    }
                }
            }

            // In-Play Odds Tape & Replay ("Snimka kretanja kvota i rezultata")
            TerminalCard(borderColor = TerminalColors.SteamPurple.copy(alpha = 0.5f)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader("LIVE ODDS TAPE & REPLAY", "${tapePoints.size} recorded snapshot(s) in Room DB")
                }
                Spacer(Modifier.height(8.dp))

                if (tapePoints.isEmpty()) {
                    Text(
                        "Tap Refresh during pre-match or live play to record sharp odds & score snapshots into your local Odds Tape for minute-by-minute replay.",
                        fontSize = 11.sp,
                        color = TerminalColors.TextSecondary
                    )
                } else {
                    val safeIdx = replayIndex.coerceIn(0, tapePoints.lastIndex)
                    val activePoint = tapePoints[safeIdx]
                    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

                    // Sharp Home & Away Odds Canvas Chart
                    OddsTapeCanvasChart(
                        points = tapePoints,
                        selectedIndex = safeIdx,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                    )

                    Spacer(Modifier.height(8.dp))

                    // Replay Readout for Selected Timestamp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(TerminalColors.SurfaceElevated)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "${timeFmt.format(Date(activePoint.timestampMs))} · ${activePoint.clockLabel} (${activePoint.homeScore}-${activePoint.awayScore})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TerminalColors.SteamPurple
                            )
                            if (activePoint.eventNote.isNotBlank()) {
                                Text(activePoint.eventNote, fontSize = 10.sp, color = TerminalColors.EvGreen)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            TabularText(
                                "1: ${formatOdds(activePoint.sharpOddsHome)}  2: ${formatOdds(activePoint.sharpOddsAway)}",
                                fontSize = 12.sp,
                                color = TerminalColors.SharpCyan
                            )
                            activePoint.polymarketHomePrice?.let { p ->
                                Text("Poly $${String.format(Locale.US, "%.2f", p)}", fontSize = 10.sp, color = TerminalColors.PolyBlue)
                            }
                        }
                    }

                    if (tapePoints.size > 1) {
                        Slider(
                            value = safeIdx.toFloat(),
                            onValueChange = { replayIndex = it.toInt().coerceIn(0, tapePoints.lastIndex) },
                            valueRange = 0f..tapePoints.lastIndex.toFloat(),
                            steps = (tapePoints.size - 2).coerceAtLeast(0),
                            colors = SliderDefaults.colors(
                                thumbColor = TerminalColors.SteamPurple,
                                activeTrackColor = TerminalColors.SteamPurple
                            )
                        )
                    }
                }
            }

            // Live Match Statistics (Possession, Shots, Corners, Cards)
            if (liveInfo != null && liveInfo.stats.isNotEmpty()) {
                TerminalCard {
                    SectionHeader("LIVE MATCH STATS", "${liveInfo.homeTeam} vs ${liveInfo.awayTeam}")
                    Spacer(Modifier.height(8.dp))
                    liveInfo.stats.forEachIndexed { idx, stat ->
                        if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 5.dp), color = TerminalColors.Divider)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            TabularText(stat.homeValue, fontSize = 12.sp, color = TerminalColors.EvGreen, modifier = Modifier.width(64.dp))
                            Text(stat.label, fontSize = 11.sp, color = TerminalColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                            TabularText(stat.awayValue, fontSize = 12.sp, color = TerminalColors.SharpCyan, modifier = Modifier.width(64.dp))
                        }
                    }
                }
            }

            // Key Events Timeline (Goals, Cards, Scoring Plays)
            if (liveInfo != null && liveInfo.timeline.isNotEmpty()) {
                TerminalCard {
                    SectionHeader("KEY EVENTS TIMELINE", "Goals, cards & decisive momentum plays")
                    Spacer(Modifier.height(8.dp))
                    liveInfo.timeline.take(15).forEach { ev ->
                        val badgeColor = when (ev.type) {
                            "GOAL", "SCORE" -> TerminalColors.EvGreen
                            "RED" -> TerminalColors.NegRed
                            "YELLOW" -> TerminalColors.MarginalAmber
                            else -> TerminalColors.SharpCyan
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TerminalBadge(ev.clock.ifBlank { "•" }, badgeColor, badgeColor.copy(alpha = 0.16f))
                            Column(Modifier.weight(1f)) {
                                Text(ev.detail, fontSize = 12.sp, color = TerminalColors.TextPrimary)
                                if (ev.team.isNotBlank()) {
                                    Text(ev.team, fontSize = 10.sp, color = TerminalColors.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveFairProbTile(
    label: String,
    probPct: Double,
    fairOdds: Double,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(TerminalColors.Bg)
            .border(0.75.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(9.dp))
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1)
        TabularText(formatOdds(fairOdds), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = accent)
        TabularText("${String.format(Locale.US, "%.0f", probPct)}%", fontSize = 10.sp, color = TerminalColors.TextMuted)
    }
}

@Composable
private fun StreamLaunchChip(label: String, color: Color, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(13.dp), tint = color)
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 11.sp, color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun OddsTapeCanvasChart(
    points: List<LiveTapePoint>,
    selectedIndex: Int,
    modifier: Modifier = Modifier
) {
    val homeOdds = points.map { it.sharpOddsHome }
    val awayOdds = points.map { it.sharpOddsAway }
    val all = homeOdds + awayOdds
    val minV = (all.minOrNull() ?: 1.0) * 0.95
    val maxV = (all.maxOrNull() ?: 3.0) * 1.05
    val range = (maxV - minV).coerceAtLeast(0.1)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(TerminalColors.Bg)
            .border(0.6.dp, TerminalColors.Divider, RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val stepX = if (points.size > 1) w / (points.size - 1).toFloat() else w
            fun yFor(v: Double): Float = h - (((v - minV) / range).toFloat() * h)

            val homePath = Path()
            val awayPath = Path()
            points.forEachIndexed { idx, pt ->
                val x = idx * stepX
                val yh = yFor(pt.sharpOddsHome)
                val ya = yFor(pt.sharpOddsAway)
                if (idx == 0) {
                    homePath.moveTo(x, yh)
                    awayPath.moveTo(x, ya)
                } else {
                    homePath.lineTo(x, yh)
                    awayPath.lineTo(x, ya)
                }
            }
            drawPath(homePath, TerminalColors.EvGreen, style = Stroke(3.2f, cap = StrokeCap.Round))
            drawPath(awayPath, TerminalColors.SharpCyan, style = Stroke(2.6f, cap = StrokeCap.Round))

            val selX = selectedIndex.coerceIn(0, points.lastIndex) * stepX
            drawLine(
                color = TerminalColors.SteamPurple,
                start = Offset(selX, 0f),
                end = Offset(selX, h),
                strokeWidth = 2.5f
            )
            drawCircle(
                color = TerminalColors.EvGreen,
                radius = 5.5f,
                center = Offset(selX, yFor(points[selectedIndex.coerceIn(0, points.lastIndex)].sharpOddsHome))
            )
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Toast.makeText(context, "Cannot open browser/app.", Toast.LENGTH_SHORT).show()
    }
}

package com.betterplacebet.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.math.AltLineDerivedOddsEngine
import com.betterplacebet.domain.math.CroatianTaxEngine
import com.betterplacebet.domain.math.LiveInPlayModelEngine
import com.betterplacebet.domain.math.PoissonDerivedOddsEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.ui.theme.TerminalColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Unified "Sve o utakmici" Detail Sheet — Carbon & Champagne Emerald.
 * Progressive disclosure: keeps match lists ultra-clean while giving 1-tap access to
 * all Markets & Bookmaker Matrix, Poisson / Alt-Line / Live Models, Live Stats, and AI Analysis.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchDetailSheet(
    card: MatchOddsCard,
    liveInfo: LiveMatchInfo?,
    previewVenue: BookmakerVenue,
    settings: AppSettings,
    initialTab: Int = 0, // 0 = Kvote, 1 = Modeli, 2 = Uživo, 3 = AI
    onTogglePin: () -> Unit,
    onSelectOutcome: (marketLabel: String, selection: String, fairOdds: Double, suggestedOdds: Double?, confidence: Double) -> Unit,
    onLoadProps: () -> Unit,
    onOpenFullLiveCenter: () -> Unit,
    onOpenAi: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember(card.eventId, initialTab) { mutableIntStateOf(initialTab) }
    val derivedFootball = remember(card) { PoissonDerivedOddsEngine.deriveForCard(card) }
    val derivedAlt = remember(card) { AltLineDerivedOddsEngine.deriveForCard(card) }
    val liveProj = remember(card, liveInfo) { LiveInPlayModelEngine.project(card, liveInfo) }
    val kickoffStr = remember(card.commenceTimeEpochMs) {
        SimpleDateFormat("dd.MM. · HH:mm", Locale.US).format(Date(card.commenceTimeEpochMs))
    }

    val applyMt = when (previewVenue) {
        BookmakerVenue.SUPERSPORT -> settings.superSportMtDefault
        BookmakerVenue.FAVBET -> settings.favbetMtDefault
        else -> false
    }
    val applyTax = when (previewVenue) {
        BookmakerVenue.SUPERSPORT -> settings.superSportTaxDefault
        BookmakerVenue.FAVBET -> settings.favbetTaxDefault
        else -> false
    }

    fun minRaw(fair: Double): Double = CroatianTaxEngine.findMinimumRawOddsForTargetNetOdds(
        targetNetEffectiveOdds = fair,
        referenceStakeEur = 100.0,
        venue = previewVenue,
        applyMt = applyMt,
        applyTax = applyTax
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = TerminalColors.Bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (liveInfo?.isLive == true) {
                            Text("● ${liveInfo.statusClock}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.NegRed)
                        } else {
                            Text(kickoffStr, fontSize = 11.sp, color = TerminalColors.TextMuted)
                        }
                        Text("·", color = TerminalColors.TextMuted)
                        Text(card.leagueName, fontSize = 11.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(card.matchTitle, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
                    if (liveInfo != null && (liveInfo.isLive || liveInfo.isFinished)) {
                        Spacer(Modifier.height(2.dp))
                        TabularText(
                            text = "Rezultat ${liveInfo.homeScore} : ${liveInfo.awayScore}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (liveInfo.isLive) TerminalColors.EvGreenBright else TerminalColors.TextSecondary
                        )
                    }
                }
                IconButton(onClick = onTogglePin) {
                    Icon(
                        imageVector = if (card.isPinned) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Prati",
                        tint = if (card.isPinned) TerminalColors.ChampagneGold else TerminalColors.TextMuted
                    )
                }
            }

            // 4 Clean Tabs inside Match Detail
            SegmentedPillBar(
                options = listOf("Kvote", "Modeli", "Uživo", "AI"),
                selectedIndex = selectedTab,
                accentColor = TerminalColors.ChampagneGold,
                onSelect = { selectedTab = it }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        // TAB 0: SVA TRŽIŠTA & MATRICA KLADIONICA
                        if (card.markets.isEmpty()) {
                            TerminalCard {
                                Text("Nema spremljenih kvota za ovaj meč.", fontSize = 13.sp, color = TerminalColors.TextSecondary)
                            }
                        } else {
                            card.markets.forEach { market ->
                                TerminalCard {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(market.marketLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.TextPrimary)
                                        Text(
                                            "${market.sharpSourcesLabel.ifBlank { card.sharpSourceName }} · ${(market.consensusConfidence * 100).toInt()}%",
                                            fontSize = 10.sp,
                                            color = TerminalColors.TextMuted
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        market.outcomes.take(3).forEach { out ->
                                            val bestQuote = listOfNotNull(out.azuroDecimalOdds, out.polymarketDecimalOdds).maxOrNull()
                                            val ev = bestQuote?.let { (out.fairProbability * it - 1.0) * 100.0 }
                                            val isEv = (ev ?: 0.0) >= 1.5
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (isEv) TerminalColors.EvGreenBg else TerminalColors.SurfaceElevated)
                                                    .border(
                                                        if (isEv) 0.9.dp else 0.5.dp,
                                                        if (isEv) TerminalColors.EvGreen.copy(alpha = 0.6f) else TerminalColors.BorderSubtle,
                                                        RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable {
                                                        onSelectOutcome(
                                                            market.marketLabel,
                                                            out.name,
                                                            out.fairDecimalOdds,
                                                            bestQuote ?: out.bestSoftOdds,
                                                            out.consensusConfidence
                                                        )
                                                    }
                                                    .padding(8.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(out.name, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Spacer(Modifier.height(2.dp))
                                                TabularText(
                                                    formatOdds(bestQuote ?: out.fairDecimalOdds),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isEv) TerminalColors.EvGreenBright else TerminalColors.TextPrimary
                                                )
                                                Text(
                                                    text = if (isEv && ev != null) "+${String.format(Locale.US, "%.1f", ev)}% EV" else "${previewVenue.shortCode} ≥ ${formatOdds(minRaw(out.fairDecimalOdds))}",
                                                    fontSize = 9.sp,
                                                    color = if (isEv) TerminalColors.EvGreenBright else TerminalColors.TextMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!card.isPropOrNiche) {
                            OutlinedButton(
                                onClick = onLoadProps,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Učitaj Player Props za ovu utakmicu (1 API req)", fontSize = 12.sp, color = TerminalColors.ChampagneGold)
                            }
                        }

                        // Multi-Book Matrix
                        if (card.bookmakerMatrix.isNotEmpty()) {
                            TerminalCard {
                                Text("USPOREDBA KLADIONICA", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.ChampagneGold)
                                Spacer(Modifier.height(8.dp))
                                card.bookmakerMatrix.take(8).forEachIndexed { idx, row ->
                                    if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 5.dp), color = TerminalColors.Divider)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = row.bookmakerName,
                                            fontSize = 12.sp,
                                            fontWeight = if (row.hasOutlier || row.isSharp) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (row.hasOutlier) TerminalColors.EvGreenBright else TerminalColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1.4f)
                                        )
                                        row.outcomeOdds.forEach { odd ->
                                            TabularText(
                                                text = if (odd > 1.0) formatOdds(odd) else "—",
                                                fontSize = 11.sp,
                                                color = TerminalColors.TextSecondary,
                                                modifier = Modifier.weight(0.65f)
                                            )
                                        }
                                        val sign = if (row.bestEvVsConsensusPercent >= 0) "+" else ""
                                        TabularText(
                                            text = "$sign${String.format(Locale.US, "%.1f", row.bestEvVsConsensusPercent)}%",
                                            fontSize = 11.sp,
                                            color = if (row.bestEvVsConsensusPercent >= 1.5) TerminalColors.EvGreenBright else TerminalColors.TextMuted,
                                            modifier = Modifier.weight(0.75f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // TAB 1: KVANTITATIVNI MODELI (Live In-Play + Poisson / Alt-Lines)
                        liveProj?.let { proj ->
                            TerminalCard(borderColor = TerminalColors.EvGreen.copy(alpha = 0.45f)) {
                                Text("LIVE IN-PLAY FAIR MODEL (0 API)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreenBright)
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DetailStatTile(card.homeTeam.take(11), formatOdds(proj.homeFairOdds), "${(proj.homeWinProb * 100).toInt()}%", Modifier.weight(1f))
                                    if (proj.drawFairOdds != null && proj.drawProb != null) {
                                        DetailStatTile("Neriješeno", formatOdds(proj.drawFairOdds), "${(proj.drawProb * 100).toInt()}%", Modifier.weight(1f))
                                    }
                                    DetailStatTile(card.awayTeam.take(11), formatOdds(proj.awayFairOdds), "${(proj.awayWinProb * 100).toInt()}%", Modifier.weight(1f))
                                }
                                if (proj.momentumNoteHr.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(proj.momentumNoteHr, fontSize = 11.sp, color = TerminalColors.TextSecondary)
                                }
                                proj.hedgeOrValueSignalHr?.let { sig ->
                                    Spacer(Modifier.height(6.dp))
                                    Text(sig, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.EvGreenBright)
                                }
                            }
                        }

                        if (derivedFootball != null) {
                            TerminalCard {
                                Text("DIXON-COLES xG · ${derivedFootball.calibratedLeagueLabel.uppercase(Locale.US)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.ChampagneGold)
                                Spacer(Modifier.height(6.dp))
                                TabularText(
                                    "${card.homeTeam.take(14)} ${String.format(Locale.US, "%.2f", derivedFootball.lambdaHome)}  vs  ${String.format(Locale.US, "%.2f", derivedFootball.lambdaAway)} ${card.awayTeam.take(14)}",
                                    fontSize = 14.sp,
                                    color = TerminalColors.TextPrimary
                                )
                            }
                            ModelPriceRow("Oba daju gol (BTTS)", listOf("BTTS Da" to derivedFootball.bttsYesFairOdds, "BTTS Ne" to derivedFootball.bttsNoFairOdds), previewVenue.shortCode, ::minRaw) { sel, fair ->
                                onSelectOutcome("BTTS (Poisson)", sel, fair, null, 0.90)
                            }
                            ModelPriceRow("Dupla šansa", listOf("1X" to derivedFootball.doubleChance1XFairOdds, "X2" to derivedFootball.doubleChanceX2FairOdds, "12" to derivedFootball.doubleChance12FairOdds), previewVenue.shortCode, ::minRaw) { sel, fair ->
                                onSelectOutcome("Dupla šansa", sel, fair, null, 0.90)
                            }
                            ModelPriceRow("Zbroj golova", listOf("Više 1.5" to derivedFootball.over15FairOdds, "Više 2.5" to derivedFootball.over25FairOdds, "Više 3.5" to derivedFootball.over35FairOdds), previewVenue.shortCode, ::minRaw) { sel, fair ->
                                onSelectOutcome("Golovi (Poisson)", sel, fair, null, 0.90)
                            }
                            ModelPriceRow("Najvjerojatniji točni rezultati", derivedFootball.topCorrectScores.take(3), previewVenue.shortCode, ::minRaw) { sel, fair ->
                                onSelectOutcome("Točan rezultat", sel, fair, null, 0.85)
                            }
                        } else if (derivedAlt != null) {
                            TerminalCard {
                                Text("IMPLICIRANI REZULTAT · ${derivedAlt.modelLabel}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.ChampagneGold)
                                Spacer(Modifier.height(6.dp))
                                TabularText(
                                    "${card.homeTeam.take(14)} ${String.format(Locale.US, "%.1f", derivedAlt.impliedHomeScore)}  vs  ${String.format(Locale.US, "%.1f", derivedAlt.impliedAwayScore)} ${card.awayTeam.take(14)}",
                                    fontSize = 14.sp
                                )
                            }
                            ModelPriceRow("Alternativni hendikepi", derivedAlt.altSpreads.take(3).map { it.selectionLabel to it.fairDecimalOdds }, previewVenue.shortCode, ::minRaw) { sel, fair ->
                                onSelectOutcome("Alt Hendikep", sel, fair, null, 0.88)
                            }
                            ModelPriceRow("Alternativni zbrojevi", derivedAlt.altTotals.take(3).map { it.selectionLabel to it.fairDecimalOdds }, previewVenue.shortCode, ::minRaw) { sel, fair ->
                                onSelectOutcome("Alt Zbroj", sel, fair, null, 0.88)
                            }
                        } else {
                            TerminalCard {
                                Text("Izvedeni modeli su dostupni za nogomet (1X2), NBA, NFL i NHL utakmice.", fontSize = 12.sp, color = TerminalColors.TextSecondary)
                            }
                        }
                    }

                    2 -> {
                        // TAB 2: UŽIVO STATISTIKA & MATCH CENTER
                        if (liveInfo == null) {
                            TerminalCard {
                                Text("Utakmica još nema aktivan ESPN Live prijenos podataka.", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Text("Otvori puni Live Match Centar za ručno osvježavanje, snimku kretanja kvota i linkove na prijenose.", fontSize = 12.sp, color = TerminalColors.TextSecondary)
                            }
                        } else {
                            if (liveInfo.stats.isNotEmpty()) {
                                TerminalCard {
                                    Text("STATISTIKA UŽIVO", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.ChampagneGold)
                                    Spacer(Modifier.height(8.dp))
                                    liveInfo.stats.take(8).forEachIndexed { idx, stat ->
                                        if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 5.dp), color = TerminalColors.Divider)
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            TabularText(stat.homeValue, fontSize = 12.sp, color = TerminalColors.EvGreenBright, modifier = Modifier.width(56.dp))
                                            Text(stat.label, fontSize = 11.sp, color = TerminalColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                                            TabularText(stat.awayValue, fontSize = 12.sp, color = TerminalColors.TextPrimary, modifier = Modifier.width(56.dp))
                                        }
                                    }
                                }
                            }
                            if (liveInfo.timeline.isNotEmpty()) {
                                TerminalCard {
                                    Text("KLJUČNI DOGAĐAJI", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.ChampagneGold)
                                    Spacer(Modifier.height(6.dp))
                                    liveInfo.timeline.take(8).forEach { ev ->
                                        Text(
                                            text = "${ev.clock} · ${ev.detail}",
                                            fontSize = 12.sp,
                                            color = if (ev.type == "RED") TerminalColors.NegRed else TerminalColors.TextPrimary,
                                            modifier = Modifier.padding(vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = onOpenFullLiveCenter,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.SurfaceHighlight, contentColor = TerminalColors.TextPrimary)
                        ) {
                            Icon(Icons.Default.LiveTv, null, modifier = Modifier.size(16.dp), tint = TerminalColors.ChampagneGold)
                            Spacer(Modifier.width(8.dp))
                            Text("Otvori Live Centar, Snimku kvota & Streamove", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    3 -> {
                        // TAB 3: AI ANALIZA
                        TerminalCard(borderColor = TerminalColors.ChampagneGold.copy(alpha = 0.35f)) {
                            Text("KVANTITATIVNA AI ANALIZA UTAKMICE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.ChampagneGold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "AI automatski prima sharp fair kvote, kretanje linija, Dixon-Coles/Alt-Line projekcije, statistike uživo, razlike kladionica i tvoj osobni CLV profil za ovaj sport.",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = TerminalColors.TextSecondary
                            )
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = onOpenAi,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF04170E))
                            ) {
                                Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pokreni AI Analizu", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailStatTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(TerminalColors.SurfaceElevated)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        TabularText(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
        Text(sub, fontSize = 10.sp, color = TerminalColors.ChampagneGold)
    }
}

@Composable
private fun ModelPriceRow(
    title: String,
    items: List<Pair<String, Double>>,
    venueCode: String,
    minRaw: (Double) -> Double,
    onTap: (String, Double) -> Unit
) {
    TerminalCard {
        Text(title.uppercase(Locale.US), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { (label, fair) ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TerminalColors.SurfaceElevated)
                        .clickable { onTap(label, fair) }
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(label, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    TabularText(formatOdds(fair), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
                    Text("$venueCode ≥ ${formatOdds(minRaw(fair))}", fontSize = 9.sp, color = TerminalColors.EvGreen)
                }
            }
        }
    }
}

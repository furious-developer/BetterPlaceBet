package com.betterplacebet.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.math.CroatianTaxEngine
import com.betterplacebet.domain.math.PoissonDerivedOddsEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DerivedMarketsAndMatrixSheet(
    card: MatchOddsCard,
    previewVenue: BookmakerVenue,
    settings: AppSettings,
    onSelectDerivedOutcome: (marketLabel: String, selection: String, fairOdds: Double) -> Unit,
    onDismiss: () -> Unit
) {
    val isFootball3Way = card.sport == SportType.FOOTBALL &&
        (card.markets.firstOrNull { it.marketKey == "h2h" }?.outcomes?.size == 3)
    var selectedTab by remember { mutableIntStateOf(if (isFootball3Way) 0 else 1) }

    val derived = remember(card) {
        if (!isFootball3Way) null
        else {
            val h2h = card.markets.first { it.marketKey == "h2h" }
            val homeOut = h2h.outcomes.firstOrNull { it.name.contains(card.homeTeam, true) } ?: h2h.outcomes[0]
            val drawOut = h2h.outcomes.firstOrNull { it.name.contains("draw", true) } ?: h2h.outcomes[1]
            val awayOut = h2h.outcomes.firstOrNull { it.name.contains(card.awayTeam, true) } ?: h2h.outcomes[2]

            val totals25 = card.markets.firstOrNull { m ->
                m.marketKey == "totals" && m.outcomes.any { it.point == 2.5 }
            }
            val pOver25 = totals25?.outcomes
                ?.firstOrNull { it.name.contains("over", true) && it.point == 2.5 }
                ?.fairProbability

            PoissonDerivedOddsEngine.deriveFrom1x2AndTotals(
                pHome = homeOut.fairProbability,
                pDraw = drawOut.fairProbability,
                pAway = awayOut.fairProbability,
                pOver25 = pOver25
            )
        }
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = TerminalColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeader("DERIVED MARKETS & ODDS MATRIX", card.matchTitle)

            TabRow(selectedTabIndex = selectedTab, containerColor = TerminalColors.SurfaceElevated) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Poisson Derived (0 req)", fontSize = 11.sp) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Multi-Book Matrix (${card.bookmakerMatrix.size})", fontSize = 11.sp) }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedTab == 0) {
                    if (derived == null) {
                        TerminalCard(containerColor = TerminalColors.SurfaceElevated) {
                            Text(
                                "Dixon-Coles Poisson Derived Markets require a 3-way Football 1X2 market (e.g., EPL, UCL, La Liga, Serie A, Bundesliga, HNL). Switch to Multi-Book Matrix tab to compare bookmaker outliers.",
                                fontSize = 12.sp,
                                color = TerminalColors.TextSecondary
                            )
                        }
                    } else {
                        fun minRaw(fair: Double): Double = CroatianTaxEngine.findMinimumRawOddsForTargetNetOdds(
                            targetNetEffectiveOdds = fair,
                            referenceStakeEur = 100.0,
                            venue = previewVenue,
                            applyMt = applyMt,
                            applyTax = applyTax
                        )

                        TerminalCard(containerColor = TerminalColors.SurfaceElevated, borderColor = TerminalColors.SharpCyan.copy(alpha = 0.5f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("IMPLIED xG (DIXON-COLES)", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                                    TabularText(
                                        "${card.homeTeam.take(12)} ${String.format(Locale.US, "%.2f", derived.lambdaHome)}  vs  ${String.format(Locale.US, "%.2f", derived.lambdaAway)} ${card.awayTeam.take(12)}",
                                        fontSize = 12.sp,
                                        color = TerminalColors.SharpCyan
                                    )
                                }
                                TerminalBadge("0 API CALLS", TerminalColors.EvGreen, TerminalColors.EvGreenBg)
                            }
                        }

                        // BTTS
                        DerivedRowGroup(
                            title = "BOTH TEAMS TO SCORE (BTTS)",
                            items = listOf(
                                Triple("BTTS Yes", derived.bttsYesFairOdds, minRaw(derived.bttsYesFairOdds)),
                                Triple("BTTS No", derived.bttsNoFairOdds, minRaw(derived.bttsNoFairOdds))
                            ),
                            venueCode = previewVenue.shortCode,
                            onTap = { sel, fair -> onSelectDerivedOutcome("BTTS (Poisson)", sel, fair) }
                        )

                        // Double Chance
                        DerivedRowGroup(
                            title = "DOUBLE CHANCE (1X · X2 · 12)",
                            items = listOf(
                                Triple("1X (Home/Draw)", derived.doubleChance1XFairOdds, minRaw(derived.doubleChance1XFairOdds)),
                                Triple("X2 (Draw/Away)", derived.doubleChanceX2FairOdds, minRaw(derived.doubleChanceX2FairOdds)),
                                Triple("12 (No Draw)", derived.doubleChance12FairOdds, minRaw(derived.doubleChance12FairOdds))
                            ),
                            venueCode = previewVenue.shortCode,
                            onTap = { sel, fair -> onSelectDerivedOutcome("Double Chance", sel, fair) }
                        )

                        // Totals 1.5 / 2.5 / 3.5
                        DerivedRowGroup(
                            title = "TOTAL GOALS (O/U 1.5 · 2.5 · 3.5)",
                            items = listOf(
                                Triple("Over 1.5", derived.over15FairOdds, minRaw(derived.over15FairOdds)),
                                Triple("Over 2.5", derived.over25FairOdds, minRaw(derived.over25FairOdds)),
                                Triple("Over 3.5", derived.over35FairOdds, minRaw(derived.over35FairOdds))
                            ),
                            venueCode = previewVenue.shortCode,
                            onTap = { sel, fair -> onSelectDerivedOutcome("Totals (Poisson)", sel, fair) }
                        )

                        // Team Totals
                        DerivedRowGroup(
                            title = "TEAM TOTALS (0.5+ & 1.5+)",
                            items = listOf(
                                Triple("Home 1.5+", derived.homeOver15FairOdds, minRaw(derived.homeOver15FairOdds)),
                                Triple("Away 0.5+", derived.awayOver05FairOdds, minRaw(derived.awayOver05FairOdds)),
                                Triple("Away 1.5+", derived.awayOver15FairOdds, minRaw(derived.awayOver15FairOdds))
                            ),
                            venueCode = previewVenue.shortCode,
                            onTap = { sel, fair -> onSelectDerivedOutcome("Team Totals (Poisson)", sel, fair) }
                        )

                        // Top 6 Correct Scores
                        Text("TOP 6 CORRECT SCORES (FAIR ODDS)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            derived.topCorrectScores.take(3).forEach { (score, fair) ->
                                DerivedPriceTile(
                                    label = score,
                                    fairOdds = fair,
                                    minEvOdds = minRaw(fair),
                                    venueCode = previewVenue.shortCode,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSelectDerivedOutcome("Correct Score", score, fair) }
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            derived.topCorrectScores.drop(3).take(3).forEach { (score, fair) ->
                                DerivedPriceTile(
                                    label = score,
                                    fairOdds = fair,
                                    minEvOdds = minRaw(fair),
                                    venueCode = previewVenue.shortCode,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSelectDerivedOutcome("Correct Score", score, fair) }
                                )
                            }
                        }
                    }
                } else {
                    // Multi-Book Odds Matrix (Outlier Detector)
                    if (card.bookmakerMatrix.isEmpty()) {
                        Text("No multi-bookmaker quotes cached for this event yet.", fontSize = 12.sp, color = TerminalColors.TextSecondary)
                    } else {
                        val h2hHeaders = card.markets.firstOrNull { it.marketKey == "h2h" }?.outcomes?.map { it.name.take(8) }.orEmpty()
                        TerminalCard(containerColor = TerminalColors.Bg) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("BOOKMAKER", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary, modifier = Modifier.weight(1.4f))
                                h2hHeaders.forEach { h ->
                                    Text(h, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan, modifier = Modifier.weight(0.75f))
                                }
                                Text("BEST EV", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen, modifier = Modifier.weight(0.85f))
                            }
                            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = TerminalColors.Divider)

                            card.bookmakerMatrix.forEachIndexed { idx, row ->
                                if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = TerminalColors.Divider)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (row.hasOutlier) TerminalColors.EvGreenBg else TerminalColors.Bg)
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1.4f)) {
                                        Text(
                                            text = row.bookmakerName,
                                            fontSize = 11.sp,
                                            fontWeight = if (row.isSharp || row.hasOutlier) FontWeight.Bold else FontWeight.Normal,
                                            color = if (row.isSharp) TerminalColors.SharpCyan else TerminalColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (row.hasOutlier) {
                                            Text("OUTLIER", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.EvGreen)
                                        }
                                    }
                                    row.outcomeOdds.forEach { odd ->
                                        TabularText(
                                            text = if (odd > 1.0) formatOdds(odd) else "—",
                                            fontSize = 11.sp,
                                            modifier = Modifier.weight(0.75f)
                                        )
                                    }
                                    val sign = if (row.bestEvVsConsensusPercent >= 0) "+" else ""
                                    TabularText(
                                        text = "$sign${String.format(Locale.US, "%.1f", row.bestEvVsConsensusPercent)}%",
                                        fontSize = 11.sp,
                                        color = if (row.bestEvVsConsensusPercent >= 1.5) TerminalColors.EvGreen else if (row.bestEvVsConsensusPercent >= 0) TerminalColors.MarginalAmber else TerminalColors.TextMuted,
                                        modifier = Modifier.weight(0.85f)
                                    )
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
private fun DerivedRowGroup(
    title: String,
    items: List<Triple<String, Double, Double>>,
    venueCode: String,
    onTap: (selection: String, fairOdds: Double) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { (label, fair, minEv) ->
                DerivedPriceTile(
                    label = label,
                    fairOdds = fair,
                    minEvOdds = minEv,
                    venueCode = venueCode,
                    modifier = Modifier.weight(1f),
                    onClick = { onTap(label, fair) }
                )
            }
        }
    }
}

@Composable
private fun DerivedPriceTile(
    label: String,
    fairOdds: Double,
    minEvOdds: Double,
    venueCode: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(TerminalColors.SurfaceElevated)
            .border(0.8.dp, TerminalColors.Border, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TabularText("Fair ${formatOdds(fairOdds)}", fontSize = 13.sp, color = TerminalColors.SharpCyan)
        TabularText("$venueCode ≥ ${formatOdds(minEvOdds)}", fontSize = 10.sp, color = TerminalColors.EvGreen)
    }
}

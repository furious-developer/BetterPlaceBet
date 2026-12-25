package com.betterplacebet.ui.screens.signals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.model.AzuroSlipLeg
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.ParlayLegInput
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.TopPicksBundle
import com.betterplacebet.ui.components.HeroTerminalCard
import com.betterplacebet.ui.components.LuxurySignalCard
import com.betterplacebet.ui.components.SkeletonMatchCard
import com.betterplacebet.ui.components.TabularText
import com.betterplacebet.ui.components.TerminalBadge
import com.betterplacebet.ui.components.TerminalBanner
import com.betterplacebet.ui.components.TerminalCard
import com.betterplacebet.ui.components.TerminalTopBar
import com.betterplacebet.ui.components.TradeTicketPrefill
import com.betterplacebet.ui.components.WatchlistTargetRow
import com.betterplacebet.ui.components.formatEur
import com.betterplacebet.ui.components.formatOdds
import com.betterplacebet.ui.screens.scanner.ScannerViewModel
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

/**
 * Tab 1: POČETNA (Carbon & Champagne Emerald)
 * Jedan miran, luksuzan pogled: Bankroll -> Najbolje prilike danas -> Uživo sada -> Watchlist.
 */
@Composable
fun SignalsHomeScreen(
    viewModel: ScannerViewModel,
    topPicksBundle: TopPicksBundle,
    hasCachedMatches: Boolean,
    onOpenTradeTicket: (TradeTicketPrefill) -> Unit,
    onOpenCalculators: (initialTab: Int, parlayLegs: List<ParlayLegInput>?) -> Unit,
    onOpenAiStandalone: () -> Unit,
    onOpenAzuroSlip: () -> Unit,
    onOpenMatchDetail: (card: MatchOddsCard, initialTab: Int) -> Unit,
    onNavigateToMarkets: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val wallet by viewModel.walletBalances.collectAsState()
    val openExposureEur by viewModel.openExposureEur.collectAsState()
    val tiltGuard by viewModel.tiltGuardStatus.collectAsState()
    val liveScoreboard by viewModel.liveScoreboard.collectAsState()
    val cachedMatches by viewModel.cachedMatches.collectAsState()

    val selectedLegIds = remember(uiState.azuroSlipLegs) { uiState.azuroSlipLegs.map { it.id }.toSet() }
    val playNow = topPicksBundle.playNow
    var expandWatchlist by remember(playNow.isEmpty()) { mutableStateOf(playNow.isEmpty()) }
    val liveNowGames = remember(liveScoreboard) { liveScoreboard.filter { it.isLive }.take(8) }
    val liquidBankroll = (wallet.totalBankrollEur - openExposureEur).coerceAtLeast(0.0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalColors.Bg)
    ) {
        TerminalTopBar(
            title = "BetterPlaceBet",
            actions = {
                IconButton(onClick = onOpenAiStandalone, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "AI Analitičar", tint = TerminalColors.ChampagneGold, modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.refreshCurrentView()
                    },
                    enabled = !uiState.isRefreshing,
                    modifier = Modifier.size(36.dp)
                ) {
                    if (uiState.isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(17.dp), strokeWidth = 2.dp, color = TerminalColors.EvGreen)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Osvježi", tint = TerminalColors.TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            uiState.errorBanner?.let { err ->
                item(key = "home_err") { TerminalBanner(err, isError = true, onDismiss = viewModel::dismissBanners) }
            }
            uiState.statusBanner?.let { msg ->
                item(key = "home_status") { TerminalBanner(msg, isError = false, onDismiss = viewModel::dismissBanners) }
            }

            // 1. Luxury Bankroll Hero Card (Revolut Ultra style)
            item(key = "home_hero") {
                HeroTerminalCard(
                    glowColor = TerminalColors.HeroGlowGold,
                    borderColor = TerminalColors.ChampagneGold.copy(alpha = 0.25f)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                        Column {
                            Text("UKUPNI BANKROLL", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, color = TerminalColors.TextSecondary)
                            Spacer(Modifier.height(4.dp))
                            TabularText(
                                text = formatEur(wallet.totalBankrollEur),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                color = TerminalColors.TextPrimary
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "Slobodno ${formatEur(liquidBankroll)} · Otvoreno ${formatEur(openExposureEur)}",
                                fontSize = 11.sp,
                                color = TerminalColors.TextSecondary
                            )
                        }
                        if (playNow.isNotEmpty()) {
                            TerminalBadge("${playNow.size} prilike", TerminalColors.EvGreenBright, TerminalColors.EvGreenBg)
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenTradeTicket(
                                    TradeTicketPrefill(
                                        sport = uiState.selectedSport ?: SportType.FOOTBALL,
                                        defaultVenue = uiState.previewVenue
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 11.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF03170F))
                        ) {
                            Icon(Icons.Default.CameraAlt, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Skeniraj listić", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { viewModel.refreshCurrentView() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 11.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp), tint = TerminalColors.ChampagneGold)
                            Spacer(Modifier.width(6.dp))
                            Text("Osvježi kvote", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.TextPrimary)
                        }
                    }
                }
            }

            // Quiet Tilt Guard Notice only if triggered
            if (tiltGuard.isCooldownActive) {
                item(key = "home_tilt") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(TerminalColors.NegRedBg)
                            .border(0.7.dp, TerminalColors.NegRed.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Shield, null, tint = TerminalColors.NegRed, modifier = Modifier.size(16.dp))
                        Text("Tilt Guard aktivan · Kelly ulozi prepolovljeni radi zaštite bankrolla.", fontSize = 12.sp, color = TerminalColors.TextPrimary)
                    }
                }
            }

            // AI Sanity Check Verdict Card if returned
            uiState.sanityCheckResult?.let { verdict ->
                item(key = "home_sanity") {
                    TerminalCard(borderColor = TerminalColors.ChampagneGold.copy(alpha = 0.4f)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("AI PROVJERA SASTAVA I OZLJEDA", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.ChampagneGold)
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Zatvori",
                                tint = TerminalColors.TextMuted,
                                modifier = Modifier.size(16.dp).clickable { viewModel.dismissSanityCheck() }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(verdict, fontSize = 12.sp, lineHeight = 18.sp, color = TerminalColors.TextPrimary)
                    }
                }
            }

            if (uiState.isRefreshing && !hasCachedMatches) {
                items(2) { SkeletonMatchCard() }
            }

            // 2. NAJBOLJE PRILIKE DANAS (PLAY NOW)
            item(key = "home_play_header") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (playNow.isNotEmpty()) "Najbolje prilike danas" else "Prilike danas",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TerminalColors.TextPrimary
                    )
                    if (playNow.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(TerminalColors.ChampagneGoldBg)
                                .clickable(enabled = !uiState.isRunningSanityCheck) {
                                    viewModel.runTopPicksSanityCheck(playNow)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (uiState.isRunningSanityCheck) {
                                CircularProgressIndicator(modifier = Modifier.size(11.dp), strokeWidth = 1.5.dp, color = TerminalColors.ChampagneGold)
                            } else {
                                Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(12.dp), tint = TerminalColors.ChampagneGold)
                            }
                            Text("AI provjera", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.ChampagneGold)
                        }
                    }
                }
            }

            if (playNow.isEmpty()) {
                item(key = "home_play_empty") {
                    TerminalCard {
                        Text(
                            text = if (hasCachedMatches) "Trenutno nema čiste +EV prilike" else "Nema učitanih utakmica",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TerminalColors.TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Najbolja oklada je ponekad strpljenje. Osvježi kvote ili pregledaj ciljane kvote ispod.",
                            fontSize = 12.sp,
                            color = TerminalColors.TextSecondary
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onNavigateToMarkets,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Otvori sve utakmice", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.ChampagneGold)
                        }
                    }
                }
            } else {
                items(playNow, key = { "lux_pn_${it.eventId}_${it.recommendedSelection}" }) { pick ->
                    val condId = pick.azuroConditionId ?: "bridge_${pick.eventId}"
                    val outId = pick.azuroOutcomeId ?: pick.recommendedSelection
                    val pickLegId = "${pick.eventId}_${condId}_${outId}"
                    val isAzuroPick = pick.bestVenue == BookmakerVenue.AZURO ||
                        (!pick.azuroConditionId.isNullOrBlank() && !pick.azuroConditionId.startsWith("bridge_"))
                    val openTicket = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenTradeTicket(
                            TradeTicketPrefill(
                                matchName = pick.matchTitle,
                                sport = pick.sport,
                                market = pick.marketLabel,
                                selection = pick.recommendedSelection,
                                sharpFairOdds = pick.fairDecimalOdds,
                                suggestedOfferedOdds = pick.referenceOdds,
                                defaultVenue = pick.bestVenue ?: uiState.previewVenue,
                                consensusConfidence = pick.confidencePercent / 100.0
                            )
                        )
                    }
                    LuxurySignalCard(
                        pick = pick,
                        isAzuroPick = isAzuroPick,
                        isInAzuroSlip = isAzuroPick && pickLegId in selectedLegIds,
                        onOpenDetails = openTicket,
                        onToggleAzuroSlip = {
                            if (isAzuroPick) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleAzuroSlipLeg(
                                    AzuroSlipLeg(
                                        id = pickLegId,
                                        gameId = pick.eventId,
                                        conditionId = condId,
                                        outcomeId = outId,
                                        matchTitle = pick.matchTitle,
                                        sport = pick.sport,
                                        marketLabel = pick.marketLabel,
                                        selectionLabel = pick.recommendedSelection,
                                        decimalOdds = pick.referenceOdds,
                                        sharpFairOdds = pick.fairDecimalOdds
                                    )
                                )
                            } else {
                                openTicket()
                            }
                        }
                    )
                }

                // 3. Pametni +EV Combo Builder
                topPicksBundle.suggestedCombo?.let { combo ->
                    item(key = "home_combo") {
                        TerminalCard(borderColor = TerminalColors.ChampagneGold.copy(alpha = 0.35f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Pametni +EV Combo (${combo.legs.size} para)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TerminalColors.ChampagneGold)
                                TerminalBadge("+${String.format(Locale.US, "%.1f", combo.comboNetEvPercent)}% EV", TerminalColors.EvGreenBright, TerminalColors.EvGreenBg)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(combo.summaryHr, fontSize = 12.sp, color = TerminalColors.TextSecondary)
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.loadComboToAzuroSlip(combo.legs)
                                        onOpenAzuroSlip()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.ChampagneGold, contentColor = Color(0xFF1A1305))
                                ) {
                                    Text("Ubaci u listić (${formatOdds(combo.combinedOdds)})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        onOpenCalculators(
                                            2,
                                            combo.legs.map { ParlayLegInput("${it.matchTitle}: ${it.recommendedSelection}", it.fairDecimalOdds, it.referenceOdds) }
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Detalji", fontSize = 12.sp, color = TerminalColors.TextPrimary)
                                }
                            }
                        }
                    }
                }
            }

            // 4. UŽIVO SADA — Kompaktni horizontalni ticker (samo kad ima aktivnih utakmica!)
            if (liveNowGames.isNotEmpty()) {
                item(key = "home_live_ticker") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Uživo sada", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(liveNowGames, key = { "hlt_${it.espnEventId}" }) { lv ->
                                LiveTickerPillCard(
                                    liveInfo = lv,
                                    onClick = {
                                        val matched = cachedMatches.firstOrNull { c ->
                                            (c.homeTeam.contains(lv.homeTeam, true) || lv.homeTeam.contains(c.homeTeam, true)) &&
                                                (c.awayTeam.contains(lv.awayTeam, true) || lv.awayTeam.contains(c.awayTeam, true))
                                        }
                                        val card = matched ?: MatchOddsCard(
                                            eventId = "espn_${lv.espnEventId}",
                                            sport = guessHomeSportFromEspnPath(lv.espnPath),
                                            leagueName = lv.leagueLabel,
                                            homeTeam = lv.homeTeam,
                                            awayTeam = lv.awayTeam,
                                            commenceTimeEpochMs = lv.startTimeEpochMs ?: System.currentTimeMillis(),
                                            fetchedAtEpochMs = lv.lastUpdatedMs,
                                            isPropOrNiche = false,
                                            sharpSourceName = "ESPN Live",
                                            markets = emptyList(),
                                            liveInfo = lv
                                        )
                                        onOpenMatchDetail(card, 2)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 5. WATCHLIST (Ciljane kvote — sklopljen ako ima PLAY NOW prilika)
            if (topPicksBundle.watchlist.isNotEmpty()) {
                item(key = "home_wl_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandWatchlist = !expandWatchlist }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ciljane kvote (${topPicksBundle.watchlist.size})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TerminalColors.TextSecondary
                        )
                        Icon(
                            if (expandWatchlist) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = TerminalColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (expandWatchlist) {
                    items(topPicksBundle.watchlist, key = { "hwl_${it.eventId}_${it.recommendedSelection}" }) { pick ->
                        WatchlistTargetRow(
                            pick = pick,
                            onOpenTradeTicket = {
                                onOpenTradeTicket(
                                    TradeTicketPrefill(
                                        matchName = pick.matchTitle,
                                        sport = pick.sport,
                                        market = pick.marketLabel,
                                        selection = pick.recommendedSelection,
                                        sharpFairOdds = pick.fairDecimalOdds,
                                        suggestedOfferedOdds = pick.minEvOddsCrypto,
                                        defaultVenue = pick.bestVenue ?: uiState.previewVenue,
                                        consensusConfidence = pick.confidencePercent / 100.0
                                    )
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveTickerPillCard(
    liveInfo: LiveMatchInfo,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(190.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(TerminalColors.Surface)
            .border(0.65.dp, TerminalColors.NegRed.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("● ${liveInfo.statusClock}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.NegRed)
            Text(liveInfo.leagueLabel, fontSize = 10.sp, color = TerminalColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(liveInfo.homeTeam, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TerminalColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TabularText(liveInfo.homeScore, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreenBright)
        }
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(liveInfo.awayTeam, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TerminalColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TabularText(liveInfo.awayScore, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreenBright)
        }
    }
}

private fun guessHomeSportFromEspnPath(path: String): SportType = when {
    path.startsWith("soccer") -> SportType.FOOTBALL
    path.startsWith("basketball") -> SportType.NBA
    path.startsWith("hockey") -> SportType.NHL
    path.startsWith("football") -> SportType.NFL
    path.startsWith("tennis") -> SportType.TENNIS
    else -> SportType.FOOTBALL
}

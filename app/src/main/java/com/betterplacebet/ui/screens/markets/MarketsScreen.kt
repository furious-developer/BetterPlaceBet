package com.betterplacebet.ui.screens.markets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.model.AzuroSlipLeg
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.SourceFilter
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.ui.components.AzuroOfferCard
import com.betterplacebet.ui.components.EmptyTerminalFeedCard
import com.betterplacebet.ui.components.MinimalMatchCard
import com.betterplacebet.ui.components.PolymarketOrderbookCard
import com.betterplacebet.ui.components.SegmentedPillBar
import com.betterplacebet.ui.components.SkeletonMatchCard
import com.betterplacebet.ui.components.TerminalBanner
import com.betterplacebet.ui.components.TerminalCard
import com.betterplacebet.ui.components.TerminalTopBar
import com.betterplacebet.ui.components.TradeTicketPrefill
import com.betterplacebet.ui.screens.scanner.ScannerViewModel
import com.betterplacebet.ui.theme.TerminalColors

/**
 * Tab 2: UTAKMICE (Objedinjena Ponuda + Uživo)
 * 1-tap segmenti (Svi · Uživo · Azuro · Polymarket) + 1-tap sportovi + minimalističke kartice.
 * Dodir na bilo koju utakmicu otvara bogati MatchDetailSheet ("Sve o utakmici").
 */
@Composable
fun MarketsScreen(
    viewModel: ScannerViewModel,
    filteredMatches: List<MatchOddsCard>,
    onOpenLeaguePicker: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenTradeTicket: (TradeTicketPrefill) -> Unit,
    onOpenMatchDetail: (card: MatchOddsCard, initialTab: Int) -> Unit,
    onOpenWalletConnect: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val dynamicLeagues by viewModel.dynamicLeagues.collectAsState()
    val polyEvents by viewModel.cachedPolymarket.collectAsState()
    val azuroMarkets by viewModel.azuroMarkets.collectAsState()
    val azuroNotice by viewModel.azuroFeedNotice.collectAsState()
    val liveScoreboard by viewModel.liveScoreboard.collectAsState()

    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    var subTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Svi, 1 = ● Uživo, 2 = Azuro, 3 = Polymarket

    val selectedSport = uiState.selectedSport
    val leaguesForSelected = selectedSport?.let { dynamicLeagues[it] ?: it.leagues }.orEmpty()
    val activeLeagueFull = if (selectedSport == null) {
        "Svi sportovi"
    } else {
        val activeKey = settings.activeLeagueKeyFor(selectedSport)
        leaguesForSelected.firstOrNull { it.apiKey == activeKey }?.displayName ?: selectedSport.displayName
    }

    val selectedLegIds = remember(uiState.azuroSlipLegs) { uiState.azuroSlipLegs.map { it.id }.toSet() }

    val filteredPoly = remember(polyEvents, uiState.selectedSport, uiState.searchQuery) {
        val q = uiState.searchQuery.trim().lowercase()
        val sp = uiState.selectedSport
        polyEvents.filter { ev ->
            val spOk = sp == null || ev.sportGuess == sp
            val qOk = q.isBlank() || ev.title.lowercase().contains(q) || ev.question.lowercase().contains(q)
            spOk && qOk
        }
    }

    val filteredAzuro = remember(azuroMarkets, uiState.selectedSport, uiState.searchQuery) {
        val q = uiState.searchQuery.trim().lowercase()
        val sp = uiState.selectedSport
        azuroMarkets.filter { game ->
            val spOk = sp == null || game.sportGuess == null || game.sportGuess == sp
            val qOk = q.isBlank() || game.title.lowercase().contains(q) || game.league.lowercase().contains(q)
            spOk && qOk
        }
    }

    val liveCards = remember(liveScoreboard, filteredMatches, uiState.selectedSport, uiState.searchQuery) {
        val q = uiState.searchQuery.trim().lowercase()
        val sp = uiState.selectedSport
        val espnLive = liveScoreboard
            .filter { it.isLive }
            .filter { lv ->
                val spOk = sp == null || guessSportFromEspnPath(lv.espnPath) == sp
                val qOk = q.isBlank() || lv.homeTeam.lowercase().contains(q) || lv.awayTeam.lowercase().contains(q) || lv.leagueLabel.lowercase().contains(q)
                spOk && qOk
            }
        espnLive.map { lv ->
            filteredMatches.firstOrNull { c ->
                (c.homeTeam.contains(lv.homeTeam, true) || lv.homeTeam.contains(c.homeTeam, true)) &&
                    (c.awayTeam.contains(lv.awayTeam, true) || lv.awayTeam.contains(c.awayTeam, true))
            } ?: MatchOddsCard(
                eventId = "espn_${lv.espnEventId}",
                sport = guessSportFromEspnPath(lv.espnPath),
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
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalColors.Bg)
    ) {
        TerminalTopBar(
            title = "Utakmice",
            actions = {
                IconButton(onClick = { showSearchBar = !showSearchBar }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Pretraži",
                        tint = if (showSearchBar || uiState.searchQuery.isNotBlank()) TerminalColors.ChampagneGold else TerminalColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onOpenFilters, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = "Filteri",
                        tint = if (uiState.onlyEdgeSignals) TerminalColors.EvGreen else TerminalColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (subTab == 1) viewModel.refreshLiveScoresOnly() else viewModel.refreshCurrentView()
                    },
                    enabled = !uiState.isRefreshing && !uiState.isRefreshingLiveScores,
                    modifier = Modifier.size(36.dp)
                ) {
                    if (uiState.isRefreshing || uiState.isRefreshingLiveScores) {
                        CircularProgressIndicator(modifier = Modifier.size(17.dp), strokeWidth = 2.dp, color = TerminalColors.EvGreen)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Osvježi", tint = TerminalColors.TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        )

        // Clean 2-row filter block: Source segments + 1-tap Sport pills
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SegmentedPillBar(
                options = listOf("Svi", "● Uživo", "Azuro", "Poly"),
                selectedIndex = subTab,
                accentColor = when (subTab) {
                    1 -> TerminalColors.NegRed
                    2 -> TerminalColors.EvGreenBright
                    else -> TerminalColors.ChampagneGold
                },
                onSelect = { idx ->
                    subTab = idx
                    when (idx) {
                        1 -> {
                            viewModel.selectSourceFilter(SourceFilter.ALL)
                            viewModel.refreshLiveScoresOnly()
                        }
                        2 -> viewModel.selectSourceFilter(SourceFilter.AZURO)
                        3 -> viewModel.selectSourceFilter(SourceFilter.POLYMARKET)
                        else -> viewModel.selectSourceFilter(SourceFilter.ALL)
                    }
                }
            )

            // 1-Tap Sport Selector (tap active sport again to pick specific league!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SportPill(
                    label = "Sve",
                    selected = selectedSport == null,
                    onClick = { viewModel.selectSport(null) }
                )
                SportType.entries.forEach { sp ->
                    val isSel = selectedSport == sp
                    val activeKey = settings.activeLeagueKeyFor(sp)
                    val leagueShort = (dynamicLeagues[sp] ?: sp.leagues).firstOrNull { it.apiKey == activeKey }?.shortLabel
                    val label = if (isSel && leagueShort != null) "${sportLabelHr(sp)} · $leagueShort ▾" else sportLabelHr(sp)
                    SportPill(
                        label = label,
                        selected = isSel,
                        onClick = {
                            if (isSel) onOpenLeaguePicker() else viewModel.selectSport(sp)
                        }
                    )
                }
            }
        }

        if (showSearchBar || subTab == 3) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Pretraži tim, ligu ili tržište...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, null, modifier = Modifier.size(18.dp), tint = TerminalColors.TextSecondary) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotBlank()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Default.Close, null, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        } else {
            Spacer(Modifier.height(8.dp))
        }

        uiState.errorBanner?.let { err ->
            TerminalBanner(err, isError = true, onDismiss = viewModel::dismissBanners, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        uiState.statusBanner?.let { msg ->
            TerminalBanner(msg, isError = false, onDismiss = viewModel::dismissBanners, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uiState.isRefreshing && filteredMatches.isEmpty() && filteredAzuro.isEmpty() && filteredPoly.isEmpty()) {
                items(3) { SkeletonMatchCard() }
            }

            when (subTab) {
                0 -> {
                    if (filteredMatches.isEmpty() && !uiState.isRefreshing) {
                        item {
                            EmptyTerminalFeedCard(
                                leagueName = activeLeagueFull,
                                timeHorizonLabel = uiState.timeHorizon.label,
                                hasOddsApiKey = settings.oddsApiKey.isNotBlank(),
                                onRefresh = { viewModel.refreshCurrentView() },
                                onOpenTradeTicket = {
                                    onOpenTradeTicket(TradeTicketPrefill(sport = uiState.selectedSport ?: SportType.FOOTBALL, defaultVenue = uiState.previewVenue))
                                }
                            )
                        }
                    } else {
                        items(filteredMatches, key = { it.eventId }) { card ->
                            MinimalMatchCard(
                                card = card,
                                settings = settings,
                                onTogglePin = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.toggleWatchlistPin(card)
                                },
                                onOpenDetail = { onOpenMatchDetail(card, 0) },
                                onQuickTapOutcome = { marketLabel, outcomeName, fairOdds, suggestedOdds, conf ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenTradeTicket(
                                        TradeTicketPrefill(
                                            matchName = card.matchTitle,
                                            sport = card.sport,
                                            market = marketLabel,
                                            selection = outcomeName,
                                            sharpFairOdds = fairOdds,
                                            suggestedOfferedOdds = suggestedOdds,
                                            defaultVenue = uiState.previewVenue,
                                            consensusConfidence = conf
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

                1 -> {
                    // ● UŽIVO (ESPN 0 API kvote + Live Model unutar MatchDetailSheet!)
                    if (liveCards.isEmpty()) {
                        item {
                            TerminalCard {
                                Text("Nema aktivnih utakmica uživo", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Text("Sinkroniziraj besplatni ESPN Live feed (troši 0 Odds API zahtjeva).", fontSize = 12.sp, color = TerminalColors.TextSecondary)
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = viewModel::refreshLiveScoresOnly,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF04170E))
                                ) {
                                    Text("Sinkroniziraj uživo (0 kvote)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        items(liveCards, key = { "live_${it.eventId}" }) { card ->
                            MinimalMatchCard(
                                card = card,
                                settings = settings,
                                onTogglePin = { viewModel.toggleWatchlistPin(card) },
                                onOpenDetail = { onOpenMatchDetail(card, 2) },
                                onQuickTapOutcome = { marketLabel, outcomeName, fairOdds, suggestedOdds, conf ->
                                    onOpenTradeTicket(
                                        TradeTicketPrefill(
                                            matchName = card.matchTitle,
                                            sport = card.sport,
                                            market = marketLabel,
                                            selection = outcomeName,
                                            sharpFairOdds = fairOdds,
                                            suggestedOfferedOdds = suggestedOdds,
                                            defaultVenue = uiState.previewVenue,
                                            consensusConfidence = conf
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

                2 -> {
                    // AZURO 0% POREZA
                    if (!azuroNotice.isNullOrBlank()) {
                        item(key = "az_notice") {
                            TerminalCard(borderColor = TerminalColors.MarginalAmber.copy(alpha = 0.4f)) {
                                Text(azuroNotice!!, fontSize = 12.sp, color = TerminalColors.TextSecondary)
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onOpenWalletConnect, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                        Text("Spoji novčanik", fontSize = 12.sp, color = TerminalColors.ChampagneGold)
                                    }
                                    OutlinedButton(onClick = { viewModel.refreshAzuroOnly() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                        Text("Osvježi", fontSize = 12.sp, color = TerminalColors.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                    if (filteredAzuro.isEmpty() && !uiState.isRefreshing) {
                        item {
                            TerminalCard {
                                Text("Nema aktivnih Azuro parova", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(onClick = { viewModel.refreshAzuroOnly() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                                    Text("Osvježi Azuro (0 kvote)", fontSize = 12.sp, color = TerminalColors.EvGreen)
                                }
                            }
                        }
                    } else {
                        items(filteredAzuro, key = { "az_${it.gameId}" }) { game ->
                            AzuroOfferCard(
                                game = game,
                                selectedLegIds = selectedLegIds,
                                onToggleOutcome = { out ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val legId = "${game.gameId}_${out.conditionId}_${out.outcomeId}"
                                    viewModel.toggleAzuroSlipLeg(
                                        AzuroSlipLeg(
                                            id = legId,
                                            gameId = game.gameId,
                                            conditionId = out.conditionId,
                                            outcomeId = out.outcomeId,
                                            matchTitle = game.title,
                                            sport = game.sportGuess ?: uiState.selectedSport ?: SportType.FOOTBALL,
                                            marketLabel = out.marketLabel,
                                            selectionLabel = out.label,
                                            decimalOdds = out.decimalOdds,
                                            sharpFairOdds = out.sharpFairOdds,
                                            dappUrl = game.dappUrl
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

                3 -> {
                    // POLYMARKET
                    if (filteredPoly.isEmpty() && !uiState.isRefreshing) {
                        item {
                            TerminalCard {
                                Text("Nema učitanih Polymarket tržišta", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(onClick = { viewModel.refreshCurrentView() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                                    Text("Osvježi Polymarket (0 kvote)", fontSize = 12.sp, color = TerminalColors.ChampagneGold)
                                }
                            }
                        }
                    } else {
                        items(filteredPoly, key = { "pm_${it.id}" }) { poly ->
                            PolymarketOrderbookCard(
                                event = poly,
                                onTapOutcome = { label, odds ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenTradeTicket(
                                        TradeTicketPrefill(
                                            matchName = poly.title,
                                            sport = poly.sportGuess ?: uiState.selectedSport ?: SportType.FOOTBALL,
                                            market = "Polymarket",
                                            selection = label,
                                            sharpFairOdds = odds,
                                            suggestedOfferedOdds = odds,
                                            defaultVenue = BookmakerVenue.POLYMARKET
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
}

@Composable
private fun SportPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) TerminalColors.ChampagneGoldBg else TerminalColors.Surface)
            .border(
                width = 0.7.dp,
                color = if (selected) TerminalColors.ChampagneGold.copy(alpha = 0.6f) else TerminalColors.BorderSubtle,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) TerminalColors.ChampagneGold else TerminalColors.TextSecondary,
            maxLines = 1
        )
    }
}

private fun sportLabelHr(sport: SportType): String = when (sport) {
    SportType.FOOTBALL -> "Nogomet"
    SportType.NBA -> "NBA"
    SportType.NHL -> "NHL"
    SportType.NFL -> "NFL"
    SportType.TENNIS -> "Tenis"
}

private fun guessSportFromEspnPath(path: String): SportType = when {
    path.startsWith("soccer") -> SportType.FOOTBALL
    path.startsWith("basketball") -> SportType.NBA
    path.startsWith("hockey") -> SportType.NHL
    path.startsWith("football") -> SportType.NFL
    path.startsWith("tennis") -> SportType.TENNIS
    else -> SportType.FOOTBALL
}

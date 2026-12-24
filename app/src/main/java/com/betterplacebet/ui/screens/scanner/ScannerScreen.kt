package com.betterplacebet.ui.screens.scanner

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.MarketFilter
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.ParlayLegInput
import com.betterplacebet.domain.model.PolymarketEventCard
import com.betterplacebet.domain.model.SourceFilter
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.TimeHorizonFilter
import com.betterplacebet.ui.components.CalculatorsDialog
import com.betterplacebet.ui.components.DerivedMarketsAndMatrixSheet
import com.betterplacebet.ui.components.EvPercentBadge
import com.betterplacebet.ui.components.LineMovementBadge
import com.betterplacebet.ui.components.LiveMatchCenterSheet
import com.betterplacebet.ui.components.QuotaPill
import com.betterplacebet.ui.components.SectionHeader
import com.betterplacebet.ui.components.TabularText
import com.betterplacebet.ui.components.TerminalBadge
import com.betterplacebet.ui.components.TerminalBanner
import com.betterplacebet.ui.components.TerminalCard
import com.betterplacebet.ui.components.TradeTicketBottomSheet
import com.betterplacebet.ui.components.TradeTicketPrefill
import com.betterplacebet.ui.components.VenueChip
import com.betterplacebet.ui.components.formatOdds
import com.betterplacebet.ui.theme.TerminalColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(
    viewModel: ScannerViewModel,
    onOpenAiForMatch: (eventId: String, matchTitle: String, contextBlock: String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val quota by viewModel.quotaStatus.collectAsState()
    val wallet by viewModel.walletBalances.collectAsState()
    val openExposureEur by viewModel.openExposureEur.collectAsState()
    val tiltGuard by viewModel.tiltGuardStatus.collectAsState()
    val matches by viewModel.cachedMatches.collectAsState()
    val polyEvents by viewModel.cachedPolymarket.collectAsState()
    val liveScoreboard by viewModel.liveScoreboard.collectAsState()
    val activeLiveTape by viewModel.activeLiveTape.collectAsState()

    var activeTicket by remember { mutableStateOf<TradeTicketPrefill?>(null) }
    var showCalculators by remember { mutableStateOf(false) }
    var calcInitialTab by remember { mutableStateOf(0) }
    var calcInitialParlayLegs by remember { mutableStateOf<List<ParlayLegInput>?>(null) }
    var derivedMatrixCard by remember { mutableStateOf<MatchOddsCard?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.pendingSharedImageUri) {
        uiState.pendingSharedImageUri?.let { uri ->
            activeTicket = TradeTicketPrefill(
                sport = uiState.selectedSport,
                defaultVenue = uiState.previewVenue,
                initialImageUri = uri
            )
            viewModel.consumeSharedSlipUri()
        }
    }

    // Local 0-API-cost Multi-Filter (Time Horizon + Search + Edge Signals + Watchlist)
    val nowMs = System.currentTimeMillis()
    val filteredMatches = remember(matches, uiState.timeHorizon, uiState.searchQuery, uiState.onlyEdgeSignals, uiState.onlyWatchlist) {
        val q = uiState.searchQuery.trim().lowercase()
        matches.filter { card ->
            val timeOk = when (uiState.timeHorizon) {
                TimeHorizonFilter.LIVE -> card.liveInfo?.isLive == true ||
                    (card.commenceTimeEpochMs <= nowMs && card.commenceTimeEpochMs >= nowMs - 3L * 3600 * 1000)
                TimeHorizonFilter.HOURS_24 -> card.commenceTimeEpochMs <= nowMs + 24L * 3600 * 1000
                TimeHorizonFilter.DAYS_3 -> card.commenceTimeEpochMs <= nowMs + 72L * 3600 * 1000
                TimeHorizonFilter.DAYS_7 -> card.commenceTimeEpochMs <= nowMs + 168L * 3600 * 1000
                TimeHorizonFilter.ALL -> true
            }
            val searchOk = q.isBlank() ||
                card.matchTitle.lowercase().contains(q) ||
                card.leagueName.lowercase().contains(q) ||
                card.markets.any { m -> m.outcomes.any { it.name.lowercase().contains(q) } }
            val edgeOk = !uiState.onlyEdgeSignals || card.hasEdgeSignal
            val watchOk = !uiState.onlyWatchlist || card.isPinned
            timeOk && searchOk && edgeOk && watchOk
        }
    }

    val filteredPoly = remember(polyEvents, uiState.selectedSport, uiState.sourceFilter, uiState.searchQuery) {
        val q = uiState.searchQuery.trim().lowercase()
        val base = if (q.isNotBlank()) {
            polyEvents.filter { it.title.lowercase().contains(q) || it.question.lowercase().contains(q) }
        } else if (uiState.sourceFilter == SourceFilter.POLYMARKET) {
            polyEvents
        } else {
            polyEvents.filter { it.sportGuess == uiState.selectedSport }
        }
        base
    }

    val standaloneLiveGames = remember(liveScoreboard, filteredMatches, uiState.timeHorizon, uiState.searchQuery) {
        if (uiState.timeHorizon != TimeHorizonFilter.LIVE) emptyList()
        else {
            val q = uiState.searchQuery.trim().lowercase()
            liveScoreboard.filter { lv ->
                (lv.isLive || !lv.isFinished) &&
                    (q.isBlank() || lv.homeTeam.lowercase().contains(q) || lv.awayTeam.lowercase().contains(q) || lv.leagueLabel.lowercase().contains(q))
            }
        }
    }

    val activeLeagueKey = settings.activeLeagueKeyFor(uiState.selectedSport)

    Scaffold(
        containerColor = TerminalColors.Bg,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    activeTicket = TradeTicketPrefill(
                        sport = uiState.selectedSport,
                        defaultVenue = uiState.previewVenue
                    )
                },
                containerColor = TerminalColors.EvGreen,
                contentColor = TerminalColors.Bg,
                icon = { Icon(Icons.Default.CameraAlt, contentDescription = "Scan Slip") },
                text = { Text("Scan / Check", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp) }
            )
        }
    ) { innerPad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPad.calculateBottomPadding())
        ) {
            // Sticky Pro Terminal Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalColors.Surface)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("BetterPlaceBet", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.EvGreen)
                        TerminalBadge("v3.0", TerminalColors.SharpCyan, TerminalColors.SharpCyanBg)
                    }
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        QuotaPill(quota)
                        TerminalBadge(settings.devigMethod.label.uppercase(Locale.US), TerminalColors.SteamPurple, TerminalColors.SteamPurpleBg)
                        TerminalBadge(uiState.previewVenue.shortCode, TerminalColors.MarginalAmber, TerminalColors.MarginalAmberBg)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showSearchBar = !showSearchBar }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Search, contentDescription = "Search", tint = if (showSearchBar || uiState.searchQuery.isNotBlank()) TerminalColors.EvGreen else TerminalColors.TextSecondary)
                    }
                    IconButton(onClick = { calcInitialTab = 0; calcInitialParlayLegs = null; showCalculators = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Calculate, contentDescription = "Calculators", tint = TerminalColors.MarginalAmber)
                    }
                    IconButton(onClick = { showFilterSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Tune, contentDescription = "Filters", tint = TerminalColors.SharpCyan)
                    }
                    IconButton(
                        onClick = { viewModel.refreshCurrentView() },
                        enabled = !uiState.isRefreshing,
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (uiState.isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TerminalColors.EvGreen)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TerminalColors.EvGreen)
                        }
                    }
                }
            }
            HorizontalDivider(color = TerminalColors.Divider)

            // 1-Tap Time Horizon Filter Bar (LIVE · 24h · 3d · 7d · All) + Watchlist & Edge Signals
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalColors.Surface.copy(alpha = 0.75f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TimeHorizonFilter.entries.forEach { tf ->
                    val sel = uiState.timeHorizon == tf
                    val isLiveChip = tf == TimeHorizonFilter.LIVE
                    val activeColor = if (isLiveChip) TerminalColors.NegRed else TerminalColors.EvGreen
                    val activeBg = if (isLiveChip) TerminalColors.NegRedBg else TerminalColors.EvGreenBg
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (sel) activeBg else TerminalColors.SurfaceElevated)
                            .border(1.dp, if (sel) activeColor else TerminalColors.Border, RoundedCornerShape(7.dp))
                            .clickable { viewModel.selectTimeHorizon(tf) }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (isLiveChip) "● LIVE" else tf.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) activeColor else TerminalColors.TextSecondary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (uiState.onlyWatchlist) TerminalColors.MarginalAmberBg else TerminalColors.SurfaceElevated)
                        .border(1.dp, if (uiState.onlyWatchlist) TerminalColors.MarginalAmber else TerminalColors.Border, RoundedCornerShape(7.dp))
                        .clickable { viewModel.toggleOnlyWatchlist() }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "★ Watchlist",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (uiState.onlyWatchlist) TerminalColors.MarginalAmber else TerminalColors.TextSecondary
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (uiState.onlyEdgeSignals) TerminalColors.SteamPurpleBg else TerminalColors.SurfaceElevated)
                        .border(1.dp, if (uiState.onlyEdgeSignals) TerminalColors.SteamPurple else TerminalColors.Border, RoundedCornerShape(7.dp))
                        .clickable { viewModel.toggleOnlyEdgeSignals() }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "+EV / Steam",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (uiState.onlyEdgeSignals) TerminalColors.SteamPurple else TerminalColors.TextSecondary
                    )
                }
            }

            // Sport + Polymarket Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SportType.entries.forEach { sport ->
                    val selected = uiState.selectedSport == sport && uiState.sourceFilter != SourceFilter.POLYMARKET
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (uiState.sourceFilter == SourceFilter.POLYMARKET) viewModel.selectSourceFilter(SourceFilter.ALL)
                            viewModel.selectSport(sport)
                        },
                        label = { Text(sport.displayName, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TerminalColors.EvGreenBg,
                            selectedLabelColor = TerminalColors.EvGreen
                        )
                    )
                }
                FilterChip(
                    selected = uiState.sourceFilter == SourceFilter.POLYMARKET,
                    onClick = {
                        viewModel.selectSourceFilter(
                            if (uiState.sourceFilter == SourceFilter.POLYMARKET) SourceFilter.ALL else SourceFilter.POLYMARKET
                        )
                    },
                    label = { Text("Polymarket", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TerminalColors.PolyBlueBg,
                        selectedLabelColor = TerminalColors.PolyBlue
                    )
                )
            }

            // League Picker Strip (EPL, UCL, La Liga, Serie A, Bundes, HNL | NBA/EuroL | etc.)
            if (uiState.sourceFilter != SourceFilter.POLYMARKET) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.selectedSport.leagues.forEach { league ->
                        val active = activeLeagueKey == league.apiKey
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) TerminalColors.SharpCyanBg else TerminalColors.SurfaceElevated)
                                .border(1.dp, if (active) TerminalColors.SharpCyan else TerminalColors.Border, RoundedCornerShape(7.dp))
                                .clickable { viewModel.selectLeagueForSport(uiState.selectedSport, league.apiKey) }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = league.shortLabel,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) TerminalColors.SharpCyan else TerminalColors.TextSecondary
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (uiState.marketFilter == MarketFilter.PLAYER_PROPS_NICHE) TerminalColors.SteamPurpleBg else TerminalColors.SurfaceElevated)
                            .border(
                                1.dp,
                                if (uiState.marketFilter == MarketFilter.PLAYER_PROPS_NICHE) TerminalColors.SteamPurple else TerminalColors.Border,
                                RoundedCornerShape(7.dp)
                            )
                            .clickable {
                                viewModel.selectMarketFilter(
                                    if (uiState.marketFilter == MarketFilter.MAIN_LINES) MarketFilter.PLAYER_PROPS_NICHE else MarketFilter.MAIN_LINES
                                )
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (uiState.marketFilter == MarketFilter.MAIN_LINES) "Main Lines" else "Props & Niche",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (uiState.marketFilter == MarketFilter.PLAYER_PROPS_NICHE) TerminalColors.SteamPurple else TerminalColors.TextSecondary
                        )
                    }
                }
            }

            // Instant Search Input (teams, players, leagues, Polymarket)
            if (showSearchBar || uiState.sourceFilter == SourceFilter.POLYMARKET) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Search team, player, league or Polymarket...", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, null, modifier = Modifier.size(18.dp), tint = TerminalColors.SharpCyan) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotBlank()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Close, null, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            uiState.errorBanner?.let { err ->
                TerminalBanner(err, isError = true, onDismiss = viewModel::dismissBanners, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
            uiState.statusBanner?.let { msg ->
                TerminalBanner(msg, isError = false, onDismiss = viewModel::dismissBanners, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }

            // Market Feed
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 86.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val showSharp = uiState.sourceFilter != SourceFilter.POLYMARKET
                val showPoly = uiState.sourceFilter != SourceFilter.SHARP_API

                // Free ESPN Live Scoreboard Feed when LIVE tab is selected
                if (uiState.timeHorizon == TimeHorizonFilter.LIVE && standaloneLiveGames.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "● ESPN LIVE SCOREBOARD (${standaloneLiveGames.size} · 0 API QUOTA)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = TerminalColors.NegRed
                            )
                            Text(
                                text = "Sync Live",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TerminalColors.EvGreen,
                                modifier = Modifier.clickable { viewModel.refreshLiveScoresOnly() }
                            )
                        }
                    }
                    items(standaloneLiveGames, key = { "espn_${it.espnEventId}" }) { lv ->
                        EspnLiveQuickCard(
                            liveInfo = lv,
                            onOpenCenter = {
                                val syntheticCard = MatchOddsCard(
                                    eventId = "espn_${lv.espnEventId}",
                                    sport = uiState.selectedSport,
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
                                viewModel.openLiveMatchCenter(syntheticCard)
                            }
                        )
                    }
                }

                if (showSharp && filteredMatches.isNotEmpty()) {
                    item {
                        Text(
                            text = "SHARP CONSENSUS · ${filteredMatches.size} MATCHES (${uiState.timeHorizon.label})",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = TerminalColors.SharpCyan
                        )
                    }
                    items(filteredMatches, key = { it.eventId }) { card ->
                        OrderbookMatchCard(
                            card = card,
                            previewVenue = uiState.previewVenue,
                            settings = settings,
                            onTogglePin = { viewModel.toggleWatchlistPin(card) },
                            onOpenLiveCenter = { viewModel.openLiveMatchCenter(card) },
                            onOpenDerivedMatrix = { derivedMatrixCard = card },
                            onTapOutcomeTile = { marketLabel, outcomeName, fairOdds, suggestedOdds, conf ->
                                activeTicket = TradeTicketPrefill(
                                    matchName = card.matchTitle,
                                    sport = card.sport,
                                    market = marketLabel,
                                    selection = outcomeName,
                                    sharpFairOdds = fairOdds,
                                    suggestedOfferedOdds = suggestedOdds,
                                    defaultVenue = uiState.previewVenue,
                                    consensusConfidence = conf
                                )
                            },
                            onLoadProps = { viewModel.fetchPlayerPropsForMatch(card) },
                            onOpenAi = {
                                onOpenAiForMatch(card.eventId, card.matchTitle, viewModel.buildMatchContextForAi(card))
                            }
                        )
                    }
                }

                if (showPoly && filteredPoly.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "POLYMARKET CLOB MARKETS (${filteredPoly.size} · VWAP $100 FILL)",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = TerminalColors.PolyBlue
                        )
                    }
                    items(filteredPoly, key = { "poly_${it.id}" }) { poly ->
                        PolymarketOrderbookCard(
                            event = poly,
                            onTapOutcome = { label, odds ->
                                activeTicket = TradeTicketPrefill(
                                    matchName = poly.title,
                                    sport = poly.sportGuess ?: uiState.selectedSport,
                                    market = "Polymarket CLOB",
                                    selection = label,
                                    sharpFairOdds = odds,
                                    suggestedOfferedOdds = odds,
                                    defaultVenue = BookmakerVenue.POLYMARKET
                                )
                            }
                        )
                    }
                }

                if ((!showSharp || filteredMatches.isEmpty()) && (!showPoly || filteredPoly.isEmpty()) && standaloneLiveGames.isEmpty()) {
                    item {
                        EmptyTerminalFeedCard(
                            leagueName = uiState.selectedSport.leagues.firstOrNull { it.apiKey == activeLeagueKey }?.displayName
                                ?: uiState.selectedSport.displayName,
                            timeHorizonLabel = uiState.timeHorizon.label,
                            hasOddsApiKey = settings.oddsApiKey.isNotBlank(),
                            onRefresh = viewModel::refreshCurrentView,
                            onSyncLiveOnly = viewModel::refreshLiveScoresOnly,
                            onOpenTradeTicket = {
                                activeTicket = TradeTicketPrefill(sport = uiState.selectedSport, defaultVenue = uiState.previewVenue)
                            },
                            onOpenCalculators = { showCalculators = true }
                        )
                    }
                }
            }
        }
    }

    // Bottom Trade Ticket (with Tilt Guard Cool-Down & HR Ticket Split!)
    activeTicket?.let { prefill ->
        TradeTicketBottomSheet(
            prefill = prefill,
            settings = settings,
            totalBankrollEur = wallet.totalBankrollEur,
            currentOpenExposureEur = openExposureEur,
            tiltGuardStatus = tiltGuard,
            isScanningOcr = uiState.isScanningOcr,
            ocrResult = uiState.ocrResult,
            ocrError = uiState.ocrError,
            onScanImageUri = viewModel::scanBetSlipUri,
            onClearOcr = viewModel::clearOcrState,
            onOpenBatchParlay = { legs ->
                calcInitialTab = 2
                calcInitialParlayLegs = legs
                showCalculators = true
            },
            onLogBet = { matchName, sport, market, sel, venue, stake, rawOdds, mt, tax, fairOdds, ev, splitCount ->
                viewModel.logBetFromScanner(matchName, sport, market, sel, venue, stake, rawOdds, mt, tax, fairOdds, ev, splitCount)
            },
            onDismiss = { activeTicket = null }
        )
    }

    // Live Match Center Sheet (Live Stats + Timeline + Odds Tape Replay + Official Stream Launcher)
    uiState.activeLiveCenterCard?.let { card ->
        LiveMatchCenterSheet(
            card = card,
            liveInfo = uiState.activeLiveCenterDetail ?: card.liveInfo,
            tapePoints = activeLiveTape,
            isLoading = uiState.isLoadingLiveCenter,
            onRefreshLive = viewModel::refreshOpenLiveCenter,
            onDismiss = viewModel::closeLiveMatchCenter
        )
    }

    // Filter & Devig Bottom Sheet
    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = TerminalColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeader("SCANNER FILTERS & DEVIGGING", "Recalculates cached odds instantly (0 API calls)")

                Text("Data Source", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SourceFilter.entries.forEach { sf ->
                        FilterChip(selected = uiState.sourceFilter == sf, onClick = { viewModel.selectSourceFilter(sf) }, label = { Text(sf.label, fontSize = 11.sp) })
                    }
                }

                Text("Devigging Method", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DevigMethod.entries.forEach { m ->
                        FilterChip(selected = settings.devigMethod == m, onClick = { viewModel.setDevigMethod(m) }, label = { Text(m.label, fontSize = 11.sp) })
                    }
                }
                Text(settings.devigMethod.shortDescription, fontSize = 11.sp, color = TerminalColors.TextMuted)

                Text("+EV Threshold Preview Venue", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BookmakerVenue.entries.forEach { venue ->
                        VenueChip(venue = venue, selected = uiState.previewVenue == venue, onClick = { viewModel.selectPreviewVenue(venue) })
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Polymarket All-Category Scan", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Include politics, crypto & futures alongside sports", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    }
                    Switch(checked = uiState.includeAllPolymarketCategories, onCheckedChange = viewModel::toggleAllPolymarketCategories)
                }
            }
        }
    }

    derivedMatrixCard?.let { card ->
        DerivedMarketsAndMatrixSheet(
            card = card,
            previewVenue = uiState.previewVenue,
            settings = settings,
            onSelectDerivedOutcome = { marketLabel, sel, fairOdds ->
                derivedMatrixCard = null
                activeTicket = TradeTicketPrefill(
                    matchName = card.matchTitle,
                    sport = card.sport,
                    market = marketLabel,
                    selection = sel,
                    sharpFairOdds = fairOdds,
                    defaultVenue = uiState.previewVenue
                )
            },
            onDismiss = { derivedMatrixCard = null }
        )
    }

    if (showCalculators) {
        CalculatorsDialog(
            polymarketSlippageDefault = settings.polymarketSlippagePercent,
            initialTab = calcInitialTab,
            initialParlayLegs = calcInitialParlayLegs,
            onDismiss = { showCalculators = false }
        )
    }
}

@Composable
private fun EspnLiveQuickCard(
    liveInfo: LiveMatchInfo,
    onOpenCenter: () -> Unit
) {
    TerminalCard(
        borderColor = if (liveInfo.isLive) TerminalColors.NegRed.copy(alpha = 0.6f) else TerminalColors.Border
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (liveInfo.isLive) {
                        TerminalBadge("● LIVE ${liveInfo.statusClock}", TerminalColors.NegRed, TerminalColors.NegRedBg)
                    } else {
                        TerminalBadge(liveInfo.statusClock, TerminalColors.TextSecondary, TerminalColors.SurfaceElevated)
                    }
                    Text(liveInfo.leagueLabel, fontSize = 10.sp, color = TerminalColors.TextSecondary)
                }
                Spacer(Modifier.height(4.dp))
                Text("${liveInfo.homeTeam} vs ${liveInfo.awayTeam}", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                TabularText(
                    text = "${liveInfo.homeScore} - ${liveInfo.awayScore}",
                    fontSize = 18.sp,
                    color = if (liveInfo.isLive) TerminalColors.EvGreen else TerminalColors.TextPrimary
                )
                Text("Live Center →", fontSize = 10.sp, color = TerminalColors.SharpCyan, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun OrderbookMatchCard(
    card: MatchOddsCard,
    previewVenue: BookmakerVenue,
    settings: AppSettings,
    onTogglePin: () -> Unit,
    onOpenLiveCenter: () -> Unit,
    onOpenDerivedMatrix: () -> Unit,
    onTapOutcomeTile: (marketLabel: String, outcomeName: String, fairOdds: Double, suggestedOdds: Double?, confidence: Double) -> Unit,
    onLoadProps: () -> Unit,
    onOpenAi: () -> Unit
) {
    val kickoffStr = remember(card.commenceTimeEpochMs) {
        SimpleDateFormat("dd MMM · HH:mm", Locale.US).format(Date(card.commenceTimeEpochMs))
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

    val topMarket = card.markets.firstOrNull()
    val confidencePct = ((topMarket?.consensusConfidence ?: 1.0) * 100.0).toInt()

    TerminalCard(
        borderColor = when {
            card.liveInfo?.isLive == true -> TerminalColors.NegRed.copy(alpha = 0.7f)
            (card.polymarketArbPercent ?: 0.0) > 0.0 -> TerminalColors.EvGreen
            card.isPinned -> TerminalColors.MarginalAmber.copy(alpha = 0.65f)
            else -> TerminalColors.Border
        }
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                card.liveInfo?.takeIf { it.isLive }?.let { lv ->
                    TerminalBadge("● ${lv.statusClock} · ${lv.homeScore}-${lv.awayScore}", TerminalColors.NegRed, TerminalColors.NegRedBg)
                }
                Text(
                    text = "${card.leagueName} · $kickoffStr",
                    fontSize = 10.sp,
                    color = TerminalColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TerminalBadge(card.sharpSourceName.uppercase(Locale.US), TerminalColors.SharpCyan, TerminalColors.SharpCyanBg)
                TerminalBadge(
                    text = "$confidencePct%",
                    textColor = if (confidencePct >= 85) TerminalColors.EvGreen else TerminalColors.MarginalAmber,
                    backgroundColor = if (confidencePct >= 85) TerminalColors.EvGreenBg else TerminalColors.MarginalAmberBg
                )
                IconButton(onClick = onTogglePin, modifier = Modifier.size(24.dp)) {
                    Icon(
                        imageVector = if (card.isPinned) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Pin to Watchlist",
                        tint = if (card.isPinned) TerminalColors.MarginalAmber else TerminalColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(3.dp))
        Text(card.matchTitle, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)

        card.polymarketArbPercent?.let { arb ->
            Spacer(Modifier.height(4.dp))
            TerminalBadge("⚡ POLYMARKET vs SHARP ARB: +${String.format(Locale.US, "%.2f", arb)}%", TerminalColors.EvGreen, TerminalColors.EvGreenBg)
        }

        Spacer(Modifier.height(7.dp))

        card.markets.take(2).forEachIndexed { idx, market ->
            if (idx > 0) Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(market.marketLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
                Text("Vig ${String.format(Locale.US, "%.1f", market.overroundPercent)}%", fontSize = 10.sp, color = TerminalColors.TextMuted)
            }
            Spacer(Modifier.height(4.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                market.outcomes.take(3).forEach { out ->
                    val minEvRawOdds = CroatianTaxEngine.findMinimumRawOddsForTargetNetOdds(
                        targetNetEffectiveOdds = out.fairDecimalOdds,
                        referenceStakeEur = 100.0,
                        venue = previewVenue,
                        applyMt = applyMt,
                        applyTax = applyTax,
                        polymarketSlippagePercent = if (previewVenue == BookmakerVenue.POLYMARKET) settings.polymarketSlippagePercent else 0.0
                    )
                    val moveArrow = when (out.lineMovementDirection) {
                        -1 -> " ↓"
                        1 -> " ↑"
                        else -> ""
                    }
                    val tileBorder = when {
                        out.isSteamMove -> TerminalColors.SteamPurple
                        (out.bestSoftOdds ?: 0.0) > out.fairDecimalOdds * 1.015 -> TerminalColors.EvGreen.copy(alpha = 0.7f)
                        else -> TerminalColors.Border
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(TerminalColors.SurfaceElevated)
                            .border(0.9.dp, tileBorder, RoundedCornerShape(9.dp))
                            .clickable {
                                onTapOutcomeTile(
                                    market.marketLabel,
                                    out.name,
                                    out.fairDecimalOdds,
                                    out.bestSoftOdds ?: out.polymarketDecimalOdds,
                                    out.consensusConfidence
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(out.name, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TabularText(
                            text = "${formatOdds(out.fairDecimalOdds)}$moveArrow",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (out.isSteamMove) TerminalColors.SteamPurple else TerminalColors.SharpCyan
                        )
                        TabularText(
                            text = "${previewVenue.shortCode} ≥ ${formatOdds(minEvRawOdds)}",
                            fontSize = 10.sp,
                            color = TerminalColors.EvGreen
                        )
                    }
                }
            }

            val steamOrSoft = market.outcomes.filter {
                it.previousSharpOdds != null ||
                    (it.bestSoftOdds != null && (it.fairProbability * it.bestSoftOdds - 1.0) > 0.01) ||
                    it.polymarketPrice != null
            }
            if (steamOrSoft.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    steamOrSoft.forEach { out ->
                        out.previousSharpOdds?.let { prev -> LineMovementBadge(out.sharpBookmaker, prev, out.sharpRawOdds, out.isSteamMove) }
                        out.bestSoftOdds?.let { soft ->
                            val ev = (out.fairProbability * soft - 1.0) * 100.0
                            if (ev > 1.0) EvPercentBadge(ev)
                        }
                        out.polymarketPrice?.let { p ->
                            TerminalBadge(
                                "POLY $${String.format(Locale.US, "%.2f", p)} (${formatOdds(out.polymarketDecimalOdds ?: 0.0)})",
                                TerminalColors.PolyBlue,
                                TerminalColors.PolyBlueBg
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(TerminalColors.NegRedBg)
                        .clickable(onClick = onOpenLiveCenter)
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LiveTv, null, modifier = Modifier.size(12.dp), tint = TerminalColors.NegRed)
                        Spacer(Modifier.width(3.dp))
                        Text("Live", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.NegRed)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(TerminalColors.EvGreenBg)
                        .clickable(onClick = onOpenDerivedMatrix)
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                ) {
                    Text("Derived & Matrix", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (!card.isPropOrNiche) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(TerminalColors.MarginalAmberBg)
                            .clickable(onClick = onLoadProps)
                            .padding(horizontal = 7.dp, vertical = 5.dp)
                    ) {
                        Text("Props", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.MarginalAmber)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(TerminalColors.SharpCyanBg)
                        .clickable(onClick = onOpenAi)
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(12.dp), tint = TerminalColors.SharpCyan)
                        Spacer(Modifier.width(3.dp))
                        Text("AI", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun PolymarketOrderbookCard(
    event: PolymarketEventCard,
    onTapOutcome: (label: String, decimalOdds: Double) -> Unit
) {
    TerminalCard(borderColor = TerminalColors.PolyBlue.copy(alpha = 0.45f)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TerminalBadge("POLYMARKET CLOB · 0% TAX", TerminalColors.PolyBlue, TerminalColors.PolyBlueBg)
            TabularText(
                text = "Liq $${String.format(Locale.US, "%,.0f", event.liquidityUsd)} · Vol $${String.format(Locale.US, "%,.0f", event.volumeUsd)}",
                fontSize = 10.sp,
                color = TerminalColors.TextSecondary
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(event.title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            event.outcomes.take(3).forEach { out ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(TerminalColors.SurfaceElevated)
                        .border(0.8.dp, TerminalColors.Border, RoundedCornerShape(9.dp))
                        .clickable { onTapOutcome(out.label, out.effectiveFillDecimalOdds) }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(out.label, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TabularText(
                        text = "$${String.format(Locale.US, "%.2f", out.effectiveFillPrice)} → ${formatOdds(out.effectiveFillDecimalOdds)}",
                        fontSize = 13.sp,
                        color = TerminalColors.EvGreen
                    )
                    val spreadText = out.spreadPercent?.let { "Spd ${String.format(Locale.US, "%.1f", it)}%" } ?: "CLOB"
                    Text(if (out.vwapPriceFor100Usd != null) "VWAP · $spreadText" else spreadText, fontSize = 9.sp, color = TerminalColors.TextMuted)
                }
            }
        }
    }
}

@Composable
private fun EmptyTerminalFeedCard(
    leagueName: String,
    timeHorizonLabel: String,
    hasOddsApiKey: Boolean,
    onRefresh: () -> Unit,
    onSyncLiveOnly: () -> Unit,
    onOpenTradeTicket: () -> Unit,
    onOpenCalculators: () -> Unit
) {
    TerminalCard(containerColor = TerminalColors.SurfaceElevated) {
        Text("NO MATCHES IN $leagueName ($timeHorizonLabel)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasOddsApiKey) {
                "Tap Refresh to pull $leagueName matches for window '$timeHorizonLabel' + free ESPN live scores & Polymarket VWAP."
            } else {
                "Tap 'Sync ESPN Live (Free)' to view live scores/stats with 0 API key, OR add your free Odds API key in Wallet → API & AI Engine. You can also share any SuperSport/Favbet screenshot directly to BetterPlaceBet!"
            },
            fontSize = 12.sp,
            color = TerminalColors.TextSecondary
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onRefresh,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen)
            ) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Refresh", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            OutlinedButton(onClick = onSyncLiveOnly, modifier = Modifier.weight(1f)) {
                Text("ESPN Live (Free)", fontSize = 12.sp, color = TerminalColors.NegRed)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenTradeTicket, modifier = Modifier.weight(1f)) {
                Text("Trade Ticket", fontSize = 12.sp, color = TerminalColors.SharpCyan)
            }
            OutlinedButton(onClick = onOpenCalculators, modifier = Modifier.weight(1f)) {
                Text("Arb / Parlay", fontSize = 12.sp, color = TerminalColors.MarginalAmber)
            }
        }
    }
}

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.math.CroatianTaxEngine
import com.betterplacebet.domain.math.TopPicksEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.AzuroMarketCard
import com.betterplacebet.domain.model.AzuroSlipLeg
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
import com.betterplacebet.domain.model.TopRecommendedPick
import com.betterplacebet.ui.components.AzuroBetSlipBottomSheet
import com.betterplacebet.ui.components.CalculatorsDialog
import com.betterplacebet.ui.components.DerivedMarketsAndMatrixSheet
import com.betterplacebet.ui.components.EvPercentBadge
import com.betterplacebet.ui.components.LineMovementBadge
import com.betterplacebet.ui.components.LiveMatchCenterSheet
import com.betterplacebet.ui.components.QuotaPill
import com.betterplacebet.ui.components.SectionHeader
import com.betterplacebet.ui.components.SkeletonMatchCard
import com.betterplacebet.ui.components.TabularText
import com.betterplacebet.ui.components.TerminalBadge
import com.betterplacebet.ui.components.TerminalBanner
import com.betterplacebet.ui.components.TerminalCard
import com.betterplacebet.ui.components.TradeTicketBottomSheet
import com.betterplacebet.ui.components.TradeTicketPrefill
import com.betterplacebet.ui.components.VenueChip
import com.betterplacebet.ui.components.WalletConnectBottomSheet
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
    val haptic = LocalHapticFeedback.current
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val quota by viewModel.quotaStatus.collectAsState()
    val wallet by viewModel.walletBalances.collectAsState()
    val walletConn by viewModel.walletConnection.collectAsState()
    val openExposureEur by viewModel.openExposureEur.collectAsState()
    val tiltGuard by viewModel.tiltGuardStatus.collectAsState()
    val matches by viewModel.cachedMatches.collectAsState()
    val polyEvents by viewModel.cachedPolymarket.collectAsState()
    val azuroMarkets by viewModel.azuroMarkets.collectAsState()
    val azuroNotice by viewModel.azuroFeedNotice.collectAsState()
    val liveScoreboard by viewModel.liveScoreboard.collectAsState()
    val activeLiveTape by viewModel.activeLiveTape.collectAsState()

    var activeTicket by remember { mutableStateOf<TradeTicketPrefill?>(null) }
    var showCalculators by remember { mutableStateOf(false) }
    var calcInitialTab by remember { mutableIntStateOf(0) }
    var calcInitialParlayLegs by remember { mutableStateOf<List<ParlayLegInput>?>(null) }
    var derivedMatrixCard by remember { mutableStateOf<MatchOddsCard?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showLeaguePickerSheet by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var showWalletConnectSheet by remember { mutableStateOf(false) }
    var showAzuroSlipSheet by remember { mutableStateOf(false) }
    var expandTop4Picks by remember { mutableStateOf(true) }

    LaunchedEffect(uiState.pendingSharedImageUri) {
        uiState.pendingSharedImageUri?.let { uri ->
            activeTicket = TradeTicketPrefill(
                sport = uiState.selectedSport ?: SportType.FOOTBALL,
                defaultVenue = uiState.previewVenue,
                initialImageUri = uri
            )
            viewModel.consumeSharedSlipUri()
        }
    }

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
                card.sport.displayName.lowercase().contains(q) ||
                card.markets.any { m -> m.outcomes.any { it.name.lowercase().contains(q) } }
            val edgeOk = !uiState.onlyEdgeSignals || card.hasEdgeSignal
            val watchOk = !uiState.onlyWatchlist || card.isPinned
            timeOk && searchOk && edgeOk && watchOk
        }
    }

    // Top 4 Recommended Bets ranked quantitatively from active feed
    val top4Picks = remember(filteredMatches, settings) {
        TopPicksEngine.selectTop4Picks(filteredMatches, settings, maxCount = 4)
    }

    val filteredPoly = remember(polyEvents, uiState.selectedSport, uiState.sourceFilter, uiState.searchQuery) {
        val q = uiState.searchQuery.trim().lowercase()
        val sp = uiState.selectedSport
        if (q.isNotBlank()) {
            polyEvents.filter { it.title.lowercase().contains(q) || it.question.lowercase().contains(q) }
        } else if (sp == null || uiState.sourceFilter == SourceFilter.POLYMARKET) {
            polyEvents
        } else {
            polyEvents.filter { it.sportGuess == sp }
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

    val standaloneLiveGames = remember(liveScoreboard, uiState.timeHorizon, uiState.searchQuery) {
        if (uiState.timeHorizon != TimeHorizonFilter.LIVE) emptyList()
        else {
            val q = uiState.searchQuery.trim().lowercase()
            liveScoreboard.filter { lv ->
                (lv.isLive || !lv.isFinished) &&
                    (q.isBlank() || lv.homeTeam.lowercase().contains(q) || lv.awayTeam.lowercase().contains(q) || lv.leagueLabel.lowercase().contains(q))
            }
        }
    }

    val selectedSport = uiState.selectedSport
    val activeLeagueFull = if (selectedSport == null) {
        "Svi sportovi"
    } else {
        val activeKey = settings.activeLeagueKeyFor(selectedSport)
        selectedSport.leagues.firstOrNull { it.apiKey == activeKey }?.displayName ?: selectedSport.displayName
    }
    val selectorPillLabel = when (selectedSport) {
        null -> "Svi sportovi"
        else -> {
            val activeKey = settings.activeLeagueKeyFor(selectedSport)
            val short = selectedSport.leagues.firstOrNull { it.apiKey == activeKey }?.shortLabel ?: selectedSport.shortCode
            "${selectedSport.displayName} · $short"
        }
    }

    val selectedLegIds = remember(uiState.azuroSlipLegs) { uiState.azuroSlipLegs.map { it.id }.toSet() }
    val slipCombinedOdds = uiState.azuroSlipQuote?.combinedOdds
        ?: uiState.azuroSlipLegs.fold(1.0) { acc, l -> acc * l.decimalOdds }

    Scaffold(
        containerColor = TerminalColors.Bg,
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (uiState.azuroSlipLegs.isNotEmpty()) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showAzuroSlipSheet = true
                        },
                        containerColor = TerminalColors.SharpCyan,
                        contentColor = Color(0xFF031520),
                        icon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = "Azuro Listić", modifier = Modifier.size(18.dp)) },
                        text = {
                            Text(
                                "Azuro Listić (${uiState.azuroSlipLegs.size}) · ${formatOdds(slipCombinedOdds)}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                        }
                    )
                }
                ExtendedFloatingActionButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        activeTicket = TradeTicketPrefill(
                            sport = uiState.selectedSport ?: SportType.FOOTBALL,
                            defaultVenue = uiState.previewVenue
                        )
                    },
                    containerColor = TerminalColors.EvGreen,
                    contentColor = Color(0xFF031910),
                    icon = { Icon(Icons.Default.CameraAlt, contentDescription = "Scan Slip", modifier = Modifier.size(18.dp)) },
                    text = { Text("Scan / Check", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp) }
                )
            }
        }
    ) { innerPad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPad.calculateBottomPadding())
        ) {
            // ROW 1: Minimalist Header + Live Wallet Connect Chip + Icons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalColors.Surface)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        text = "BetterPlaceBet",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        color = TerminalColors.TextPrimary
                    )
                    QuotaPill(quota)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    // 1-Tap MetaMask / Phantom Connect Chip
                    val anyWalletConnected = walletConn.metaMaskConnected || walletConn.phantomConnected
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (anyWalletConnected) TerminalColors.EvGreenBg else TerminalColors.SurfaceElevated)
                            .border(
                                0.75.dp,
                                if (anyWalletConnected) TerminalColors.EvGreen.copy(alpha = 0.65f) else TerminalColors.Border,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { showWalletConnectSheet = true }
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.AccountBalanceWallet,
                            contentDescription = "Connect Wallet",
                            tint = if (anyWalletConnected) TerminalColors.EvGreenBright else TerminalColors.MarginalAmber,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = when {
                                walletConn.metaMaskConnected -> "MM"
                                walletConn.phantomConnected -> "PH"
                                else -> "Connect"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (anyWalletConnected) TerminalColors.EvGreenBright else TerminalColors.TextPrimary
                        )
                    }

                    IconButton(onClick = { showSearchBar = !showSearchBar }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "Search",
                            tint = if (showSearchBar || uiState.searchQuery.isNotBlank()) TerminalColors.SharpCyan else TerminalColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = { calcInitialTab = 0; calcInitialParlayLegs = null; showCalculators = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Calculate, contentDescription = "Calculators", tint = TerminalColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { showFilterSheet = true }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "Filters & Devig",
                            tint = if (uiState.onlyEdgeSignals) TerminalColors.EvGreen else TerminalColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.refreshCurrentView()
                        },
                        enabled = !uiState.isRefreshing,
                        modifier = Modifier.size(32.dp)
                    ) {
                        if (uiState.isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TerminalColors.EvGreen)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TerminalColors.EvGreen, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }

            // ROW 2: Unified Control Strip (Sport/League Dropdown + Time Bar + Watchlist Star)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalColors.Surface)
                    .padding(start = 14.dp, end = 14.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(TerminalColors.SurfaceElevated)
                        .border(0.8.dp, TerminalColors.SharpCyan.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                        .clickable { showLeaguePickerSheet = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectorPillLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TerminalColors.TextPrimary,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(15.dp), tint = TerminalColors.SharpCyan)
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        TimeHorizonFilter.LIVE,
                        TimeHorizonFilter.HOURS_24,
                        TimeHorizonFilter.DAYS_3,
                        TimeHorizonFilter.DAYS_7,
                        TimeHorizonFilter.ALL
                    ).forEach { tf ->
                        val sel = uiState.timeHorizon == tf
                        val isLive = tf == TimeHorizonFilter.LIVE
                        val fg = when {
                            sel && isLive -> TerminalColors.NegRed
                            sel -> TerminalColors.SharpCyan
                            else -> TerminalColors.TextSecondary
                        }
                        val bg = when {
                            sel && isLive -> TerminalColors.NegRedBg
                            sel -> TerminalColors.SharpCyanBg
                            else -> Color.Transparent
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(bg)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.selectTimeHorizon(tf)
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (isLive) "● LIVE" else tf.label,
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = fg
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (uiState.onlyWatchlist) TerminalColors.MarginalAmberBg else TerminalColors.SurfaceElevated)
                        .border(0.75.dp, if (uiState.onlyWatchlist) TerminalColors.MarginalAmber else TerminalColors.Border, RoundedCornerShape(8.dp))
                        .clickable { viewModel.toggleOnlyWatchlist() }
                        .padding(6.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.onlyWatchlist) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Watchlist Filter",
                        tint = if (uiState.onlyWatchlist) TerminalColors.MarginalAmber else TerminalColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Compact Venue Strip (1-Tap access to All / Sharp / Polymarket / Azuro Ponuda!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalColors.Surface)
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SourceFilter.entries.forEach { sf ->
                    val sel = uiState.sourceFilter == sf
                    val isAzuro = sf == SourceFilter.AZURO
                    val accent = when {
                        sel && isAzuro -> TerminalColors.EvGreenBright
                        sel -> TerminalColors.SharpCyan
                        else -> TerminalColors.TextSecondary
                    }
                    val bg = when {
                        sel && isAzuro -> TerminalColors.EvGreenBg
                        sel -> TerminalColors.SharpCyanBg
                        else -> TerminalColors.SurfaceElevated
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(bg)
                            .border(0.7.dp, if (sel) accent.copy(alpha = 0.65f) else TerminalColors.BorderSubtle, RoundedCornerShape(7.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.selectSourceFilter(sf)
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isAzuro) "⚡ Azuro Ponuda" else sf.label,
                            fontSize = 10.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = accent
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.6.dp, color = TerminalColors.Divider)

            // Expandable Search Input
            if (showSearchBar || uiState.sourceFilter == SourceFilter.POLYMARKET) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Pretraži tim, ligu, igrača, Azuro ili Polymarket...", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, null, modifier = Modifier.size(17.dp), tint = TerminalColors.TextSecondary) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotBlank()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Close, null, modifier = Modifier.size(15.dp))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            uiState.errorBanner?.let { err ->
                TerminalBanner(err, isError = true, onDismiss = viewModel::dismissBanners, modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp))
            }
            uiState.statusBanner?.let { msg ->
                TerminalBanner(msg, isError = false, onDismiss = viewModel::dismissBanners, modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp))
            }

            // Main Feed
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // TOP 4 PREPORUČENA PARA — Directly below filters on the Main Screen!
                if (top4Picks.isNotEmpty()) {
                    item(key = "top4_picks_section") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandTop4Picks = !expandTop4Picks },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.LocalFireDepartment, null, tint = TerminalColors.EvGreenBright, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "TOP ${top4Picks.size} PREPORUČENA PARA",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.7.sp,
                                        color = TerminalColors.EvGreenBright
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = if (expandTop4Picks) "Sakrij" else "Prikaži",
                                        fontSize = 10.sp,
                                        color = TerminalColors.TextSecondary
                                    )
                                    Icon(
                                        if (expandTop4Picks) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        null,
                                        tint = TerminalColors.TextSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            if (expandTop4Picks) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    contentPadding = PaddingValues(end = 4.dp)
                                ) {
                                    items(top4Picks, key = { "top_${it.eventId}" }) { pick ->
                                        val pickLegId = "top_${pick.eventId}_${pick.recommendedSelection}"
                                        val isInSlip = pickLegId in selectedLegIds
                                        TopPickCard(
                                            pick = pick,
                                            isInAzuroSlip = isInSlip,
                                            onOpenTradeTicket = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                activeTicket = TradeTicketPrefill(
                                                    matchName = pick.matchTitle,
                                                    sport = pick.sport,
                                                    market = pick.marketLabel,
                                                    selection = pick.recommendedSelection,
                                                    sharpFairOdds = pick.fairDecimalOdds,
                                                    suggestedOfferedOdds = pick.referenceOdds,
                                                    defaultVenue = uiState.previewVenue,
                                                    consensusConfidence = pick.confidencePercent / 100.0
                                                )
                                            },
                                            onToggleAzuroSlip = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.toggleAzuroSlipLeg(
                                                    AzuroSlipLeg(
                                                        id = pickLegId,
                                                        gameId = pick.eventId,
                                                        conditionId = "bridge_${pick.eventId}",
                                                        outcomeId = pick.recommendedSelection,
                                                        matchTitle = pick.matchTitle,
                                                        sport = pick.sport,
                                                        marketLabel = pick.marketLabel,
                                                        selectionLabel = pick.recommendedSelection,
                                                        decimalOdds = pick.referenceOdds,
                                                        sharpFairOdds = pick.fairDecimalOdds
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

                // Shimmer skeleton when loading into an empty feed
                if (uiState.isRefreshing && filteredMatches.isEmpty() && filteredPoly.isEmpty() && filteredAzuro.isEmpty()) {
                    items(3) { SkeletonMatchCard() }
                }

                val showSharp = uiState.sourceFilter != SourceFilter.POLYMARKET && uiState.sourceFilter != SourceFilter.AZURO
                val showPoly = uiState.sourceFilter == SourceFilter.ALL || uiState.sourceFilter == SourceFilter.POLYMARKET
                val showAzuro = uiState.sourceFilter == SourceFilter.AZURO ||
                    (uiState.sourceFilter == SourceFilter.ALL && filteredAzuro.isNotEmpty())

                // AZURO PONUDA BETOVA (Interactive Bet Slip Selection + MetaMask/Phantom Ready)
                if (showAzuro) {
                    item(key = "azuro_section_header") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "⚡ AZURO POLYGON PONUDA (${filteredAzuro.size}) · 0% POREZ",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp,
                                color = TerminalColors.EvGreen
                            )
                            Text(
                                text = if (uiState.azuroSlipLegs.isNotEmpty()) "Listić (${uiState.azuroSlipLegs.size}) →" else "Osvježi Azuro",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TerminalColors.SharpCyan,
                                modifier = Modifier.clickable {
                                    if (uiState.azuroSlipLegs.isNotEmpty()) showAzuroSlipSheet = true
                                    else viewModel.refreshAzuroOnly()
                                }
                            )
                        }
                    }
                    if (!azuroNotice.isNullOrBlank() && uiState.sourceFilter == SourceFilter.AZURO) {
                        item(key = "azuro_notice") {
                            TerminalCard(containerColor = TerminalColors.SurfaceElevated, borderColor = TerminalColors.MarginalAmber.copy(alpha = 0.5f)) {
                                Text(azuroNotice!!, fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { showWalletConnectSheet = true }, modifier = Modifier.weight(1f)) {
                                        Text("Connect MetaMask / Phantom", fontSize = 11.sp, color = TerminalColors.EvGreen)
                                    }
                                    OutlinedButton(onClick = { viewModel.refreshAzuroOnly() }, modifier = Modifier.weight(1f)) {
                                        Text("Pokušaj ponovo", fontSize = 11.sp, color = TerminalColors.SharpCyan)
                                    }
                                }
                            }
                        }
                    }
                    items(filteredAzuro, key = { "azuro_${it.gameId}" }) { game ->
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

                // Free ESPN Live Scoreboard Cards
                if (uiState.timeHorizon == TimeHorizonFilter.LIVE && standaloneLiveGames.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("● LIVE NOW · ESPN (${standaloneLiveGames.size})", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp, color = TerminalColors.NegRed)
                            Text(
                                "Sync Free",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TerminalColors.SharpCyan,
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
                                    sport = uiState.selectedSport ?: SportType.FOOTBALL,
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
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${activeLeagueFull.uppercase(Locale.US)} · ${filteredMatches.size} MARKETS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = TerminalColors.TextSecondary
                            )
                            Text(
                                text = "${settings.devigMethod.label} · ${uiState.previewVenue.shortCode}",
                                fontSize = 10.sp,
                                color = TerminalColors.TextMuted
                            )
                        }
                    }
                    items(filteredMatches, key = { it.eventId }) { card ->
                        InstitutionalOrderbookCard(
                            card = card,
                            showSportTag = uiState.selectedSport == null,
                            previewVenue = uiState.previewVenue,
                            settings = settings,
                            onTogglePin = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleWatchlistPin(card)
                            },
                            onOpenLiveCenter = { viewModel.openLiveMatchCenter(card) },
                            onOpenDerivedMatrix = { derivedMatrixCard = card },
                            onTapOutcomeTile = { marketLabel, outcomeName, fairOdds, suggestedOdds, conf ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                            text = "POLYMARKET CLOB · ${filteredPoly.size} MARKETS (VWAP)",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = TerminalColors.TextSecondary
                        )
                    }
                    items(filteredPoly, key = { "poly_${it.id}" }) { poly ->
                        PolymarketOrderbookCard(
                            event = poly,
                            onTapOutcome = { label, odds ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeTicket = TradeTicketPrefill(
                                    matchName = poly.title,
                                    sport = poly.sportGuess ?: uiState.selectedSport ?: SportType.FOOTBALL,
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

                if (!uiState.isRefreshing &&
                    (!showSharp || filteredMatches.isEmpty()) &&
                    (!showPoly || filteredPoly.isEmpty()) &&
                    (!showAzuro || filteredAzuro.isEmpty()) &&
                    standaloneLiveGames.isEmpty()
                ) {
                    item {
                        EmptyTerminalFeedCard(
                            leagueName = activeLeagueFull,
                            timeHorizonLabel = uiState.timeHorizon.label,
                            hasOddsApiKey = settings.oddsApiKey.isNotBlank(),
                            onRefresh = { viewModel.refreshCurrentView() },
                            onSyncLiveOnly = viewModel::refreshLiveScoresOnly,
                            onOpenTradeTicket = {
                                activeTicket = TradeTicketPrefill(
                                    sport = uiState.selectedSport ?: SportType.FOOTBALL,
                                    defaultVenue = uiState.previewVenue
                                )
                            },
                            onOpenCalculators = { calcInitialTab = 0; showCalculators = true }
                        )
                    }
                }
            }
        }
    }

    // Quota Guard Confirmation Dialog for "Svi sportovi" Refresh
    if (uiState.showAllSportsQuotaConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissAllSportsQuotaDialog,
            containerColor = TerminalColors.Surface,
            title = { Text("Svi sportovi · Quota Guard", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Odabrao si 'Svi sportovi'. Osvježavanje svih 5 sportova na The Odds API troši 5 zahtjeva iz mjesečne kvote (preostalo: ${quota.remaining ?: "?"}/500). Besplatni izvori (ESPN Live, Polymarket i Azuro) troše 0 zahtjeva.",
                    fontSize = 12.sp,
                    color = TerminalColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.refreshCurrentView(allSportsMode = "ALL_5") },
                    colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF031910))
                ) {
                    Text("Osvježi svih 5 (5 req)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { viewModel.refreshCurrentView(allSportsMode = "FREE_ONLY") }) {
                        Text("Samo besplatno (0 req)", fontSize = 11.sp, color = TerminalColors.SharpCyan)
                    }
                    TextButton(onClick = viewModel::dismissAllSportsQuotaDialog) {
                        Text("Odustani", fontSize = 11.sp, color = TerminalColors.TextMuted)
                    }
                }
            }
        )
    }

    // Unified Sport, League & Source Picker Bottom Sheet (Includes "Svi sportovi"!)
    if (showLeaguePickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLeaguePickerSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
                SectionHeader("ODABERI SPORT & LIGU", "Odaberi 'Svi sportovi' za kombinirani pregled ili jednu ligu za maksimalnu štednju kvote")

                // Prominent "Svi sportovi" Option!
                FilterChip(
                    selected = uiState.selectedSport == null,
                    onClick = {
                        viewModel.selectSport(null)
                        showLeaguePickerSheet = false
                    },
                    label = {
                        Text(
                            "🌐 Svi sportovi (Nogomet · NBA · NHL · NFL · Tenis)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )

                Text("Izvor ponude", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SourceFilter.entries.forEach { sf ->
                        FilterChip(
                            selected = uiState.sourceFilter == sf,
                            onClick = { viewModel.selectSourceFilter(sf) },
                            label = { Text(sf.label, fontSize = 11.sp) }
                        )
                    }
                }

                SportType.entries.forEach { sport ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(sport.displayName.uppercase(Locale.US), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            sport.leagues.forEach { lg ->
                                val isSel = uiState.selectedSport == sport &&
                                    settings.activeLeagueKeyFor(sport) == lg.apiKey &&
                                    uiState.sourceFilter != SourceFilter.POLYMARKET
                                FilterChip(
                                    selected = isSel,
                                    onClick = {
                                        if (uiState.sourceFilter == SourceFilter.POLYMARKET) viewModel.selectSourceFilter(SourceFilter.ALL)
                                        viewModel.selectSport(sport)
                                        viewModel.selectLeagueForSport(sport, lg.apiKey)
                                        showLeaguePickerSheet = false
                                    },
                                    label = { Text(lg.displayName, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showWalletConnectSheet) {
        WalletConnectBottomSheet(
            connectionState = walletConn,
            walletBalances = wallet,
            azuroFrontendUrl = settings.azuroFrontendUrl,
            onBuildPhantomConnectUrl = viewModel::buildPhantomConnectUrl,
            onConnectMetaMaskAddress = viewModel::connectMetaMaskAddress,
            onConnectPhantomManual = viewModel::connectPhantomAddressManual,
            onDisconnectMetaMask = viewModel::disconnectMetaMask,
            onDisconnectPhantom = viewModel::disconnectPhantom,
            onDismiss = { showWalletConnectSheet = false }
        )
    }

    if (showAzuroSlipSheet) {
        AzuroBetSlipBottomSheet(
            legs = uiState.azuroSlipLegs,
            quote = uiState.azuroSlipQuote,
            isQuoting = uiState.isQuotingAzuroSlip,
            walletConnection = walletConn,
            walletBalances = wallet,
            azuroFrontendUrl = settings.azuroFrontendUrl,
            onRemoveLeg = viewModel::removeAzuroSlipLeg,
            onClearSlip = viewModel::clearAzuroSlip,
            onOpenWalletConnect = {
                showAzuroSlipSheet = false
                showWalletConnectSheet = true
            },
            onLogSlipToTracker = viewModel::logAzuroSlipToTracker,
            onDismiss = { showAzuroSlipSheet = false }
        )
    }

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
                SectionHeader("FILTERS, DEVIGGING & THRESHOLD", "Instant 0-API recalculation from Room cache")

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Only +EV / Steam / Arb Signals", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Hide efficient markets without detected edge", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    }
                    Switch(checked = uiState.onlyEdgeSignals, onCheckedChange = { viewModel.toggleOnlyEdgeSignals() })
                }

                Text("Market Depth", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MarketFilter.entries.forEach { mf ->
                        FilterChip(selected = uiState.marketFilter == mf, onClick = { viewModel.selectMarketFilter(mf) }, label = { Text(mf.label, fontSize = 11.sp) })
                    }
                }

                Text("Devigging Engine", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DevigMethod.entries.forEach { m ->
                        FilterChip(selected = settings.devigMethod == m, onClick = { viewModel.setDevigMethod(m) }, label = { Text(m.label, fontSize = 11.sp) })
                    }
                }
                Text(settings.devigMethod.shortDescription, fontSize = 11.sp, color = TerminalColors.TextMuted)

                Text("+EV Threshold Venue (HR Tax / MT Aware)", fontSize = 11.sp, color = TerminalColors.TextSecondary)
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
private fun TopPickCard(
    pick: TopRecommendedPick,
    isInAzuroSlip: Boolean,
    onOpenTradeTicket: () -> Unit,
    onToggleAzuroSlip: () -> Unit
) {
    val badgeColors = when (pick.badgeType) {
        "ARB", "EV" -> TerminalColors.EvGreenBright to TerminalColors.EvGreenBg
        "STEAM" -> TerminalColors.SteamPurple to TerminalColors.SteamPurpleBg
        else -> TerminalColors.SharpCyan to TerminalColors.SharpCyanBg
    }

    Column(
        modifier = Modifier
            .width(292.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (pick.badgeType == "ARB" || pick.badgeType == "EV") TerminalColors.HeroGlowTop else TerminalColors.HeroGlowCyan,
                        TerminalColors.Surface
                    )
                )
            )
            .border(0.85.dp, badgeColors.first.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("#${pick.rank}", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = badgeColors.first)
                Text(pick.sport.shortCode, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
                Text("·", color = TerminalColors.TextMuted)
                Text(pick.leagueName, fontSize = 10.sp, color = TerminalColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TerminalBadge(pick.badgeLabel, badgeColors.first, badgeColors.second)
        }

        Spacer(Modifier.height(5.dp))
        Text(
            text = pick.matchTitle,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = TerminalColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "TIP: ${pick.recommendedSelection}",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TerminalColors.EvGreenBright,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TabularText(
                text = "Fair ${formatOdds(pick.fairDecimalOdds)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = TerminalColors.SharpCyan
            )
        }

        Spacer(Modifier.height(5.dp))
        Text(
            text = pick.reasonHr,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = TerminalColors.TextSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = onOpenTradeTicket,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text("EV / Kelly", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
            }
            Button(
                onClick = onToggleAzuroSlip,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isInAzuroSlip) TerminalColors.SharpCyan else TerminalColors.EvGreen,
                    contentColor = Color(0xFF031910)
                )
            ) {
                Icon(if (isInAzuroSlip) Icons.Default.Check else Icons.Default.Add, null, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text(if (isInAzuroSlip) "Na listiću" else "Azuro listić", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun AzuroOfferCard(
    game: AzuroMarketCard,
    selectedLegIds: Set<String>,
    onToggleOutcome: (com.betterplacebet.domain.model.AzuroOutcome) -> Unit
) {
    val kickoffStr = remember(game.startsAtEpochMs) {
        SimpleDateFormat("dd MMM · HH:mm", Locale.US).format(Date(game.startsAtEpochMs))
    }

    TerminalCard(
        borderColor = if (game.isLiveAzuroFeed) TerminalColors.EvGreen.copy(alpha = 0.55f) else TerminalColors.Border
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (game.isLiveAzuroFeed) "⚡ AZURO LIVE" else "⚡ BOOKMAKER.XYZ",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TerminalColors.EvGreen
                )
                Text("·", color = TerminalColors.TextMuted)
                Text(game.league, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(kickoffStr, fontSize = 10.sp, color = TerminalColors.TextMuted)
        }
        Spacer(Modifier.height(4.dp))
        Text(game.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
        Text(game.sourceNote, fontSize = 10.sp, color = TerminalColors.TextMuted)
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            game.outcomes.take(3).forEach { out ->
                val legId = "${game.gameId}_${out.conditionId}_${out.outcomeId}"
                val isSelected = legId in selectedLegIds
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) TerminalColors.EvGreenBg else TerminalColors.SurfaceElevated)
                        .border(
                            if (isSelected) 1.2.dp else 0.8.dp,
                            if (isSelected) TerminalColors.EvGreenBright else TerminalColors.BorderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onToggleOutcome(out) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        out.label,
                        fontSize = 10.sp,
                        color = if (isSelected) TerminalColors.EvGreenBright else TerminalColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    TabularText(
                        text = formatOdds(out.decimalOdds),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isSelected) TerminalColors.EvGreenBright else TerminalColors.TextPrimary
                    )
                    Text(
                        text = if (isSelected) "✓ Na listiću" else "+ Listić",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) TerminalColors.EvGreenBright else TerminalColors.SharpCyan
                    )
                }
            }
        }
    }
}

@Composable
private fun InstitutionalOrderbookCard(
    card: MatchOddsCard,
    showSportTag: Boolean,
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
    val liveInfo = card.liveInfo
    val isLive = liveInfo?.isLive == true

    TerminalCard(
        borderColor = when {
            isLive -> TerminalColors.NegRed.copy(alpha = 0.55f)
            (card.polymarketArbPercent ?: 0.0) > 0.0 -> TerminalColors.EvGreen.copy(alpha = 0.7f)
            else -> TerminalColors.Border
        }
    ) {
        // Calm, High-Contrast Header
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (showSportTag) {
                    Text(card.sport.shortCode, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.SharpCyan)
                }
                if (liveInfo != null && liveInfo.isLive) {
                    Text("● ${liveInfo.statusClock}", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.NegRed)
                } else {
                    Text(kickoffStr, fontSize = 11.sp, color = TerminalColors.TextSecondary)
                }
                Text("·", color = TerminalColors.TextMuted)
                Text(
                    text = "${card.sharpSourceName} $confidencePct%",
                    fontSize = 10.sp,
                    color = TerminalColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePin, modifier = Modifier.size(24.dp)) {
                Icon(
                    imageVector = if (card.isPinned) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Pin to Watchlist",
                    tint = if (card.isPinned) TerminalColors.MarginalAmber else TerminalColors.TextMuted,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        Spacer(Modifier.height(3.dp))

        // Match Title + Live Score inline
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = card.matchTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                color = TerminalColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            if (liveInfo != null && liveInfo.isLive) {
                TabularText(
                    text = "${liveInfo.homeScore} - ${liveInfo.awayScore}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TerminalColors.EvGreenBright
                )
            }
        }

        card.polymarketArbPercent?.let { arb ->
            Spacer(Modifier.height(5.dp))
            TerminalBadge("ARB +${String.format(Locale.US, "%.2f", arb)}% · POLYMARKET vs SHARP", TerminalColors.EvGreenBright, TerminalColors.EvGreenBg)
        }

        Spacer(Modifier.height(9.dp))

        // Tactile Orderbook Price Tiles
        card.markets.take(2).forEachIndexed { idx, market ->
            if (idx > 0) Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(market.marketLabel, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.TextMuted)
                Text("Vig ${String.format(Locale.US, "%.1f", market.overroundPercent)}%", fontSize = 10.sp, color = TerminalColors.TextMuted)
            }
            Spacer(Modifier.height(5.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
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
                    val hasSoftEdge = (out.bestSoftOdds ?: 0.0) > out.fairDecimalOdds * 1.015
                    val tileBorder = when {
                        out.isSteamMove -> TerminalColors.SteamPurple.copy(alpha = 0.85f)
                        hasSoftEdge -> TerminalColors.EvGreen.copy(alpha = 0.75f)
                        else -> TerminalColors.BorderSubtle
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(TerminalColors.SurfaceHighlight.copy(alpha = 0.55f), TerminalColors.SurfaceElevated)
                                )
                            )
                            .border(0.85.dp, tileBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                onTapOutcomeTile(
                                    market.marketLabel,
                                    out.name,
                                    out.fairDecimalOdds,
                                    out.bestSoftOdds ?: out.polymarketDecimalOdds,
                                    out.consensusConfidence
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(out.name, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        TabularText(
                            text = "${formatOdds(out.fairDecimalOdds)}$moveArrow",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (out.isSteamMove) TerminalColors.SteamPurple else TerminalColors.TextPrimary
                        )
                        Spacer(Modifier.height(1.dp))
                        TabularText(
                            text = "${previewVenue.shortCode} ≥ ${formatOdds(minEvRawOdds)}",
                            fontSize = 10.sp,
                            color = TerminalColors.EvGreen
                        )
                    }
                }
            }

            // Signal-only pill row
            val signals = market.outcomes.filter {
                it.isSteamMove ||
                    (it.bestSoftOdds != null && (it.fairProbability * it.bestSoftOdds - 1.0) > 0.015) ||
                    it.polymarketPrice != null
            }
            if (signals.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    signals.forEach { out ->
                        if (out.isSteamMove && out.previousSharpOdds != null) {
                            LineMovementBadge(out.sharpBookmaker, out.previousSharpOdds, out.sharpRawOdds, true)
                        }
                        out.bestSoftOdds?.let { soft ->
                            val ev = (out.fairProbability * soft - 1.0) * 100.0
                            if (ev > 1.5) EvPercentBadge(ev)
                        }
                        out.polymarketPrice?.let { p ->
                            TerminalBadge("POLY $${String.format(Locale.US, "%.2f", p)}", TerminalColors.PolyBlue, TerminalColors.PolyBlueBg)
                        }
                    }
                }
            }
        }

        // Clean Ghost Action Strip
        HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 6.dp), thickness = 0.6.dp, color = TerminalColors.Divider)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GhostActionItem(
                label = "Live",
                color = if (isLive) TerminalColors.NegRed else TerminalColors.TextSecondary,
                icon = Icons.Default.LiveTv,
                onClick = onOpenLiveCenter
            )
            GhostActionItem(
                label = "Derived & Matrix",
                color = TerminalColors.TextSecondary,
                onClick = onOpenDerivedMatrix
            )
            if (!card.isPropOrNiche) {
                GhostActionItem(
                    label = "Props",
                    color = TerminalColors.TextSecondary,
                    onClick = onLoadProps
                )
            }
            GhostActionItem(
                label = "AI Analyst",
                color = TerminalColors.SharpCyan,
                icon = Icons.Default.AutoAwesome,
                onClick = onOpenAi
            )
        }
    }
}

@Composable
private fun GhostActionItem(
    label: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(13.dp), tint = color)
        }
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun EspnLiveQuickCard(
    liveInfo: LiveMatchInfo,
    onOpenCenter: () -> Unit
) {
    TerminalCard(borderColor = if (liveInfo.isLive) TerminalColors.NegRed.copy(alpha = 0.55f) else TerminalColors.Border) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (liveInfo.isLive) "● LIVE ${liveInfo.statusClock}" else liveInfo.statusClock,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (liveInfo.isLive) TerminalColors.NegRed else TerminalColors.TextSecondary
                    )
                    Text(liveInfo.leagueLabel, fontSize = 10.sp, color = TerminalColors.TextMuted)
                }
                Spacer(Modifier.height(3.dp))
                Text("${liveInfo.homeTeam} vs ${liveInfo.awayTeam}", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                TabularText(
                    text = "${liveInfo.homeScore} - ${liveInfo.awayScore}",
                    fontSize = 18.sp,
                    color = if (liveInfo.isLive) TerminalColors.EvGreenBright else TerminalColors.TextPrimary
                )
                Text("Match Center →", fontSize = 10.sp, color = TerminalColors.SharpCyan)
            }
        }
    }
}

@Composable
private fun PolymarketOrderbookCard(
    event: PolymarketEventCard,
    onTapOutcome: (label: String, decimalOdds: Double) -> Unit
) {
    TerminalCard(borderColor = TerminalColors.Border) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("POLYMARKET CLOB · 0% TAX", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.PolyBlue)
            TabularText(
                text = "Liq $${String.format(Locale.US, "%,.0f", event.liquidityUsd)}",
                fontSize = 10.sp,
                color = TerminalColors.TextMuted
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(event.title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            event.outcomes.take(3).forEach { out ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TerminalColors.SurfaceElevated)
                        .border(0.8.dp, TerminalColors.BorderSubtle, RoundedCornerShape(10.dp))
                        .clickable { onTapOutcome(out.label, out.effectiveFillDecimalOdds) }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(out.label, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TabularText("$${String.format(Locale.US, "%.2f", out.effectiveFillPrice)} → ${formatOdds(out.effectiveFillDecimalOdds)}", fontSize = 13.sp, color = TerminalColors.EvGreen)
                    val spd = out.spreadPercent?.let { "Spd ${String.format(Locale.US, "%.1f", it)}%" } ?: "CLOB"
                    Text(if (out.vwapPriceFor100Usd != null) "VWAP · $spd" else spd, fontSize = 9.sp, color = TerminalColors.TextMuted)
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
    TerminalCard(containerColor = TerminalColors.SurfaceElevated, borderColor = TerminalColors.BorderSubtle) {
        Text("$leagueName · $timeHorizonLabel", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
        Spacer(Modifier.height(5.dp))
        Text(
            text = if (hasOddsApiKey) {
                "Quota Guard aktivan — klikni Refresh za dohvat $leagueName kvota + besplatni ESPN Live, Polymarket i Azuro."
            } else {
                "Klikni Refresh za besplatne Polymarket, Azuro i ESPN Live izvore ili unesi Odds API ključ u Walletu."
            },
            fontSize = 12.sp,
            color = TerminalColors.TextSecondary
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onRefresh,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF031910))
            ) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Refresh", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            OutlinedButton(onClick = onSyncLiveOnly, modifier = Modifier.weight(1f)) {
                Text("ESPN Live", fontSize = 12.sp, color = TerminalColors.NegRed)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenTradeTicket, modifier = Modifier.weight(1f)) {
                Text("Trade Ticket", fontSize = 12.sp, color = TerminalColors.SharpCyan)
            }
            OutlinedButton(onClick = onOpenCalculators, modifier = Modifier.weight(1f)) {
                Text("Calculators", fontSize = 12.sp, color = TerminalColors.TextPrimary)
            }
        }
    }
}

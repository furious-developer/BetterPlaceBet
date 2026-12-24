package com.betterplacebet.ui.screens.scanner

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.repository.AiRepository
import com.betterplacebet.data.repository.BetRepository
import com.betterplacebet.data.repository.ScannerRepository
import com.betterplacebet.domain.math.CroatianTaxEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.LiveTapePoint
import com.betterplacebet.domain.model.MarketFilter
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.PolymarketEventCard
import com.betterplacebet.domain.model.QuotaStatus
import com.betterplacebet.domain.model.SlipOcrResult
import com.betterplacebet.domain.model.SourceFilter
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.TiltGuardStatus
import com.betterplacebet.domain.model.TimeHorizonFilter
import com.betterplacebet.domain.model.WalletBalances
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

data class ScannerUiState(
    val selectedSport: SportType = SportType.FOOTBALL,
    val timeHorizon: TimeHorizonFilter = TimeHorizonFilter.HOURS_24,
    val marketFilter: MarketFilter = MarketFilter.MAIN_LINES,
    val sourceFilter: SourceFilter = SourceFilter.ALL,
    val previewVenue: BookmakerVenue = BookmakerVenue.SUPERSPORT,
    val searchQuery: String = "",
    val onlyEdgeSignals: Boolean = false,
    val onlyWatchlist: Boolean = false,
    val includeAllPolymarketCategories: Boolean = false,
    val isRefreshing: Boolean = false,
    val isRefreshingLiveScores: Boolean = false,
    val isScanningOcr: Boolean = false,
    val pendingSharedImageUri: Uri? = null,
    val ocrResult: SlipOcrResult? = null,
    val ocrError: String? = null,
    val activeLiveCenterCard: MatchOddsCard? = null,
    val activeLiveCenterDetail: LiveMatchInfo? = null,
    val isLoadingLiveCenter: Boolean = false,
    val statusBanner: String? = null,
    val errorBanner: String? = null
)

class ScannerViewModel(
    private val scannerRepository: ScannerRepository,
    private val betRepository: BetRepository,
    private val aiRepository: AiRepository,
    private val prefs: SecurePreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    val settings: StateFlow<AppSettings> = prefs.settings
    val quotaStatus: StateFlow<QuotaStatus> = prefs.quotaStatus
    val walletBalances: StateFlow<WalletBalances> = prefs.walletBalances
    val liveScoreboard: StateFlow<List<LiveMatchInfo>> = scannerRepository.liveScores
    val azuroMarkets = scannerRepository.azuroMarkets

    val openExposureEur: StateFlow<Double> = betRepository.observePortfolioSummary()
        .map { it.openExposureEur }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0.0)

    val tiltGuardStatus: StateFlow<TiltGuardStatus> = betRepository.observePortfolioSummary()
        .map { it.tiltGuard }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TiltGuardStatus())

    @OptIn(ExperimentalCoroutinesApi::class)
    val cachedMatches: StateFlow<List<MatchOddsCard>> = combine(
        _uiState,
        prefs.settings
    ) { state, _ -> state.selectedSport to state.marketFilter }
        .flatMapLatest { (sport, marketFilter) ->
            scannerRepository.observeCachedMatches(sport, marketFilter)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeLiveTape: StateFlow<List<LiveTapePoint>> = _uiState
        .map { it.activeLiveCenterCard?.eventId }
        .flatMapLatest { eventId ->
            if (eventId != null) scannerRepository.observeLiveTape(eventId) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cachedPolymarket: StateFlow<List<PolymarketEventCard>> =
        scannerRepository.observeCachedPolymarket()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectSport(sport: SportType) {
        _uiState.value = _uiState.value.copy(selectedSport = sport, errorBanner = null, statusBanner = null)
    }

    fun selectTimeHorizon(horizon: TimeHorizonFilter) {
        _uiState.value = _uiState.value.copy(timeHorizon = horizon)
        if (horizon == TimeHorizonFilter.LIVE) {
            refreshLiveScoresOnly()
        }
    }

    fun selectLeagueForSport(sport: SportType, leagueApiKey: String) {
        prefs.updateSettings { current ->
            val updated = current.selectedLeagueKeys.toMutableMap()
            updated[sport] = leagueApiKey
            current.copy(selectedLeagueKeys = updated)
        }
        val label = sport.leagues.firstOrNull { it.apiKey == leagueApiKey }?.displayName ?: leagueApiKey
        _uiState.value = _uiState.value.copy(statusBanner = "Active league set to $label — tap Refresh or Live.")
    }

    fun selectMarketFilter(filter: MarketFilter) {
        _uiState.value = _uiState.value.copy(marketFilter = filter, errorBanner = null, statusBanner = null)
    }

    fun selectSourceFilter(filter: SourceFilter) {
        _uiState.value = _uiState.value.copy(sourceFilter = filter, errorBanner = null, statusBanner = null)
    }

    fun selectPreviewVenue(venue: BookmakerVenue) {
        _uiState.value = _uiState.value.copy(previewVenue = venue)
    }

    fun setSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }

    fun toggleOnlyEdgeSignals() {
        _uiState.value = _uiState.value.copy(onlyEdgeSignals = !_uiState.value.onlyEdgeSignals)
    }

    fun toggleOnlyWatchlist() {
        _uiState.value = _uiState.value.copy(onlyWatchlist = !_uiState.value.onlyWatchlist)
    }

    fun toggleAllPolymarketCategories(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(includeAllPolymarketCategories = enabled)
    }

    fun setDevigMethod(method: DevigMethod) {
        prefs.updateSettings { it.copy(devigMethod = method) }
        _uiState.value = _uiState.value.copy(statusBanner = "Recalculated consensus fair odds with ${method.label} (0 API calls).")
    }

    fun toggleWatchlistPin(card: MatchOddsCard) {
        viewModelScope.launch {
            val pinned = scannerRepository.toggleWatchlistPin(card)
            _uiState.value = _uiState.value.copy(
                statusBanner = if (pinned) "★ Pinned ${card.matchTitle} to Watchlist." else "Removed ${card.matchTitle} from Watchlist."
            )
        }
    }

    /**
     * Free 0-API-quota live scores refresh from ESPN public Scoreboard.
     */
    fun refreshLiveScoresOnly() {
        if (_uiState.value.isRefreshingLiveScores) return
        val sport = _uiState.value.selectedSport
        val activeLeague = prefs.settings.value.activeLeagueKeyFor(sport)
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshingLiveScores = true)
            scannerRepository.refreshLiveScores(sport, activeLeague)
                .onSuccess { count ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshingLiveScores = false,
                        statusBanner = "ESPN Live: $count matches synced (0 Odds API quota used)."
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(isRefreshingLiveScores = false)
                }
        }
    }

    fun openLiveMatchCenter(card: MatchOddsCard) {
        _uiState.value = _uiState.value.copy(
            activeLiveCenterCard = card,
            activeLiveCenterDetail = card.liveInfo,
            isLoadingLiveCenter = true
        )
        viewModelScope.launch {
            scannerRepository.fetchLiveMatchCenterDetails(card)
                .onSuccess { info ->
                    _uiState.value = _uiState.value.copy(
                        activeLiveCenterDetail = info,
                        isLoadingLiveCenter = false
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(isLoadingLiveCenter = false)
                }
        }
    }

    fun refreshOpenLiveCenter() {
        val card = _uiState.value.activeLiveCenterCard ?: return
        openLiveMatchCenter(card)
    }

    fun closeLiveMatchCenter() {
        _uiState.value = _uiState.value.copy(
            activeLiveCenterCard = null,
            activeLiveCenterDetail = null,
            isLoadingLiveCenter = false
        )
    }

    /**
     * Quota-guarded manual refresh respecting the selected TimeHorizonFilter + free ESPN live scores + Polymarket VWAP.
     */
    fun refreshCurrentView() {
        if (_uiState.value.isRefreshing) return
        val state = _uiState.value
        val activeLeague = prefs.settings.value.activeLeagueKeyFor(state.selectedSport)
        val leagueLabel = state.selectedSport.leagues.firstOrNull { it.apiKey == activeLeague }?.shortLabel
            ?: state.selectedSport.displayName

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, errorBanner = null, statusBanner = null)
            val messages = mutableListOf<String>()
            val errors = mutableListOf<String>()

            // Always sync free ESPN live scores (0 API quota!)
            scannerRepository.refreshLiveScores(state.selectedSport, activeLeague)
                .onSuccess { liveCount ->
                    if (liveCount > 0) messages.add("Live: $liveCount ESPN")
                }

            if (state.sourceFilter == SourceFilter.AZURO) {
                scannerRepository.refreshAzuroMarkets(state.selectedSport)
                    .onSuccess { count -> messages.add("Azuro Polygon: $count games") }
                    .onFailure { errors.add(it.message ?: "Azuro feed unavailable.") }
            } else {
                if (state.sourceFilter != SourceFilter.SHARP_API) {
                    scannerRepository.refreshPolymarketMarkets(includeAllCategories = state.includeAllPolymarketCategories || state.sourceFilter == SourceFilter.POLYMARKET)
                        .onSuccess { count -> messages.add("Polymarket: $count") }
                        .onFailure { errors.add("Polymarket: ${it.message}") }
                }

                if (state.sourceFilter != SourceFilter.POLYMARKET) {
                    scannerRepository.refreshSportOdds(
                        sport = state.selectedSport,
                        marketFilter = state.marketFilter,
                        leagueKeyOverride = activeLeague,
                        timeHorizon = state.timeHorizon
                    )
                        .onSuccess { (count, clvUpdated) ->
                            val clvSuffix = if (clvUpdated > 0) " · Auto-CLV $clvUpdated" else ""
                            messages.add("$leagueLabel (${state.timeHorizon.label}): $count matches$clvSuffix")
                        }
                        .onFailure { errors.add(it.message ?: "Odds API refresh failed.") }
                }
            }

            _uiState.value = _uiState.value.copy(
                isRefreshing = false,
                statusBanner = messages.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                errorBanner = errors.takeIf { it.isNotEmpty() }?.joinToString("\n")
            )
        }
    }

    fun fetchPlayerPropsForMatch(card: MatchOddsCard) {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, errorBanner = null, statusBanner = null)
            scannerRepository.fetchEventPlayerProps(card)
                .onSuccess { count ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshing = false,
                        marketFilter = MarketFilter.PLAYER_PROPS_NICHE,
                        statusBanner = "Loaded $count player prop markets for ${card.matchTitle} (1 API req)."
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(
                        isRefreshing = false,
                        errorBanner = it.message ?: "Failed to load player props."
                    )
                }
        }
    }

    /**
     * Triggered by Android Share-to-BetterPlaceBet (ACTION_SEND image) from SuperSport, Favbet, Gallery, etc.
     */
    fun handleSharedSlipUri(uri: Uri) {
        _uiState.value = _uiState.value.copy(pendingSharedImageUri = uri)
        scanBetSlipUri(uri)
    }

    fun consumeSharedSlipUri() {
        _uiState.value = _uiState.value.copy(pendingSharedImageUri = null)
    }

    fun scanBetSlipUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isScanningOcr = true, ocrError = null, ocrResult = null)
            aiRepository.scanBetSlipFromUri(uri)
                .onSuccess { rawOcr ->
                    val enriched = scannerRepository.enrichOcrWithCachedFairOdds(rawOcr)
                    _uiState.value = _uiState.value.copy(isScanningOcr = false, ocrResult = enriched)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isScanningOcr = false,
                        ocrError = err.message ?: "Failed to scan slip image."
                    )
                }
        }
    }

    fun clearOcrState() {
        _uiState.value = _uiState.value.copy(ocrResult = null, ocrError = null, isScanningOcr = false, pendingSharedImageUri = null)
    }

    fun logBetFromScanner(
        matchName: String,
        sport: SportType,
        market: String,
        selection: String,
        venue: BookmakerVenue,
        stakeEur: Double,
        rawOdds: Double,
        applyMt: Boolean,
        applyTax: Boolean,
        sharpFairOdds: Double?,
        evPercent: Double?,
        ticketSplitCount: Int = 1
    ) {
        viewModelScope.launch {
            val splitCount = ticketSplitCount.coerceIn(1, 10)
            val stakePerTicket = stakeEur / splitCount
            val taxCalc = CroatianTaxEngine.calculate(
                stakeEur = stakePerTicket,
                rawOdds = rawOdds,
                venue = venue,
                applyMt = applyMt,
                applyTax = applyTax,
                polymarketSlippagePercent = if (venue == BookmakerVenue.POLYMARKET) prefs.settings.value.polymarketSlippagePercent else 0.0
            )
            repeat(splitCount) { idx ->
                val note = if (splitCount > 1) "HR Tax Split ${idx + 1}/$splitCount" else ""
                betRepository.logBet(
                    BetRecord(
                        matchName = matchName,
                        sport = sport,
                        market = market,
                        selection = selection,
                        bookmaker = venue,
                        stakeEur = stakePerTicket,
                        rawOdds = rawOdds,
                        netEffectiveOdds = taxCalc.netEffectiveOdds,
                        hrMtApplied = taxCalc.mtApplied,
                        hrTaxApplied = taxCalc.taxApplied,
                        sharpFairOddsAtPlacement = sharpFairOdds,
                        evPercentAtPlacement = evPercent,
                        notes = note
                    )
                )
            }
            val splitLabel = if (splitCount > 1) " ($splitCount split tickets)" else ""
            _uiState.value = _uiState.value.copy(
                statusBanner = "Logged €${String.format(Locale.US, "%.2f", stakeEur)}$splitLabel on $selection @ ${String.format(Locale.US, "%.2f", rawOdds)} (${venue.displayName})."
            )
        }
    }

    fun dismissBanners() {
        _uiState.value = _uiState.value.copy(statusBanner = null, errorBanner = null)
    }

    fun buildMatchContextForAi(card: MatchOddsCard): String = buildString {
        appendLine("Match: ${card.matchTitle}")
        appendLine("Sport / League: ${card.sport.displayName} — ${card.leagueName}")
        card.liveInfo?.let { lv ->
            appendLine("LIVE STATUS: ${lv.homeTeam} ${lv.homeScore} - ${lv.awayScore} ${lv.awayTeam} (${lv.statusClock})")
        }
        appendLine("Sharp Consensus: ${card.sharpSourceName} | Devig Method: ${prefs.settings.value.devigMethod.label}")
        card.markets.take(3).forEach { market ->
            appendLine(
                "\nMarket: ${market.marketLabel} (Overround: ${String.format(Locale.US, "%.2f", market.overroundPercent)}% | " +
                    "Confidence: ${String.format(Locale.US, "%.0f", market.consensusConfidence * 100)}%)"
            )
            market.outcomes.forEach { out ->
                val move = out.previousSharpOdds?.let { prev ->
                    " | Line Movement: ${String.format(Locale.US, "%.2f", prev)} → ${String.format(Locale.US, "%.2f", out.sharpRawOdds)}" +
                        if (out.isSteamMove) " [STEAM]" else ""
                } ?: ""
                val poly = out.polymarketPrice?.let { p ->
                    " | Polymarket VWAP: $${String.format(Locale.US, "%.2f", p)} (${String.format(Locale.US, "%.2f", out.polymarketDecimalOdds ?: 0.0)})"
                } ?: ""
                appendLine(
                    "  • ${out.name}: Sharp=${String.format(Locale.US, "%.2f", out.sharpRawOdds)} | " +
                        "No-Vig Fair=${String.format(Locale.US, "%.2f", out.fairDecimalOdds)} (${String.format(Locale.US, "%.1f", out.fairProbability * 100)}%)" +
                        move + poly
                )
            }
        }
        card.matchedPolymarket?.let { poly ->
            appendLine("\nMatched Polymarket Market: ${poly.title} (Liquidity: $${String.format(Locale.US, "%.0f", poly.liquidityUsd)})")
            card.polymarketArbPercent?.let { arb ->
                appendLine("Detected Cross-Venue Arb: +${String.format(Locale.US, "%.2f", arb)}%")
            }
        }
    }
}

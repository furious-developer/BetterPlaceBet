package com.betterplacebet.ui.screens.scanner

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.AzuroService
import com.betterplacebet.data.remote.WalletConnectionState
import com.betterplacebet.data.remote.Web3WalletConnector
import com.betterplacebet.data.repository.AiRepository
import com.betterplacebet.data.repository.BetRepository
import com.betterplacebet.data.repository.ScannerRepository
import com.betterplacebet.domain.math.AltLineDerivedOddsEngine
import com.betterplacebet.domain.math.CroatianTaxEngine
import com.betterplacebet.domain.math.EdgeProfileEngine
import com.betterplacebet.domain.math.LiveInPlayModelEngine
import com.betterplacebet.domain.math.PoissonDerivedOddsEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.AzuroMarketCard
import com.betterplacebet.domain.model.AzuroSlipLeg
import com.betterplacebet.domain.model.AzuroSlipQuote
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.LeagueOption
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
import com.betterplacebet.domain.model.TopRecommendedPick
import com.betterplacebet.domain.model.WalletBalances
import com.betterplacebet.worker.BackgroundScannerScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

data class ScannerUiState(
    /** null = "Svi sportovi" (All Sports across Football, NBA, NHL, NFL, Tennis) */
    val selectedSport: SportType? = null,
    val timeHorizon: TimeHorizonFilter = TimeHorizonFilter.HOURS_24,
    val marketFilter: MarketFilter = MarketFilter.MAIN_LINES,
    val sourceFilter: SourceFilter = SourceFilter.ALL,
    val previewVenue: BookmakerVenue = BookmakerVenue.SUPERSPORT,
    val searchQuery: String = "",
    val onlyEdgeSignals: Boolean = false,
    val onlyWatchlist: Boolean = false,
    val includeAllPolymarketCategories: Boolean = false,
    val showAllSportsQuotaConfirm: Boolean = false,
    val isRefreshing: Boolean = false,
    val isRefreshingLiveScores: Boolean = false,
    val isScanningOcr: Boolean = false,
    val pendingSharedImageUri: Uri? = null,
    val ocrResult: SlipOcrResult? = null,
    val ocrError: String? = null,
    val activeLiveCenterCard: MatchOddsCard? = null,
    val activeLiveCenterDetail: LiveMatchInfo? = null,
    val isLoadingLiveCenter: Boolean = false,
    val azuroSlipLegs: List<AzuroSlipLeg> = emptyList(),
    val azuroSlipQuote: AzuroSlipQuote? = null,
    val isQuotingAzuroSlip: Boolean = false,
    val isRunningSanityCheck: Boolean = false,
    val sanityCheckResult: String? = null,
    val statusBanner: String? = null,
    val errorBanner: String? = null
)

class ScannerViewModel(
    private val scannerRepository: ScannerRepository,
    private val betRepository: BetRepository,
    private val aiRepository: AiRepository,
    private val prefs: SecurePreferencesManager,
    private val walletConnector: Web3WalletConnector,
    private val backgroundScheduler: BackgroundScannerScheduler
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    val settings: StateFlow<AppSettings> = prefs.settings
    val quotaStatus: StateFlow<QuotaStatus> = prefs.quotaStatus
    val walletBalances: StateFlow<WalletBalances> = prefs.walletBalances
    val walletConnection: StateFlow<WalletConnectionState> = walletConnector.state
    val liveScoreboard: StateFlow<List<LiveMatchInfo>> = scannerRepository.liveScores
    val azuroMarkets: StateFlow<List<AzuroMarketCard>> = scannerRepository.azuroMarkets
    val azuroFeedNotice: StateFlow<String?> = scannerRepository.azuroFeedNotice
    val dynamicLeagues: StateFlow<Map<SportType, List<LeagueOption>>> = scannerRepository.dynamicLeagues

    val allBets: StateFlow<List<BetRecord>> = betRepository.observeAllBets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingBets: StateFlow<List<BetRecord>> = allBets
        .map { list -> list.filter { it.status == BetStatus.PENDING } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // Free (0 Odds API quota!) dynamic discovery of active leagues & ATP/WTA tournaments
        viewModelScope.launch {
            scannerRepository.refreshActiveDynamicLeagues()
        }
    }

    val openExposureEur: StateFlow<Double> = betRepository.observePortfolioSummary()
        .map { it.openExposureEur }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0.0)

    val tiltGuardStatus: StateFlow<TiltGuardStatus> = betRepository.observePortfolioSummary()
        .map { it.tiltGuard }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TiltGuardStatus())

    @OptIn(ExperimentalCoroutinesApi::class)
    val cachedMatches: StateFlow<List<MatchOddsCard>> = _uiState
        .map { it.selectedSport to it.marketFilter }
        .distinctUntilChanged()
        .flatMapLatest { (sport, marketFilter) ->
            scannerRepository.observeCachedMatches(sport, marketFilter)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeLiveTape: StateFlow<List<LiveTapePoint>> = _uiState
        .map { it.activeLiveCenterCard?.eventId }
        .distinctUntilChanged()
        .flatMapLatest { eventId ->
            if (eventId != null) scannerRepository.observeLiveTape(eventId) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cachedPolymarket: StateFlow<List<PolymarketEventCard>> =
        scannerRepository.observeCachedPolymarket()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectSport(sport: SportType?) {
        _uiState.value = _uiState.value.copy(selectedSport = sport, errorBanner = null, statusBanner = null)
        if (_uiState.value.sourceFilter == SourceFilter.AZURO) {
            refreshAzuroOnly()
        }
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
        val label = (dynamicLeagues.value[sport] ?: sport.leagues)
            .firstOrNull { it.apiKey == leagueApiKey }?.displayName ?: leagueApiKey
        _uiState.value = _uiState.value.copy(statusBanner = "Aktivna liga: $label — klikni Osvježi ili Uživo.")
    }

    fun selectMarketFilter(filter: MarketFilter) {
        _uiState.value = _uiState.value.copy(marketFilter = filter, errorBanner = null, statusBanner = null)
    }

    fun selectSourceFilter(filter: SourceFilter) {
        _uiState.value = _uiState.value.copy(sourceFilter = filter, errorBanner = null, statusBanner = null)
        if (filter == SourceFilter.AZURO && azuroMarkets.value.isEmpty()) {
            refreshAzuroOnly()
        }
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
        _uiState.value = _uiState.value.copy(statusBanner = "Preračunate fair kvote (${method.label}, 0 API poziva).")
    }

    fun toggleEnabledVenue(venue: BookmakerVenue) {
        prefs.updateSettings { current ->
            val updated = current.enabledVenues.toMutableSet()
            if (venue in updated) {
                if (updated.size > 1) updated.remove(venue)
            } else {
                updated.add(venue)
            }
            current.copy(enabledVenues = updated)
        }
    }

    fun toggleEuOddsApiSoftBooks(enabled: Boolean) {
        prefs.updateSettings { it.copy(includeEuOddsApiSoftBooks = enabled) }
    }

    fun runTopPicksSanityCheck(picks: List<TopRecommendedPick>) {
        if (_uiState.value.isRunningSanityCheck || picks.isEmpty()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRunningSanityCheck = true, sanityCheckResult = null, errorBanner = null)
            aiRepository.runTopPicksSanityCheck(picks)
                .onSuccess { resp ->
                    _uiState.value = _uiState.value.copy(
                        isRunningSanityCheck = false,
                        sanityCheckResult = resp.text
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isRunningSanityCheck = false,
                        errorBanner = err.message ?: "AI provjera ozljeda nije uspjela."
                    )
                }
        }
    }

    fun dismissSanityCheck() {
        _uiState.value = _uiState.value.copy(sanityCheckResult = null)
    }

    fun loadComboToAzuroSlip(legs: List<TopRecommendedPick>) {
        val azLegs = legs.map { pick ->
            val condId = pick.azuroConditionId ?: "bridge_${pick.eventId}"
            val outId = pick.azuroOutcomeId ?: pick.recommendedSelection
            AzuroSlipLeg(
                id = "${pick.eventId}_${condId}_${outId}",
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
        }
        _uiState.value = _uiState.value.copy(
            azuroSlipLegs = azLegs,
            statusBanner = "Dodan +EV Combo (${azLegs.size} para) na Azuro listić!"
        )
        quoteCurrentAzuroSlip(azLegs)
    }

    fun toggleWatchlistPin(card: MatchOddsCard) {
        viewModelScope.launch {
            val pinned = scannerRepository.toggleWatchlistPin(card)
            _uiState.value = _uiState.value.copy(
                statusBanner = if (pinned) "★ Dodano na Watchlist: ${card.matchTitle}" else "Uklonjeno s Watchlista: ${card.matchTitle}"
            )
        }
    }

    // --- Web3 Wallet Connect helpers ---
    fun buildPhantomConnectUrl(): String = walletConnector.buildPhantomConnectUrl()

    fun connectMetaMaskAddress(address: String) {
        viewModelScope.launch {
            walletConnector.connectMetaMaskAddress(address)
                .onSuccess { addr ->
                    _uiState.value = _uiState.value.copy(
                        statusBanner = "MetaMask spojen: ${walletConnector.shortAddr(addr)} (Polygon USDT/USDC sinkroniziran).",
                        errorBanner = null
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(errorBanner = err.message ?: "Neispravna MetaMask adresa.")
                }
        }
    }

    fun connectPhantomAddressManual(address: String) {
        viewModelScope.launch {
            walletConnector.connectPhantomAddressManual(address)
                .onSuccess { addr ->
                    _uiState.value = _uiState.value.copy(
                        statusBanner = "Phantom spojen: ${walletConnector.shortAddr(addr)}.",
                        errorBanner = null
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(errorBanner = err.message ?: "Neispravna Phantom adresa.")
                }
        }
    }

    fun disconnectMetaMask() {
        walletConnector.disconnectMetaMask()
        _uiState.value = _uiState.value.copy(statusBanner = "MetaMask odspojen.")
    }

    fun disconnectPhantom() {
        walletConnector.disconnectPhantom()
        _uiState.value = _uiState.value.copy(statusBanner = "Phantom odspojen.")
    }

    // --- Azuro Bet Slip Management ---
    fun toggleAzuroSlipLeg(leg: AzuroSlipLeg) {
        val current = _uiState.value.azuroSlipLegs
        val updated = if (current.any { it.id == leg.id }) {
            current.filterNot { it.id == leg.id }
        } else {
            // Replace same-game selection to keep valid Azuro combo slip (1 leg per game)
            current.filterNot { it.gameId == leg.gameId } + leg
        }
        _uiState.value = _uiState.value.copy(
            azuroSlipLegs = updated,
            statusBanner = if (updated.size > current.size) {
                "Dodano na Azuro listić: ${leg.selectionLabel} @ ${String.format(Locale.US, "%.2f", leg.decimalOdds)}"
            } else {
                null
            }
        )
        quoteCurrentAzuroSlip(updated)
    }

    fun removeAzuroSlipLeg(legId: String) {
        val updated = _uiState.value.azuroSlipLegs.filterNot { it.id == legId }
        _uiState.value = _uiState.value.copy(azuroSlipLegs = updated)
        quoteCurrentAzuroSlip(updated)
    }

    fun clearAzuroSlip() {
        _uiState.value = _uiState.value.copy(azuroSlipLegs = emptyList(), azuroSlipQuote = null)
    }

    private fun quoteCurrentAzuroSlip(legs: List<AzuroSlipLeg>) {
        if (legs.isEmpty()) {
            _uiState.value = _uiState.value.copy(azuroSlipQuote = null, isQuotingAzuroSlip = false)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isQuotingAzuroSlip = true)
            val quote = scannerRepository.calculateAzuroSlipQuote(legs)
            _uiState.value = _uiState.value.copy(azuroSlipQuote = quote, isQuotingAzuroSlip = false)
        }
    }

    fun logAzuroSlipToTracker(stakeUsdt: Double) {
        val legs = _uiState.value.azuroSlipLegs
        if (legs.isEmpty() || stakeUsdt <= 0.0) return
        viewModelScope.launch {
            val combinedOdds = _uiState.value.azuroSlipQuote?.combinedOdds
                ?: legs.fold(1.0) { acc, leg -> acc * leg.decimalOdds }
            val combinedFair = if (legs.all { it.sharpFairOdds != null && it.sharpFairOdds > 1.0 }) {
                legs.fold(1.0) { acc, leg -> acc * (leg.sharpFairOdds ?: 1.0) }
            } else null
            val evPct = combinedFair?.let { ((1.0 / it) * combinedOdds - 1.0) * 100.0 }
            val usdtToEur = walletBalances.value.usdtToEurRate
            val stakeEur = stakeUsdt * usdtToEur

            val matchTitle = if (legs.size == 1) {
                legs.first().matchTitle
            } else {
                "Azuro Combo (${legs.size} para): " + legs.joinToString(" + ") { it.selectionLabel }
            }
            val market = if (legs.size == 1) legs.first().marketLabel else "Azuro Combo (${legs.size} legs)"
            val selection = legs.joinToString(" | ") { "${it.selectionLabel} @ ${String.format(Locale.US, "%.2f", it.decimalOdds)}" }

            betRepository.logBet(
                BetRecord(
                    matchName = matchTitle,
                    sport = legs.first().sport,
                    market = market,
                    selection = selection,
                    bookmaker = BookmakerVenue.AZURO,
                    stakeEur = stakeEur,
                    rawOdds = combinedOdds,
                    netEffectiveOdds = combinedOdds,
                    hrMtApplied = false,
                    hrTaxApplied = false,
                    sharpFairOddsAtPlacement = combinedFair,
                    evPercentAtPlacement = evPct,
                    notes = "Azuro Polygon USDT (${String.format(Locale.US, "%.2f", stakeUsdt)} USDT)"
                )
            )
            _uiState.value = _uiState.value.copy(
                azuroSlipLegs = emptyList(),
                azuroSlipQuote = null,
                statusBanner = "Azuro listić spremljen u Tracker: $${String.format(Locale.US, "%.2f", stakeUsdt)} USDT @ ${String.format(Locale.US, "%.2f", combinedOdds)} (0% porez)."
            )
        }
    }

    fun refreshAzuroOnly() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, errorBanner = null)
            val state = _uiState.value
            scannerRepository.refreshAzuroMarkets(state.selectedSport, cachedMatches.value)
                .onSuccess { count ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshing = false,
                        statusBanner = "Azuro Polygon: učitano $count parova (0 Odds API kvote)."
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshing = false,
                        errorBanner = err.message ?: "Azuro feed nije dostupan."
                    )
                }
        }
    }

    /**
     * Free 0-API-quota live scores refresh from ESPN public Scoreboard.
     */
    fun refreshLiveScoresOnly() {
        if (_uiState.value.isRefreshingLiveScores) return
        val sport = _uiState.value.selectedSport
        val activeLeague = sport?.let { prefs.settings.value.activeLeagueKeyFor(it) }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshingLiveScores = true)
            scannerRepository.refreshLiveScores(sport, activeLeague)
                .onSuccess { count ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshingLiveScores = false,
                        statusBanner = "ESPN Live: $count utakmica sinkronizirano (0 Odds API kvote)."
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

    fun dismissAllSportsQuotaDialog() {
        _uiState.value = _uiState.value.copy(showAllSportsQuotaConfirm = false)
    }

    /**
     * Quota-guarded manual refresh respecting "Svi sportovi" (prompts before spending 5 API reqs),
     * TimeHorizonFilter, free ESPN Live Scores, Polymarket VWAP, and Azuro Polygon feed.
     */
    fun refreshCurrentView(allSportsMode: String? = null) {
        if (_uiState.value.isRefreshing) return
        val state = _uiState.value

        // Quota Guard: When "Svi sportovi" is selected and Odds API would be called, ask first!
        val needsOddsApi = state.sourceFilter != SourceFilter.POLYMARKET && state.sourceFilter != SourceFilter.AZURO
        if (state.selectedSport == null && needsOddsApi && allSportsMode == null) {
            _uiState.value = state.copy(showAllSportsQuotaConfirm = true)
            return
        }

        _uiState.value = state.copy(showAllSportsQuotaConfirm = false, isRefreshing = true, errorBanner = null, statusBanner = null)

        viewModelScope.launch {
            val messages = mutableListOf<String>()
            val errors = mutableListOf<String>()
            val activeLeague = state.selectedSport?.let { prefs.settings.value.activeLeagueKeyFor(it) }

            // Always sync free ESPN live scores & 0-quota active leagues discovery!
            scannerRepository.refreshActiveDynamicLeagues()
            scannerRepository.refreshLiveScores(state.selectedSport, activeLeague)
                .onSuccess { liveCount ->
                    if (liveCount > 0) messages.add("Live: $liveCount ESPN")
                }

            // Refresh Azuro (0 Odds API quota!)
            if (state.sourceFilter == SourceFilter.AZURO || state.sourceFilter == SourceFilter.ALL) {
                scannerRepository.refreshAzuroMarkets(state.selectedSport, cachedMatches.value)
                    .onSuccess { count ->
                        if (count > 0 || state.sourceFilter == SourceFilter.AZURO) {
                            messages.add("Azuro: $count")
                        }
                    }
                    .onFailure {
                        if (state.sourceFilter == SourceFilter.AZURO) errors.add(it.message ?: "Azuro feed nedostupan.")
                    }
            }

            // Refresh Polymarket (0 Odds API quota!)
            if (state.sourceFilter == SourceFilter.POLYMARKET || state.sourceFilter == SourceFilter.ALL) {
                scannerRepository.refreshPolymarketMarkets(includeAllCategories = state.includeAllPolymarketCategories || state.sourceFilter == SourceFilter.POLYMARKET)
                    .onSuccess { count -> messages.add("Polymarket: $count") }
                    .onFailure { errors.add("Polymarket: ${it.message}") }
            }

            // Refresh The Odds API (Quota-Guarded!)
            if (needsOddsApi && allSportsMode != "FREE_ONLY") {
                val sportsToFetch: List<SportType> = when {
                    state.selectedSport != null -> listOf(state.selectedSport)
                    allSportsMode == "ALL_5" -> SportType.entries
                    else -> listOf(SportType.FOOTBALL)
                }
                var totalMatches = 0
                var totalClv = 0
                for (sp in sportsToFetch) {
                    val lgKey = prefs.settings.value.activeLeagueKeyFor(sp)
                    scannerRepository.refreshSportOdds(
                        sport = sp,
                        marketFilter = state.marketFilter,
                        leagueKeyOverride = lgKey,
                        timeHorizon = state.timeHorizon
                    )
                        .onSuccess { (cnt, clv) ->
                            totalMatches += cnt
                            totalClv += clv
                        }
                        .onFailure { err ->
                            errors.add("${sp.shortCode}: ${err.message}")
                        }
                }
                if (totalMatches > 0) {
                    val clvSuffix = if (totalClv > 0) " · Auto-CLV $totalClv" else ""
                    val scopeLabel = if (sportsToFetch.size > 1) "Svi sportovi" else sportsToFetch.first().shortCode
                    messages.add("$scopeLabel (${state.timeHorizon.label}): $totalMatches parova$clvSuffix")
                }
                // Re-enrich Azuro bridge cards if Azuro API was geo-blocked
                if (azuroFeedNotice.value != null) {
                    scannerRepository.refreshAzuroMarkets(state.selectedSport, cachedMatches.value)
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
                        statusBanner = "Učitano $count player prop tržišta za ${card.matchTitle} (1 API req)."
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(
                        isRefreshing = false,
                        errorBanner = it.message ?: "Neuspješno učitavanje player propsa."
                    )
                }
        }
    }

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
                        ocrError = err.message ?: "Neuspješno skeniranje listića."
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
            val effectiveEvPercent = if (splitCount > 1 && sharpFairOdds != null && sharpFairOdds > 1.0) {
                ((1.0 / sharpFairOdds) * taxCalc.netEffectiveOdds - 1.0) * 100.0
            } else {
                evPercent
            }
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
                        evPercentAtPlacement = effectiveEvPercent,
                        notes = note
                    )
                )
            }
            val splitLabel = if (splitCount > 1) " ($splitCount split listića)" else ""
            // Phase 3: Schedule automatic pre-kickoff closing-line harvest with exact league key
            val leagueKey = prefs.settings.value.activeLeagueKeyFor(sport)
            cachedMatches.value.firstOrNull { it.matchTitle.equals(matchName, ignoreCase = true) }?.let { card ->
                backgroundScheduler.schedulePreKickoffClv(card.eventId, sport, card.commenceTimeEpochMs, leagueKey)
            }
            _uiState.value = _uiState.value.copy(
                statusBanner = "Spremljeno €${String.format(Locale.US, "%.2f", stakeEur)}$splitLabel na $selection @ ${String.format(Locale.US, "%.2f", rawOdds)} (${venue.displayName}). Auto-CLV zakazan prije početka."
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
        // Phase 3: Enrich AI with Dixon-Coles / Gaussian derived models, Live In-Play stats, Matrix outliers & Personal CLV!
        PoissonDerivedOddsEngine.deriveForCard(card)?.let { d ->
            appendLine("\n=== DIXON-COLES DERIVED (${d.calibratedLeagueLabel}) ===")
            appendLine("Implied xG: ${card.homeTeam} ${String.format(Locale.US, "%.2f", d.lambdaHome)} vs ${String.format(Locale.US, "%.2f", d.lambdaAway)} ${card.awayTeam}")
            appendLine("Fair BTTS Yes=${String.format(Locale.US, "%.2f", d.bttsYesFairOdds)} | 1X=${String.format(Locale.US, "%.2f", d.doubleChance1XFairOdds)} | X2=${String.format(Locale.US, "%.2f", d.doubleChanceX2FairOdds)} | O2.5=${String.format(Locale.US, "%.2f", d.over25FairOdds)}")
        }
        AltLineDerivedOddsEngine.deriveForCard(card)?.let { alt ->
            appendLine("\n=== ${alt.modelLabel} IMPLIED SCORE ===")
            appendLine("${card.homeTeam} ${String.format(Locale.US, "%.1f", alt.impliedHomeScore)} vs ${String.format(Locale.US, "%.1f", alt.impliedAwayScore)} ${card.awayTeam}")
        }
        card.liveInfo?.let { lv ->
            if (lv.stats.isNotEmpty()) {
                appendLine("\n=== ESPN LIVE STATS ===")
                lv.stats.take(6).forEach { st -> appendLine("  ${st.label}: ${st.homeValue} vs ${st.awayValue}") }
            }
            LiveInPlayModelEngine.project(card, lv)?.let { proj ->
                appendLine("Live Model Fair: Home=${String.format(Locale.US, "%.2f", proj.homeFairOdds)} (${(proj.homeWinProb * 100).toInt()}%) | Away=${String.format(Locale.US, "%.2f", proj.awayFairOdds)} (${(proj.awayWinProb * 100).toInt()}%)")
                proj.hedgeOrValueSignalHr?.let { appendLine("Live Signal: $it") }
            }
        }
        val outliers = card.bookmakerMatrix.filter { it.hasOutlier }.take(4)
        if (outliers.isNotEmpty()) {
            appendLine("\n=== BOOKMAKER MATRIX OUTLIERS ===")
            outliers.forEach { row ->
                appendLine("  ${row.bookmakerName}: Best EV +${String.format(Locale.US, "%.1f", row.bestEvVsConsensusPercent)}% (${row.outcomeOdds.joinToString("/") { String.format(Locale.US, "%.2f", it) }})")
            }
        }
        val profile = EdgeProfileEngine.buildProfile(allBets.value)
        profile.bySport[card.sport]?.let { spStat ->
            appendLine("\n=== USER HISTORICAL EDGE (${card.sport.displayName}) ===")
            appendLine("Sample: ${spStat.sampleSize} CLV bets | Avg CLV: ${String.format(Locale.US, "%.2f", spStat.avgClvPercent)}% | ROI: ${String.format(Locale.US, "%.1f", spStat.roiPercent)}%")
        }
    }
}

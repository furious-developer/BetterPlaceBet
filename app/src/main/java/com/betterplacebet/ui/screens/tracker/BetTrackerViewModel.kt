package com.betterplacebet.ui.screens.tracker

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.repository.AiRepository
import com.betterplacebet.data.repository.BetRepository
import com.betterplacebet.data.repository.ScannerRepository
import com.betterplacebet.domain.math.CroatianTaxEngine
import com.betterplacebet.domain.math.MonteCarloStatsEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.AutoSettleCandidate
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.MonteCarloReport
import com.betterplacebet.domain.model.PortfolioSummary
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.worker.BackgroundScannerScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BetTrackerUiState(
    val isAuditing: Boolean = false,
    val isCheckingAutoSettle: Boolean = false,
    val isSyncingAzuro: Boolean = false,
    val auditReport: String? = null,
    val auditProviderLabel: String? = null,
    val autoSettleCandidates: List<AutoSettleCandidate> = emptyList(),
    val monteCarloReport: MonteCarloReport? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class BetTrackerViewModel(
    private val betRepository: BetRepository,
    private val aiRepository: AiRepository,
    private val scannerRepository: ScannerRepository,
    private val prefs: SecurePreferencesManager,
    private val backgroundScheduler: BackgroundScannerScheduler
) : ViewModel() {

    val settings: StateFlow<AppSettings> = prefs.settings
    val liveScores: StateFlow<List<LiveMatchInfo>> = scannerRepository.liveScores

    private val _uiState = MutableStateFlow(BetTrackerUiState())
    val uiState: StateFlow<BetTrackerUiState> = _uiState.asStateFlow()

    val bets: StateFlow<List<BetRecord>> = betRepository.observeAllBets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val portfolioSummary: StateFlow<PortfolioSummary> = betRepository.observePortfolioSummary()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PortfolioSummary(
                totalBankrollEur = 1000.0,
                openExposureEur = 0.0,
                openExposurePercent = 0.0,
                liquidBankrollEur = 1000.0,
                totalProfitEur = 0.0,
                totalRoiPercent = 0.0,
                avgClvPercent = null,
                pendingCount = 0,
                settledCount = 0,
                winRatePercent = 0.0,
                byBookmaker = emptyList()
            )
        )

    fun addManualBet(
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
        closingSharpOdds: Double?,
        notes: String
    ) {
        viewModelScope.launch {
            val currentSettings = prefs.settings.value
            val taxCalc = CroatianTaxEngine.calculate(
                stakeEur = stakeEur,
                rawOdds = rawOdds,
                venue = venue,
                applyMt = applyMt,
                applyTax = applyTax,
                polymarketSlippagePercent = if (venue == BookmakerVenue.POLYMARKET) currentSettings.polymarketSlippagePercent else 0.0
            )
            val evPct = sharpFairOdds?.takeIf { it > 1.0 }?.let { fair ->
                ((1.0 / fair) * taxCalc.netEffectiveOdds - 1.0) * 100.0
            }
            val cleanMatch = matchName.trim()
            betRepository.logBet(
                BetRecord(
                    matchName = cleanMatch,
                    sport = sport,
                    market = market.trim().ifBlank { "Glavno tržište" },
                    selection = selection.trim(),
                    bookmaker = venue,
                    stakeEur = stakeEur,
                    rawOdds = rawOdds,
                    netEffectiveOdds = taxCalc.netEffectiveOdds,
                    hrMtApplied = taxCalc.mtApplied,
                    hrTaxApplied = taxCalc.taxApplied,
                    sharpFairOddsAtPlacement = sharpFairOdds,
                    closingSharpOdds = closingSharpOdds,
                    evPercentAtPlacement = evPct,
                    notes = notes.trim()
                )
            )
            // Schedule pre-kickoff CLV harvest if the match has a known upcoming kickoff time
            val matchLower = cleanMatch.lowercase()
            val matchedFuture = liveScores.value.firstOrNull { lv ->
                val ht = lv.homeTeam.lowercase().split(" ").filter { it.length >= 4 }
                val at = lv.awayTeam.lowercase().split(" ").filter { it.length >= 4 }
                lv.startTimeEpochMs != null && ht.any { matchLower.contains(it) } && at.any { matchLower.contains(it) }
            }
            matchedFuture?.startTimeEpochMs?.let { kickoffMs ->
                backgroundScheduler.schedulePreKickoffClv(
                    matchKey = cleanMatch,
                    sport = sport,
                    commenceTimeEpochMs = kickoffMs,
                    leagueKey = currentSettings.activeLeagueKeyFor(sport)
                )
            }
            _uiState.value = _uiState.value.copy(statusMessage = "Oklada spremljena u evidenciju.")
        }
    }

    fun settleBet(betId: Long, status: BetStatus) {
        viewModelScope.launch {
            betRepository.updateBetStatus(betId, status)
        }
    }

    fun updateClosingSharpOdds(betId: Long, closingOdds: Double) {
        if (closingOdds <= 1.0) return
        viewModelScope.launch {
            betRepository.updateClosingSharpOdds(betId, closingOdds)
            _uiState.value = _uiState.value.copy(statusMessage = "Završna sharp fair kvota ažurirana — CLV% preračunat.")
        }
    }

    fun deleteBet(betId: Long) {
        viewModelScope.launch {
            betRepository.deleteBet(betId)
        }
    }

    /**
     * Free 0-API-quota Auto-Settlement check via ESPN Scoreboard across pending bets' sports.
     */
    fun checkAutoSettle() {
        if (_uiState.value.isCheckingAutoSettle) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isCheckingAutoSettle = true, errorMessage = null, statusMessage = null)
            val pendingSports = bets.value
                .filter { it.status == BetStatus.PENDING }
                .map { it.sport }
                .distinct()
                .ifEmpty { listOf(SportType.FOOTBALL) }

            pendingSports.forEach { sp -> scannerRepository.refreshLiveScores(sp) }
            val candidates = betRepository.findAutoSettleCandidates(scannerRepository.liveScores.value)
            _uiState.value = _uiState.value.copy(
                isCheckingAutoSettle = false,
                autoSettleCandidates = candidates,
                statusMessage = if (candidates.isEmpty()) "ESPN rezultati sinkronizirani — nema novo završenih otvorenih oklada." else null
            )
        }
    }

    fun confirmAutoSettle(candidates: List<AutoSettleCandidate>) {
        viewModelScope.launch {
            candidates.forEach { c ->
                betRepository.updateBetStatus(c.bet.id, c.suggestedStatus)
            }
            _uiState.value = _uiState.value.copy(
                autoSettleCandidates = emptyList(),
                statusMessage = "Automatski zaključeno ${candidates.size} oklada prema ESPN rezultatima."
            )
        }
    }

    fun dismissAutoSettle() {
        _uiState.value = _uiState.value.copy(autoSettleCandidates = emptyList())
    }

    fun syncAzuroOnChainBets() {
        if (_uiState.value.isSyncingAzuro) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSyncingAzuro = true, errorMessage = null, statusMessage = null)
            betRepository.importAzuroOnChainBets()
                .onSuccess { count ->
                    _uiState.value = _uiState.value.copy(
                        isSyncingAzuro = false,
                        statusMessage = if (count > 0) "Uvezeno $count on-chain Azuro oklada s Polygona." else "Azuro on-chain oklade su već ažurne."
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSyncingAzuro = false,
                        errorMessage = err.message ?: "Sinkronizacija Azuro oklada nije uspjela."
                    )
                }
        }
    }

    fun openMonteCarloReport() {
        val report = MonteCarloStatsEngine.analyzeAndSimulate(
            bets = bets.value,
            startingBankrollEur = portfolioSummary.value.totalBankrollEur,
            kellyMultiplier = settings.value.kellyMultiplier,
            maxBetCapPercent = settings.value.maxBetCapPercent
        )
        _uiState.value = _uiState.value.copy(monteCarloReport = report)
    }

    fun dismissMonteCarloReport() {
        _uiState.value = _uiState.value.copy(monteCarloReport = null)
    }

    fun runAiPerformanceAudit() {
        val currentBets = bets.value
        if (currentBets.isEmpty()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Zabilježi barem 1 okladu prije AI audita portfelja.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAuditing = true, errorMessage = null, auditReport = null)
            aiRepository.runPerformanceAudit(portfolioSummary.value, currentBets)
                .onSuccess { resp ->
                    _uiState.value = _uiState.value.copy(
                        isAuditing = false,
                        auditReport = resp.text,
                        auditProviderLabel = resp.providerLabel
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isAuditing = false,
                        errorMessage = err.message ?: "AI audit portfelja nije uspio."
                    )
                }
        }
    }

    fun dismissAuditDialog() {
        _uiState.value = _uiState.value.copy(auditReport = null, auditProviderLabel = null)
    }

    fun exportCsv(onShareReady: (Uri) -> Unit) {
        viewModelScope.launch {
            betRepository.exportCsvShareUri()
                .onSuccess { uri -> onShareReady(uri) }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(errorMessage = err.message ?: "Izvoz CSV datoteke nije uspio.")
                }
        }
    }

    fun dismissMessages() {
        _uiState.value = _uiState.value.copy(statusMessage = null, errorMessage = null)
    }
}

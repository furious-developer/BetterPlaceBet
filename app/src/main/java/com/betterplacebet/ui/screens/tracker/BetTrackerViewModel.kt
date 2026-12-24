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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TrackerFilter(val label: String) {
    ALL("All"),
    PENDING("Open / Pending"),
    SETTLED("Settled")
}

data class BetTrackerUiState(
    val filter: TrackerFilter = TrackerFilter.ALL,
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
    prefs: SecurePreferencesManager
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

    fun setFilter(filter: TrackerFilter) {
        _uiState.value = _uiState.value.copy(filter = filter)
    }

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
            val taxCalc = CroatianTaxEngine.calculate(
                stakeEur = stakeEur,
                rawOdds = rawOdds,
                venue = venue,
                applyMt = applyMt,
                applyTax = applyTax
            )
            val evPct = sharpFairOdds?.takeIf { it > 1.0 }?.let { fair ->
                ((1.0 / fair) * taxCalc.netEffectiveOdds - 1.0) * 100.0
            }
            betRepository.logBet(
                BetRecord(
                    matchName = matchName.trim(),
                    sport = sport,
                    market = market.trim().ifBlank { "Main Line" },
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
            _uiState.value = _uiState.value.copy(statusMessage = "Bet logged to tracker.")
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
            _uiState.value = _uiState.value.copy(statusMessage = "Closing sharp fair odds updated — CLV% recalculated.")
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
                statusMessage = if (candidates.isEmpty()) "ESPN live scores synced — no newly finished pending bets found." else null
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
                statusMessage = "Auto-settled ${candidates.size} bet(s) from final ESPN scores."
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
                        statusMessage = if (count > 0) "Imported $count on-chain Azuro bet(s) from Polygon." else "Azuro on-chain bets already up to date."
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSyncingAzuro = false,
                        errorMessage = err.message ?: "Azuro on-chain bet sync failed."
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
            _uiState.value = _uiState.value.copy(errorMessage = "Log at least 1 bet before running an AI Performance Audit.")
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
                        errorMessage = err.message ?: "AI Performance Audit failed."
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
                    _uiState.value = _uiState.value.copy(errorMessage = err.message ?: "CSV export failed.")
                }
        }
    }

    fun dismissMessages() {
        _uiState.value = _uiState.value.copy(statusMessage = null, errorMessage = null)
    }
}

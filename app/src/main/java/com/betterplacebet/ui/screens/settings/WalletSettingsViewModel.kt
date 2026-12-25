package com.betterplacebet.ui.screens.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.WalletConnectionState
import com.betterplacebet.data.remote.Web3WalletConnector
import com.betterplacebet.data.repository.AiRepository
import com.betterplacebet.data.repository.BetRepository
import com.betterplacebet.data.repository.WalletRepository
import com.betterplacebet.domain.model.AiProviderSettings
import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.PortfolioSummary
import com.betterplacebet.domain.model.QuotaStatus
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.WalletBalances
import com.betterplacebet.worker.BackgroundScannerScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isSyncingWallets: Boolean = false,
    val testingProvider: AiProviderType? = null,
    val providerTestResults: Map<AiProviderType, Result<String>> = emptyMap(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class WalletSettingsViewModel(
    private val prefs: SecurePreferencesManager,
    private val walletRepository: WalletRepository,
    private val betRepository: BetRepository,
    private val aiRepository: AiRepository,
    private val backgroundScheduler: BackgroundScannerScheduler,
    private val walletConnector: Web3WalletConnector
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    val settings: StateFlow<AppSettings> = prefs.settings
    val walletBalances: StateFlow<WalletBalances> = walletRepository.walletBalances
    val walletConnection: StateFlow<WalletConnectionState> = walletConnector.state
    val quotaStatus: StateFlow<QuotaStatus> = prefs.quotaStatus
    val portfolioSummary: StateFlow<PortfolioSummary> = betRepository.observePortfolioSummary()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PortfolioSummary(1000.0, 0.0, 0.0, 1000.0, 0.0, 0.0, null, 0, 0, 0.0, emptyList())
        )

    fun saveFiatBankroll(eur: Double) {
        walletRepository.updateFiatBankroll(eur)
        _uiState.value = _uiState.value.copy(statusMessage = "Fiat bankroll updated.")
    }

    fun savePublicAddresses(polygonAddr: String, solanaAddr: String) {
        walletRepository.updatePublicAddresses(polygonAddr, solanaAddr)
            .onSuccess {
                walletConnector.refreshStateFromPrefs()
                _uiState.value = _uiState.value.copy(
                    statusMessage = "Read-only public wallet addresses saved securely.",
                    errorMessage = null
                )
            }
            .onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    errorMessage = err.message ?: "Invalid public wallet address.",
                    statusMessage = null
                )
            }
    }

    fun buildPhantomConnectUrl(): String = walletConnector.buildPhantomConnectUrl()

    fun connectMetaMaskAddress(address: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSyncingWallets = true, errorMessage = null)
            walletConnector.connectMetaMaskAddress(address)
                .onSuccess { addr ->
                    _uiState.value = _uiState.value.copy(
                        isSyncingWallets = false,
                        statusMessage = "MetaMask spojen: ${walletConnector.shortAddr(addr)} (Polygon USDT/USDC/POL sinkroniziran)."
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSyncingWallets = false,
                        errorMessage = err.message ?: "MetaMask spajanje nije uspjelo."
                    )
                }
        }
    }

    fun connectPhantomAddressManual(address: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSyncingWallets = true, errorMessage = null)
            walletConnector.connectPhantomAddressManual(address)
                .onSuccess { addr ->
                    _uiState.value = _uiState.value.copy(
                        isSyncingWallets = false,
                        statusMessage = "Phantom spojen: ${walletConnector.shortAddr(addr)} (Solana balans sinkroniziran)."
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSyncingWallets = false,
                        errorMessage = err.message ?: "Phantom spajanje nije uspjelo."
                    )
                }
        }
    }

    fun disconnectMetaMask() {
        walletConnector.disconnectMetaMask()
        _uiState.value = _uiState.value.copy(statusMessage = "MetaMask odspojen.")
    }

    fun disconnectPhantom() {
        walletConnector.disconnectPhantom()
        _uiState.value = _uiState.value.copy(statusMessage = "Phantom odspojen.")
    }

    fun syncOnChainWallets() {
        if (_uiState.value.isSyncingWallets) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSyncingWallets = true, errorMessage = null, statusMessage = null)
            walletRepository.syncOnChainBalances()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isSyncingWallets = false,
                        statusMessage = "On-chain Polygon & Solana read-only balances synced."
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSyncingWallets = false,
                        errorMessage = err.message ?: "RPC balance fetch failed."
                    )
                }
        }
    }

    fun updateOddsApiKey(key: String) {
        prefs.updateSettings { it.copy(oddsApiKey = key) }
        _uiState.value = _uiState.value.copy(statusMessage = "The Odds API key encrypted & saved.")
    }

    fun updateRiskAndMath(
        devigMethod: DevigMethod,
        kellyMultiplier: Double,
        maxBetCapPercent: Double,
        maxPortfolioExposurePercent: Double = settings.value.maxPortfolioExposurePercent,
        tiltGuardEnabled: Boolean = settings.value.tiltGuardEnabled,
        dailyStopLossPercent: Double = settings.value.dailyStopLossPercent,
        weeklyStopLossPercent: Double = settings.value.weeklyStopLossPercent,
        superSportMt: Boolean,
        superSportTax: Boolean,
        favbetMt: Boolean,
        favbetTax: Boolean,
        polymarketSlippage: Double
    ) {
        prefs.updateSettings {
            it.copy(
                devigMethod = devigMethod,
                kellyMultiplier = kellyMultiplier.coerceIn(0.05, 1.0),
                maxBetCapPercent = maxBetCapPercent.coerceIn(0.5, 25.0),
                maxPortfolioExposurePercent = maxPortfolioExposurePercent.coerceIn(2.0, 100.0),
                tiltGuardEnabled = tiltGuardEnabled,
                dailyStopLossPercent = dailyStopLossPercent.coerceIn(1.0, 40.0),
                weeklyStopLossPercent = weeklyStopLossPercent.coerceIn(2.0, 60.0),
                superSportMtDefault = superSportMt,
                superSportTaxDefault = superSportTax,
                favbetMtDefault = favbetMt,
                favbetTaxDefault = favbetTax,
                polymarketSlippagePercent = polymarketSlippage.coerceIn(0.0, 10.0)
            )
        }
        _uiState.value = _uiState.value.copy(statusMessage = "Risk, Tilt Guard & devigging settings saved.")
    }

    fun updateBackgroundScanner(
        enabled: Boolean,
        intervalMinutes: Int,
        sport: SportType,
        minEvPercent: Double
    ) {
        prefs.updateSettings {
            it.copy(
                backgroundScanEnabled = enabled,
                backgroundScanIntervalMinutes = intervalMinutes.coerceAtLeast(15),
                backgroundScanSport = sport,
                backgroundScanMinEvPercent = minEvPercent.coerceIn(0.5, 20.0)
            )
        }
        backgroundScheduler.syncSchedule(enabled, intervalMinutes)
        _uiState.value = _uiState.value.copy(
            statusMessage = if (enabled) {
                "Background scanner enabled for ${sport.displayName} every ${intervalMinutes}m."
            } else {
                "Background scanner disabled (0 background API calls)."
            }
        )
    }

    fun updateAiProviderConfig(config: AiProviderSettings) {
        prefs.updateSettings { current ->
            val map = current.providers.toMutableMap()
            map[config.providerType] = config
            current.copy(providers = map)
        }
        _uiState.value = _uiState.value.copy(statusMessage = "${config.providerType.displayName} config saved.")
    }

    fun updateActiveAiSelection(
        chatProvider: AiProviderType,
        visionProvider: AiProviderType,
        useSeparateVision: Boolean,
        enableWebSearch: Boolean
    ) {
        prefs.updateSettings {
            it.copy(
                activeChatProvider = chatProvider,
                activeVisionProvider = visionProvider,
                useSeparateVisionProvider = useSeparateVision,
                enableWebSearchGrounding = enableWebSearch
            )
        }
    }

    fun toggleBiometricLock(enabled: Boolean) {
        prefs.updateSettings { it.copy(biometricLockEnabled = enabled) }
        _uiState.value = _uiState.value.copy(
            statusMessage = if (enabled) "Samsung Biometric Lock enabled." else "Biometric Lock disabled."
        )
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
        _uiState.value = _uiState.value.copy(statusMessage = "Aktivne kladionice ažurirane za preporuke.")
    }

    fun setIncludeEuSoftBooks(enabled: Boolean) {
        prefs.updateSettings { it.copy(includeEuOddsApiSoftBooks = enabled) }
        _uiState.value = _uiState.value.copy(
            statusMessage = if (enabled) "EU Soft Odds API kladionice uključene u +EV preporuke." else "EU Soft kladionice isključene (samo tvoje odabrane kladionice)."
        )
    }

    fun updateAzuroConfig(frontendUrl: String, apiBaseUrl: String) {
        prefs.updateSettings {
            it.copy(
                azuroFrontendUrl = frontendUrl.ifBlank { "https://bookmaker.xyz" },
                azuroApiBaseUrl = apiBaseUrl.ifBlank { "https://api.onchainfeed.org/api/v1/public" }
            )
        }
        _uiState.value = _uiState.value.copy(statusMessage = "Azuro Web3 configuration saved.")
    }

    fun testAiProvider(type: AiProviderType) {
        if (_uiState.value.testingProvider != null) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(testingProvider = type)
            val result = aiRepository.testProviderConnection(type)
            val updatedMap = _uiState.value.providerTestResults.toMutableMap()
            updatedMap[type] = result
            _uiState.value = _uiState.value.copy(
                testingProvider = null,
                providerTestResults = updatedMap
            )
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            betRepository.exportJsonBackup(uri)
                .onSuccess { count ->
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "Exported full local JSON backup ($count bets + snapshots + settings).",
                        errorMessage = null
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(errorMessage = "Backup failed: ${err.message}")
                }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            betRepository.importJsonBackup(uri)
                .onSuccess { count ->
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "Restored backup successfully ($count bets & settings loaded).",
                        errorMessage = null
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(errorMessage = "Restore failed: ${err.message}")
                }
        }
    }

    fun dismissMessages() {
        _uiState.value = _uiState.value.copy(statusMessage = null, errorMessage = null)
    }
}

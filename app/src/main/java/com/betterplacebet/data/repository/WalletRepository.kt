package com.betterplacebet.data.repository

import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.Web3RpcService
import com.betterplacebet.domain.model.WalletBalances
import kotlinx.coroutines.flow.StateFlow

class WalletRepository(
    private val prefs: SecurePreferencesManager,
    private val web3RpcService: Web3RpcService
) {
    val walletBalances: StateFlow<WalletBalances> = prefs.walletBalances

    fun updateFiatBankroll(eur: Double) {
        prefs.updateWalletBalances { it.copy(fiatBankrollEur = eur.coerceAtLeast(0.0)) }
    }

    fun updatePublicAddresses(polygonInput: String, solanaInput: String): Result<Unit> {
        val polyValidated = SecurePreferencesManager.validatePublicAddress(polygonInput, isSolana = false)
        if (polyValidated.isFailure) return Result.failure(polyValidated.exceptionOrNull()!!)

        val solValidated = SecurePreferencesManager.validatePublicAddress(solanaInput, isSolana = true)
        if (solValidated.isFailure) return Result.failure(solValidated.exceptionOrNull()!!)

        prefs.updateWalletBalances {
            it.copy(
                polygonAddress = polyValidated.getOrThrow(),
                solanaAddress = solValidated.getOrThrow()
            )
        }
        return Result.success(Unit)
    }

    /**
     * Syncs read-only Polygon (USDC.e + Native USDC + Azuro Polygon USDT + POL),
     * Solana (SOL + SPL USDC), AND live EUR FX rates from CoinGecko (0 API key required).
     */
    suspend fun syncOnChainBalances(): Result<WalletBalances> {
        val current = prefs.walletBalances.value
        var polyUsdc = current.polygonUsdc
        var polyUsdt = current.polygonUsdt
        var polyPol = current.polygonPol
        var solSol = current.solanaSol
        var solUsdc = current.solanaUsdc
        var usdRate = current.usdToEurRate
        var usdtRate = current.usdtToEurRate
        var solRate = current.solToEurRate
        var polRate = current.polToEurRate
        val errors = mutableListOf<String>()

        // Always fetch live EUR FX rates (free, zero-auth)
        web3RpcService.fetchLiveEurFxRates()
            .onSuccess { fx ->
                usdRate = fx.usdcToEur
                usdtRate = fx.usdtToEur
                solRate = fx.solToEur
                polRate = fx.polToEur
            }

        if (current.polygonAddress.isNotBlank()) {
            web3RpcService.fetchPolygonBalances(current.polygonAddress)
                .onSuccess {
                    polyUsdc = it.usdcBalance
                    polyUsdt = it.usdtBalance
                    polyPol = it.polBalance
                }
                .onFailure { errors.add("Polygon RPC: ${it.message}") }
        } else {
            polyUsdc = 0.0
            polyUsdt = 0.0
            polyPol = 0.0
        }

        if (current.solanaAddress.isNotBlank()) {
            web3RpcService.fetchSolanaBalances(current.solanaAddress)
                .onSuccess {
                    solSol = it.solBalance
                    solUsdc = it.usdcBalance
                }
                .onFailure { errors.add("Solana RPC: ${it.message}") }
        } else {
            solSol = 0.0
            solUsdc = 0.0
        }

        prefs.updateWalletBalances {
            it.copy(
                polygonUsdc = polyUsdc,
                polygonUsdt = polyUsdt,
                polygonPol = polyPol,
                solanaSol = solSol,
                solanaUsdc = solUsdc,
                usdToEurRate = usdRate,
                usdtToEurRate = usdtRate,
                solToEurRate = solRate,
                polToEurRate = polRate,
                lastSyncedEpochMs = System.currentTimeMillis()
            )
        }

        return if (errors.isNotEmpty()) {
            Result.failure(IllegalStateException(errors.joinToString(" | ")))
        } else {
            Result.success(prefs.walletBalances.value)
        }
    }
}

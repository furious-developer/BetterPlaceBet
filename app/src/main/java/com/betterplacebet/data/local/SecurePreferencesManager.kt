package com.betterplacebet.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.betterplacebet.BuildConfig
import com.betterplacebet.domain.model.AiProviderSettings
import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.QuotaStatus
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.WalletBalances
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Encrypted local configuration store backed by AndroidX Security Crypto (AES-256-GCM).
 * Stores API keys, risk parameters, devigging method, selected leagues, and read-only Web3 public addresses.
 * STRICT SECURITY RULE: Never accepts, requests, or stores private keys or seed phrases.
 */
class SecurePreferencesManager(context: Context) {

    private var _isEncryptedStorageActive = true
    val isEncryptedStorageActive: Boolean get() = _isEncryptedStorageActive

    private val prefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        _isEncryptedStorageActive = false
        context.getSharedPreferences(PREFS_FILE_NAME + "_fallback", Context.MODE_PRIVATE)
    }

    private fun getDoublePref(key: String, defaultValue: Double): Double {
        val strVal = runCatching { prefs.getString("${key}_dbl", null) }.getOrNull()
        strVal?.toDoubleOrNull()?.let { return it }
        return if (prefs.contains(key)) {
            runCatching { prefs.getFloat(key, defaultValue.toFloat()).toDouble() }.getOrDefault(defaultValue)
        } else {
            defaultValue
        }
    }

    private fun SharedPreferences.Editor.putDoublePref(key: String, value: Double) {
        putString("${key}_dbl", value.toString())
        putFloat(key, value.toFloat())
    }

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _walletBalances = MutableStateFlow(loadWalletBalances())
    val walletBalances: StateFlow<WalletBalances> = _walletBalances.asStateFlow()

    private val _quotaStatus = MutableStateFlow(loadQuotaStatus())
    val quotaStatus: StateFlow<QuotaStatus> = _quotaStatus.asStateFlow()

    private fun loadSettings(): AppSettings {
        val providerMap = AiProviderType.entries.associateWith { type ->
            AiProviderSettings(
                providerType = type,
                apiKey = prefs.getString("ai_key_${type.name}", "") ?: "",
                baseUrl = prefs.getString("ai_url_${type.name}", type.defaultBaseUrl) ?: type.defaultBaseUrl,
                chatModel = prefs.getString("ai_chat_model_${type.name}", type.defaultChatModel) ?: type.defaultChatModel,
                visionModel = prefs.getString("ai_vision_model_${type.name}", type.defaultVisionModel) ?: type.defaultVisionModel
            )
        }
        val leaguesMap = SportType.entries.associateWith { sport ->
            prefs.getString("league_key_${sport.name}", sport.oddsApiKey) ?: sport.oddsApiKey
        }
        val alreadySeeded = prefs.getBoolean(KEY_ODDS_API_KEY_SEEDED, false)
        val storedOddsKey = (prefs.getString(KEY_ODDS_API_KEY, "") ?: "").ifBlank {
            if (!alreadySeeded && BuildConfig.DEFAULT_ODDS_API_KEY.isNotBlank()) {
                BuildConfig.DEFAULT_ODDS_API_KEY.also { seed ->
                    prefs.edit()
                        .putString(KEY_ODDS_API_KEY, seed)
                        .putBoolean(KEY_ODDS_API_KEY_SEEDED, true)
                        .apply()
                }
            } else {
                ""
            }
        }
        val storedVenuesRaw = prefs.getString(KEY_ENABLED_VENUES, null)
        val parsedVenues = if (storedVenuesRaw.isNullOrBlank()) {
            setOf(
                BookmakerVenue.AZURO,
                BookmakerVenue.POLYMARKET,
                BookmakerVenue.SUPERSPORT,
                BookmakerVenue.FAVBET
            )
        } else {
            storedVenuesRaw.split(",")
                .mapNotNull { name -> runCatching { BookmakerVenue.valueOf(name.trim()) }.getOrNull() }
                .toSet()
                .ifEmpty { setOf(BookmakerVenue.AZURO, BookmakerVenue.POLYMARKET, BookmakerVenue.SUPERSPORT, BookmakerVenue.FAVBET) }
        }
        return AppSettings(
            oddsApiKey = storedOddsKey,
            devigMethod = runCatching {
                DevigMethod.valueOf(prefs.getString(KEY_DEVIG_METHOD, DevigMethod.SHIN.name) ?: DevigMethod.SHIN.name)
            }.getOrDefault(DevigMethod.SHIN),
            kellyMultiplier = getDoublePref(KEY_KELLY_MULT, 0.25),
            maxBetCapPercent = getDoublePref(KEY_MAX_BET_CAP, 3.0),
            maxPortfolioExposurePercent = getDoublePref(KEY_MAX_PORTFOLIO_EXP, 15.0),
            tiltGuardEnabled = prefs.getBoolean(KEY_TILT_ENABLED, true),
            dailyStopLossPercent = getDoublePref(KEY_DAILY_STOP_LOSS, 5.0),
            weeklyStopLossPercent = getDoublePref(KEY_WEEKLY_STOP_LOSS, 12.0),
            superSportMtDefault = prefs.getBoolean(KEY_SS_MT, true),
            superSportTaxDefault = prefs.getBoolean(KEY_SS_TAX, true),
            favbetMtDefault = prefs.getBoolean(KEY_FB_MT, true),
            favbetTaxDefault = prefs.getBoolean(KEY_FB_TAX, true),
            polymarketSlippagePercent = getDoublePref(KEY_POLY_SLIPPAGE, 0.5),
            biometricLockEnabled = prefs.getBoolean(KEY_BIOMETRIC_LOCK, false),
            azuroFrontendUrl = prefs.getString(KEY_AZURO_FRONTEND, "https://bookmaker.xyz") ?: "https://bookmaker.xyz",
            azuroApiBaseUrl = prefs.getString(KEY_AZURO_API, "https://api.onchainfeed.org/api/v1/public") ?: "https://api.onchainfeed.org/api/v1/public",
            selectedLeagueKeys = leaguesMap,
            activeChatProvider = runCatching {
                AiProviderType.valueOf(prefs.getString(KEY_ACTIVE_CHAT_PROVIDER, AiProviderType.GEMINI.name) ?: AiProviderType.GEMINI.name)
            }.getOrDefault(AiProviderType.GEMINI),
            activeVisionProvider = runCatching {
                AiProviderType.valueOf(prefs.getString(KEY_ACTIVE_VISION_PROVIDER, AiProviderType.GEMINI.name) ?: AiProviderType.GEMINI.name)
            }.getOrDefault(AiProviderType.GEMINI),
            useSeparateVisionProvider = prefs.getBoolean(KEY_USE_SEPARATE_VISION, false),
            enableWebSearchGrounding = prefs.getBoolean(KEY_WEB_SEARCH_GROUNDING, true),
            backgroundScanEnabled = prefs.getBoolean(KEY_BG_SCAN_ENABLED, false),
            backgroundScanIntervalMinutes = prefs.getInt(KEY_BG_SCAN_INTERVAL, 60),
            backgroundScanSport = runCatching {
                SportType.valueOf(prefs.getString(KEY_BG_SCAN_SPORT, SportType.FOOTBALL.name) ?: SportType.FOOTBALL.name)
            }.getOrDefault(SportType.FOOTBALL),
            backgroundScanMinEvPercent = getDoublePref(KEY_BG_SCAN_MIN_EV, 3.0),
            enabledVenues = parsedVenues,
            includeEuOddsApiSoftBooks = prefs.getBoolean(KEY_INCLUDE_EU_SOFT_BOOKS, false),
            providers = providerMap
        )
    }

    private fun loadWalletBalances(): WalletBalances = WalletBalances(
        fiatBankrollEur = getDoublePref(KEY_FIAT_BANKROLL, 1000.0),
        polygonAddress = prefs.getString(KEY_POLYGON_ADDR, "") ?: "",
        solanaAddress = prefs.getString(KEY_SOLANA_ADDR, "") ?: "",
        polygonUsdc = getDoublePref(KEY_POLY_USDC, 0.0),
        polygonUsdt = getDoublePref(KEY_POLY_USDT, 0.0),
        polygonPol = getDoublePref(KEY_POLY_POL, 0.0),
        solanaSol = getDoublePref(KEY_SOL_SOL, 0.0),
        solanaUsdc = getDoublePref(KEY_SOL_USDC, 0.0),
        usdToEurRate = getDoublePref(KEY_USD_EUR_RATE, 0.93),
        usdtToEurRate = getDoublePref(KEY_USDT_EUR_RATE, 0.93),
        solToEurRate = getDoublePref(KEY_SOL_EUR_RATE, 57.0),
        polToEurRate = getDoublePref(KEY_POL_EUR_RATE, 0.06),
        lastSyncedEpochMs = prefs.getLong(KEY_WALLET_SYNCED, -1L).takeIf { it > 0L }
    )

    private fun loadQuotaStatus(): QuotaStatus = QuotaStatus(
        remaining = prefs.getInt(KEY_QUOTA_REMAINING, -1).takeIf { it >= 0 },
        used = prefs.getInt(KEY_QUOTA_USED, -1).takeIf { it >= 0 },
        monthlyLimit = 500,
        lastUpdatedEpochMs = prefs.getLong(KEY_QUOTA_UPDATED, -1L).takeIf { it > 0L }
    )

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        prefs.edit().apply {
            putString(KEY_ODDS_API_KEY, updated.oddsApiKey.trim())
            putBoolean(KEY_ODDS_API_KEY_SEEDED, true)
            putString(KEY_DEVIG_METHOD, updated.devigMethod.name)
            putDoublePref(KEY_KELLY_MULT, updated.kellyMultiplier)
            putDoublePref(KEY_MAX_BET_CAP, updated.maxBetCapPercent)
            putDoublePref(KEY_MAX_PORTFOLIO_EXP, updated.maxPortfolioExposurePercent)
            putBoolean(KEY_TILT_ENABLED, updated.tiltGuardEnabled)
            putDoublePref(KEY_DAILY_STOP_LOSS, updated.dailyStopLossPercent)
            putDoublePref(KEY_WEEKLY_STOP_LOSS, updated.weeklyStopLossPercent)
            putBoolean(KEY_SS_MT, updated.superSportMtDefault)
            putBoolean(KEY_SS_TAX, updated.superSportTaxDefault)
            putBoolean(KEY_FB_MT, updated.favbetMtDefault)
            putBoolean(KEY_FB_TAX, updated.favbetTaxDefault)
            putDoublePref(KEY_POLY_SLIPPAGE, updated.polymarketSlippagePercent)
            putBoolean(KEY_BIOMETRIC_LOCK, updated.biometricLockEnabled)
            putString(KEY_AZURO_FRONTEND, updated.azuroFrontendUrl.trim())
            putString(KEY_AZURO_API, updated.azuroApiBaseUrl.trim())
            putString(KEY_ACTIVE_CHAT_PROVIDER, updated.activeChatProvider.name)
            putString(KEY_ACTIVE_VISION_PROVIDER, updated.activeVisionProvider.name)
            putBoolean(KEY_USE_SEPARATE_VISION, updated.useSeparateVisionProvider)
            putBoolean(KEY_WEB_SEARCH_GROUNDING, updated.enableWebSearchGrounding)
            putBoolean(KEY_BG_SCAN_ENABLED, updated.backgroundScanEnabled)
            putInt(KEY_BG_SCAN_INTERVAL, updated.backgroundScanIntervalMinutes)
            putString(KEY_BG_SCAN_SPORT, updated.backgroundScanSport.name)
            putDoublePref(KEY_BG_SCAN_MIN_EV, updated.backgroundScanMinEvPercent)
            putString(KEY_ENABLED_VENUES, updated.enabledVenues.joinToString(",") { it.name })
            putBoolean(KEY_INCLUDE_EU_SOFT_BOOKS, updated.includeEuOddsApiSoftBooks)
            updated.selectedLeagueKeys.forEach { (sport, leagueKey) ->
                putString("league_key_${sport.name}", leagueKey)
            }
            updated.providers.forEach { (type, cfg) ->
                putString("ai_key_${type.name}", cfg.apiKey.trim())
                putString("ai_url_${type.name}", cfg.baseUrl.trim())
                putString("ai_chat_model_${type.name}", cfg.chatModel.trim())
                putString("ai_vision_model_${type.name}", cfg.visionModel.trim())
            }
        }.apply()
        _settings.value = updated
    }

    fun updateWalletBalances(transform: (WalletBalances) -> WalletBalances) {
        val updated = transform(_walletBalances.value)
        prefs.edit().apply {
            putDoublePref(KEY_FIAT_BANKROLL, updated.fiatBankrollEur)
            putString(KEY_POLYGON_ADDR, updated.polygonAddress.trim())
            putString(KEY_SOLANA_ADDR, updated.solanaAddress.trim())
            putDoublePref(KEY_POLY_USDC, updated.polygonUsdc)
            putDoublePref(KEY_POLY_USDT, updated.polygonUsdt)
            putDoublePref(KEY_POLY_POL, updated.polygonPol)
            putDoublePref(KEY_SOL_SOL, updated.solanaSol)
            putDoublePref(KEY_SOL_USDC, updated.solanaUsdc)
            putDoublePref(KEY_USD_EUR_RATE, updated.usdToEurRate)
            putDoublePref(KEY_USDT_EUR_RATE, updated.usdtToEurRate)
            putDoublePref(KEY_SOL_EUR_RATE, updated.solToEurRate)
            putDoublePref(KEY_POL_EUR_RATE, updated.polToEurRate)
            putLong(KEY_WALLET_SYNCED, updated.lastSyncedEpochMs ?: -1L)
        }.apply()
        _walletBalances.value = updated
    }

    /** Persists ephemeral X25519 transport keypair during Phantom mobile deep-link handoff. */
    fun savePendingPhantomTransportKeys(pubBase58: String, secBase58: String) {
        prefs.edit()
            .putString(KEY_PHANTOM_TMP_PUB, pubBase58)
            .putString(KEY_PHANTOM_TMP_SEC, secBase58)
            .apply()
    }

    fun loadPendingPhantomTransportKeys(): Pair<String, String>? {
        val pub = prefs.getString(KEY_PHANTOM_TMP_PUB, null)
        val sec = prefs.getString(KEY_PHANTOM_TMP_SEC, null)
        return if (!pub.isNullOrBlank() && !sec.isNullOrBlank()) pub to sec else null
    }

    fun clearPendingPhantomTransportKeys() {
        prefs.edit()
            .remove(KEY_PHANTOM_TMP_PUB)
            .remove(KEY_PHANTOM_TMP_SEC)
            .apply()
    }

    fun updateQuota(remaining: Int?, used: Int?) {
        val now = System.currentTimeMillis()
        prefs.edit().apply {
            if (remaining != null) putInt(KEY_QUOTA_REMAINING, remaining)
            if (used != null) putInt(KEY_QUOTA_USED, used)
            putLong(KEY_QUOTA_UPDATED, now)
        }.apply()
        _quotaStatus.value = _quotaStatus.value.copy(
            remaining = remaining ?: _quotaStatus.value.remaining,
            used = used ?: _quotaStatus.value.used,
            lastUpdatedEpochMs = now
        )
    }

    companion object {
        private const val PREFS_FILE_NAME = "betterplacebet_secure_prefs"
        private const val KEY_ODDS_API_KEY = "odds_api_key"
        private const val KEY_ODDS_API_KEY_SEEDED = "odds_api_key_seeded"
        private const val KEY_PHANTOM_TMP_PUB = "phantom_ephemeral_pub"
        private const val KEY_PHANTOM_TMP_SEC = "phantom_ephemeral_sec"
        private const val KEY_DEVIG_METHOD = "devig_method"
        private const val KEY_KELLY_MULT = "kelly_mult"
        private const val KEY_MAX_BET_CAP = "max_bet_cap"
        private const val KEY_MAX_PORTFOLIO_EXP = "max_portfolio_exp"
        private const val KEY_TILT_ENABLED = "tilt_guard_enabled"
        private const val KEY_DAILY_STOP_LOSS = "daily_stop_loss_pct"
        private const val KEY_WEEKLY_STOP_LOSS = "weekly_stop_loss_pct"
        private const val KEY_SS_MT = "ss_mt"
        private const val KEY_SS_TAX = "ss_tax"
        private const val KEY_FB_MT = "fb_mt"
        private const val KEY_FB_TAX = "fb_tax"
        private const val KEY_POLY_SLIPPAGE = "poly_slippage"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock_enabled"
        private const val KEY_AZURO_FRONTEND = "azuro_frontend_url"
        private const val KEY_AZURO_API = "azuro_api_base_url"
        private const val KEY_ACTIVE_CHAT_PROVIDER = "active_chat_provider"
        private const val KEY_ACTIVE_VISION_PROVIDER = "active_vision_provider"
        private const val KEY_USE_SEPARATE_VISION = "use_separate_vision"
        private const val KEY_WEB_SEARCH_GROUNDING = "web_search_grounding"
        private const val KEY_BG_SCAN_ENABLED = "bg_scan_enabled"
        private const val KEY_BG_SCAN_INTERVAL = "bg_scan_interval"
        private const val KEY_BG_SCAN_SPORT = "bg_scan_sport"
        private const val KEY_BG_SCAN_MIN_EV = "bg_scan_min_ev"
        private const val KEY_ENABLED_VENUES = "enabled_venues"
        private const val KEY_INCLUDE_EU_SOFT_BOOKS = "include_eu_soft_books"

        private const val KEY_FIAT_BANKROLL = "fiat_bankroll_eur"
        private const val KEY_POLYGON_ADDR = "polygon_public_address"
        private const val KEY_SOLANA_ADDR = "solana_public_address"
        private const val KEY_POLY_USDC = "poly_usdc"
        private const val KEY_POLY_USDT = "poly_usdt"
        private const val KEY_POLY_POL = "poly_pol"
        private const val KEY_SOL_SOL = "sol_sol"
        private const val KEY_SOL_USDC = "sol_usdc"
        private const val KEY_USD_EUR_RATE = "usd_eur_rate"
        private const val KEY_USDT_EUR_RATE = "usdt_eur_rate"
        private const val KEY_SOL_EUR_RATE = "sol_eur_rate"
        private const val KEY_POL_EUR_RATE = "pol_eur_rate"
        private const val KEY_WALLET_SYNCED = "wallet_synced_ms"

        private const val KEY_QUOTA_REMAINING = "quota_remaining"
        private const val KEY_QUOTA_USED = "quota_used"
        private const val KEY_QUOTA_UPDATED = "quota_updated"

        private val EVM_PUBLIC_ADDRESS_REGEX = Regex("^0x[0-9a-fA-F]{40}$")
        private val SOLANA_PUBLIC_ADDRESS_REGEX = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")
        private val HEX_PRIVATE_KEY_REGEX = Regex("^(0x)?[0-9a-fA-F]{64}$")

        fun validatePublicAddress(rawInput: String, isSolana: Boolean): Result<String> {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return Result.success("")
            if (trimmed.split(Regex("\\s+")).size >= 3) {
                return Result.failure(IllegalArgumentException("SECURITY BLOCK: Seed phrases / mnemonics are NEVER accepted. Enter a public wallet address only."))
            }
            if (HEX_PRIVATE_KEY_REGEX.matches(trimmed)) {
                return Result.failure(IllegalArgumentException("SECURITY BLOCK: Looks like a 64-character private key! BetterPlaceBet is strictly read-only — paste your public address only."))
            }
            if (trimmed.length > 50) {
                return Result.failure(IllegalArgumentException("SECURITY BLOCK: Input is too long for a public address and may be a secret key. Blocked for your safety."))
            }
            return if (isSolana) {
                if (SOLANA_PUBLIC_ADDRESS_REGEX.matches(trimmed)) Result.success(trimmed)
                else Result.failure(IllegalArgumentException("Invalid Solana public address (expected 32–44 Base58 characters)."))
            } else {
                if (EVM_PUBLIC_ADDRESS_REGEX.matches(trimmed)) Result.success(trimmed)
                else Result.failure(IllegalArgumentException("Invalid Polygon/EVM public address (expected 0x followed by 40 hex characters)."))
            }
        }
    }
}

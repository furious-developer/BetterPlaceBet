package com.betterplacebet.data.local

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.SportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class BackupNonSecretSettings(
    val devigMethod: DevigMethod = DevigMethod.SHIN,
    val kellyMultiplier: Double = 0.25,
    val maxBetCapPercent: Double = 3.0,
    val maxPortfolioExposurePercent: Double = 15.0,
    val tiltGuardEnabled: Boolean = true,
    val dailyStopLossPercent: Double = 5.0,
    val weeklyStopLossPercent: Double = 12.0,
    val superSportMtDefault: Boolean = true,
    val superSportTaxDefault: Boolean = true,
    val favbetMtDefault: Boolean = true,
    val favbetTaxDefault: Boolean = true,
    val polymarketSlippagePercent: Double = 0.5,
    val biometricLockEnabled: Boolean = false,
    val azuroFrontendUrl: String = "https://bookmaker.xyz",
    val azuroApiBaseUrl: String = "https://api.onchainfeed.org/api/v1/public",
    val selectedLeagueKeys: Map<SportType, String> = SportType.entries.associateWith { it.oddsApiKey },
    val enabledVenues: Set<BookmakerVenue> = setOf(
        BookmakerVenue.AZURO,
        BookmakerVenue.POLYMARKET,
        BookmakerVenue.SUPERSPORT,
        BookmakerVenue.FAVBET
    ),
    val includeEuOddsApiSoftBooks: Boolean = false,
    val activeChatProvider: AiProviderType = AiProviderType.GEMINI,
    val activeVisionProvider: AiProviderType = AiProviderType.GEMINI,
    val useSeparateVisionProvider: Boolean = false,
    val enableWebSearchGrounding: Boolean = true,
    val fiatBankrollEur: Double = 1000.0,
    val polygonPublicAddress: String = "",
    val solanaPublicAddress: String = "",
    val backgroundScanEnabled: Boolean = false,
    val backgroundScanIntervalMinutes: Int = 60,
    val backgroundScanSport: SportType = SportType.FOOTBALL,
    val backgroundScanMinEvPercent: Double = 3.0
)

@Serializable
data class FullBackupPayload(
    val schemaVersion: Int = 3,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val appName: String = "BetterPlaceBet",
    val settings: BackupNonSecretSettings,
    val bets: List<BetEntity>,
    val oddsSnapshots: List<OddsSnapshotEntity>,
    val chatMessages: List<ChatMessageEntity>,
    val pinnedWatchlist: List<PinnedWatchlistEntity> = emptyList(),
    val liveTapePoints: List<LiveTapePointEntity> = emptyList()
)

class BackupAndExportManager(
    private val context: Context,
    private val database: BetterPlaceBetDatabase,
    private val prefs: SecurePreferencesManager,
    private val json: Json
) {
    private val prettyJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun exportBackupToUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val currentSettings = prefs.settings.value
            val wallet = prefs.walletBalances.value
            val bets = database.betDao().getAllBetsSync()
            val snapshots = database.oddsSnapshotDao().getAllSnapshots()
            val chats = database.chatDao().getAllMessagesSync()
            val watchlist = database.watchlistDao().getAllSync()
            val liveTape = database.liveTapeDao().getAllSync()

            val payload = FullBackupPayload(
                settings = BackupNonSecretSettings(
                    devigMethod = currentSettings.devigMethod,
                    kellyMultiplier = currentSettings.kellyMultiplier,
                    maxBetCapPercent = currentSettings.maxBetCapPercent,
                    maxPortfolioExposurePercent = currentSettings.maxPortfolioExposurePercent,
                    tiltGuardEnabled = currentSettings.tiltGuardEnabled,
                    dailyStopLossPercent = currentSettings.dailyStopLossPercent,
                    weeklyStopLossPercent = currentSettings.weeklyStopLossPercent,
                    superSportMtDefault = currentSettings.superSportMtDefault,
                    superSportTaxDefault = currentSettings.superSportTaxDefault,
                    favbetMtDefault = currentSettings.favbetMtDefault,
                    favbetTaxDefault = currentSettings.favbetTaxDefault,
                    polymarketSlippagePercent = currentSettings.polymarketSlippagePercent,
                    biometricLockEnabled = currentSettings.biometricLockEnabled,
                    azuroFrontendUrl = currentSettings.azuroFrontendUrl,
                    azuroApiBaseUrl = currentSettings.azuroApiBaseUrl,
                    selectedLeagueKeys = currentSettings.selectedLeagueKeys,
                    enabledVenues = currentSettings.enabledVenues,
                    includeEuOddsApiSoftBooks = currentSettings.includeEuOddsApiSoftBooks,
                    activeChatProvider = currentSettings.activeChatProvider,
                    activeVisionProvider = currentSettings.activeVisionProvider,
                    useSeparateVisionProvider = currentSettings.useSeparateVisionProvider,
                    enableWebSearchGrounding = currentSettings.enableWebSearchGrounding,
                    fiatBankrollEur = wallet.fiatBankrollEur,
                    polygonPublicAddress = wallet.polygonAddress,
                    solanaPublicAddress = wallet.solanaAddress,
                    backgroundScanEnabled = currentSettings.backgroundScanEnabled,
                    backgroundScanIntervalMinutes = currentSettings.backgroundScanIntervalMinutes,
                    backgroundScanSport = currentSettings.backgroundScanSport,
                    backgroundScanMinEvPercent = currentSettings.backgroundScanMinEvPercent
                ),
                bets = bets,
                oddsSnapshots = snapshots,
                chatMessages = chats,
                pinnedWatchlist = watchlist,
                liveTapePoints = liveTape
            )

            val encoded = prettyJson.encodeToString(payload)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(encoded.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Unable to open output stream for backup URI.")
            bets.size
        }
    }

    suspend fun importBackupFromUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Unable to read backup file.")

            val payload = json.decodeFromString<FullBackupPayload>(raw)
            database.withTransaction {
                database.betDao().clearAll()
                database.betDao().insertAll(payload.bets)
                database.oddsSnapshotDao().clearAll()
                database.oddsSnapshotDao().insertAll(payload.oddsSnapshots)
                database.chatDao().clearAll()
                database.chatDao().insertAll(payload.chatMessages)
                database.watchlistDao().clearAll()
                if (payload.pinnedWatchlist.isNotEmpty()) {
                    database.watchlistDao().upsertAll(payload.pinnedWatchlist)
                }
                database.liveTapeDao().clearAll()
                if (payload.liveTapePoints.isNotEmpty()) {
                    database.liveTapeDao().insertAll(payload.liveTapePoints)
                }
            }

            val s = payload.settings
            prefs.updateSettings { current ->
                current.copy(
                    devigMethod = s.devigMethod,
                    kellyMultiplier = s.kellyMultiplier,
                    maxBetCapPercent = s.maxBetCapPercent,
                    maxPortfolioExposurePercent = s.maxPortfolioExposurePercent,
                    tiltGuardEnabled = s.tiltGuardEnabled,
                    dailyStopLossPercent = s.dailyStopLossPercent,
                    weeklyStopLossPercent = s.weeklyStopLossPercent,
                    superSportMtDefault = s.superSportMtDefault,
                    superSportTaxDefault = s.superSportTaxDefault,
                    favbetMtDefault = s.favbetMtDefault,
                    favbetTaxDefault = s.favbetTaxDefault,
                    polymarketSlippagePercent = s.polymarketSlippagePercent,
                    biometricLockEnabled = s.biometricLockEnabled,
                    azuroFrontendUrl = s.azuroFrontendUrl,
                    azuroApiBaseUrl = s.azuroApiBaseUrl,
                    selectedLeagueKeys = s.selectedLeagueKeys,
                    enabledVenues = s.enabledVenues.ifEmpty { current.enabledVenues },
                    includeEuOddsApiSoftBooks = s.includeEuOddsApiSoftBooks,
                    activeChatProvider = s.activeChatProvider,
                    activeVisionProvider = s.activeVisionProvider,
                    useSeparateVisionProvider = s.useSeparateVisionProvider,
                    enableWebSearchGrounding = s.enableWebSearchGrounding,
                    backgroundScanEnabled = s.backgroundScanEnabled,
                    backgroundScanIntervalMinutes = s.backgroundScanIntervalMinutes,
                    backgroundScanSport = s.backgroundScanSport,
                    backgroundScanMinEvPercent = s.backgroundScanMinEvPercent
                )
            }
            prefs.updateWalletBalances { current ->
                current.copy(
                    fiatBankrollEur = s.fiatBankrollEur,
                    polygonAddress = SecurePreferencesManager.validatePublicAddress(s.polygonPublicAddress, false).getOrDefault(""),
                    solanaAddress = SecurePreferencesManager.validatePublicAddress(s.solanaPublicAddress, true).getOrDefault("")
                )
            }
            payload.bets.size
        }
    }

    suspend fun createBetsCsvShareUri(bets: List<BetRecord>): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val csvFile = File(exportDir, "BetterPlaceBet_Ledger_$stamp.csv")
            val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

            val sb = StringBuilder()
            sb.appendLine("ID,Date,Sport,Match,Market,Selection,Bookmaker,Stake_EUR,Raw_Odds,Net_Effective_Odds,HR_MT,HR_Tax,Sharp_Fair_Odds,Closing_Sharp_Odds,EV_Pct,CLV_Pct,Status,Realized_PL_EUR,Notes")
            for (b in bets) {
                val fields = listOf(
                    b.id.toString(),
                    dateFmt.format(Date(b.createdAtMs)),
                    b.sport.displayName,
                    b.matchName,
                    b.market,
                    b.selection,
                    b.bookmaker.displayName,
                    String.format(Locale.US, "%.2f", b.stakeEur),
                    String.format(Locale.US, "%.3f", b.rawOdds),
                    String.format(Locale.US, "%.3f", b.netEffectiveOdds),
                    b.hrMtApplied.toString(),
                    b.hrTaxApplied.toString(),
                    b.sharpFairOddsAtPlacement?.let { String.format(Locale.US, "%.3f", it) } ?: "",
                    b.closingSharpOdds?.let { String.format(Locale.US, "%.3f", it) } ?: "",
                    b.evPercentAtPlacement?.let { String.format(Locale.US, "%.2f", it) } ?: "",
                    b.clvPercent?.let { String.format(Locale.US, "%.2f", it) } ?: "",
                    b.status.name,
                    String.format(Locale.US, "%.2f", b.realizedProfitEur),
                    b.notes
                )
                sb.appendLine(fields.joinToString(",") { escapeCsv(it) })
            }
            csvFile.writeText(sb.toString(), Charsets.UTF_8)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", csvFile)
        }
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(",") || clean.contains("\"")) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }
}

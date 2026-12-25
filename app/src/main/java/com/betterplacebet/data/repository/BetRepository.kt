package com.betterplacebet.data.repository

import android.net.Uri
import com.betterplacebet.data.local.BackupAndExportManager
import com.betterplacebet.data.local.BetEntity
import com.betterplacebet.data.local.BetterPlaceBetDatabase
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.AzuroService
import com.betterplacebet.domain.math.ClvEngine
import com.betterplacebet.domain.model.AutoSettleCandidate
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.PortfolioSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class BetRepository(
    private val database: BetterPlaceBetDatabase,
    private val prefs: SecurePreferencesManager,
    private val backupAndExportManager: BackupAndExportManager,
    private val azuroService: AzuroService
) {
    fun observeAllBets(): Flow<List<BetRecord>> =
        database.betDao().observeAllBets().map { list -> list.map { it.toDomain() } }

    fun observePortfolioSummary(): Flow<PortfolioSummary> =
        combine(observeAllBets(), prefs.walletBalances, prefs.settings) { bets, wallet, settings ->
            ClvEngine.buildPortfolioSummary(
                bets = bets,
                totalBankrollEur = wallet.totalBankrollEur,
                tiltGuardEnabled = settings.tiltGuardEnabled,
                dailyStopLossPercent = settings.dailyStopLossPercent,
                weeklyStopLossPercent = settings.weeklyStopLossPercent
            )
        }

    suspend fun logBet(bet: BetRecord): Long =
        database.betDao().insert(BetEntity.fromDomain(bet))

    suspend fun updateBetStatus(betId: Long, status: BetStatus) {
        val settledAt = if (status == BetStatus.PENDING) null else System.currentTimeMillis()
        database.betDao().updateStatus(betId, status.name, settledAt)
    }

    suspend fun updateClosingSharpOdds(betId: Long, closingFairOdds: Double) {
        database.betDao().updateClosingOdds(betId, closingFairOdds)
    }

    suspend fun deleteBet(betId: Long) {
        database.betDao().deleteById(betId)
    }

    /**
     * Read-only import of user's on-chain Azuro bets on Polygon USDT by public address.
     */
    suspend fun importAzuroOnChainBets(): Result<Int> = withContext(Dispatchers.IO) {
        val wallet = prefs.walletBalances.value
        val settings = prefs.settings.value
        val fetched = azuroService.fetchOnChainBetsByBettor(
            apiBaseUrl = settings.azuroApiBaseUrl,
            publicPolygonAddress = wallet.polygonAddress,
            usdtToEurRate = wallet.usdtToEurRate
        )
        fetched.map { remoteBets ->
            val existingNotes = database.betDao().getAllBetsSync().map { it.notes }.toSet()
            var imported = 0
            for (bet in remoteBets) {
                if (bet.notes !in existingNotes) {
                    database.betDao().insert(BetEntity.fromDomain(bet))
                    imported++
                }
            }
            imported
        }
    }

    /**
     * Matches finished ESPN games against PENDING bets (1X2 / Moneyline / Totals O/U)
     * to propose 1-tap auto-settlement at 0 API cost.
     */
    suspend fun findAutoSettleCandidates(liveGames: List<LiveMatchInfo>): List<AutoSettleCandidate> =
        withContext(Dispatchers.Default) {
            val finished = liveGames.filter { it.isFinished }
            if (finished.isEmpty()) return@withContext emptyList()
            val pendingBets = database.betDao().getAllBetsSync()
                .map { it.toDomain() }
                .filter { it.status == BetStatus.PENDING }

            val candidates = mutableListOf<AutoSettleCandidate>()
            for (bet in pendingBets) {
                val betMatch = normalize(bet.matchName)
                val game = finished.firstOrNull { g ->
                    val hTok = normalize(g.homeTeam).split(" ").filter { it.length >= 4 }
                    val aTok = normalize(g.awayTeam).split(" ").filter { it.length >= 4 }
                    hTok.any { betMatch.contains(it) } && aTok.any { betMatch.contains(it) }
                } ?: continue

                val hScore = game.homeScore.toIntOrNull() ?: continue
                val aScore = game.awayScore.toIntOrNull() ?: continue
                val totalGoals = hScore + aScore
                val marketNorm = normalize(bet.market)
                val sel = normalize(bet.selection)
                val homeNorm = normalize(game.homeTeam)
                val awayNorm = normalize(game.awayTeam)

                // Skip markets that cannot be settled reliably from final match score alone
                val isUnsupportedMarket = marketNorm.contains("player") ||
                    marketNorm.contains("scorer") ||
                    marketNorm.contains("shots") ||
                    marketNorm.contains("rebound") ||
                    marketNorm.contains("assist") ||
                    marketNorm.contains("yard") ||
                    marketNorm.contains("parlay") ||
                    marketNorm.contains("combo") ||
                    marketNorm.contains("kombinator") ||
                    marketNorm.contains("team total")
                if (isUnsupportedMarket) continue

                val homeMatchesSel = homeNorm.split(" ").filter { it.length >= 4 }.any { sel.contains(it) }
                val awayMatchesSel = awayNorm.split(" ").filter { it.length >= 4 }.any { sel.contains(it) }
                val isSpreadMarket = marketNorm.contains("spread") || marketNorm.contains("handicap") || marketNorm.contains("hendikep") || marketNorm.contains("puckline")
                val isTotalsMarket = marketNorm.contains("total") || marketNorm.contains("o u") || marketNorm.contains("zbroj") || marketNorm.contains("golovi")
                val isBttsMarket = marketNorm.contains("btts") || marketNorm.contains("both teams") || marketNorm.contains("oba daju") || sel.contains("btts") || sel.contains("oba daju")
                val isDoubleChance = marketNorm.contains("double") || marketNorm.contains("dupla") || Regex("\\b(1x|x2|12)\\b").containsMatchIn(sel)
                val handicapMatch = Regex("\\(([+-]?\\d+(?:\\.\\d+)?)\\)").find(bet.selection)
                    ?: Regex("([+-]\\d+(?:\\.\\d+)?)").find(bet.selection)

                val suggested: Pair<BetStatus, String>? = when {
                    isBttsMarket -> {
                        val bothScored = hScore > 0 && aScore > 0
                        val pickedNo = sel.contains(" no") || sel.endsWith("no") || sel.contains(" ne") || sel.endsWith("ne")
                        val won = if (pickedNo) !bothScored else bothScored
                        (if (won) BetStatus.WON else BetStatus.LOST) to "BTTS ($hScore-$aScore)"
                    }
                    isDoubleChance -> {
                        when {
                            Regex("\\b1x\\b").containsMatchIn(sel) ->
                                (if (hScore >= aScore) BetStatus.WON else BetStatus.LOST) to "1X ($hScore-$aScore)"
                            Regex("\\bx2\\b").containsMatchIn(sel) ->
                                (if (aScore >= hScore) BetStatus.WON else BetStatus.LOST) to "X2 ($hScore-$aScore)"
                            Regex("\\b12\\b").containsMatchIn(sel) ->
                                (if (hScore != aScore) BetStatus.WON else BetStatus.LOST) to "12 ($hScore-$aScore)"
                            else -> null
                        }
                    }
                    (isSpreadMarket || handicapMatch != null) && (homeMatchesSel || awayMatchesSel) -> {
                        val line = handicapMatch?.groupValues?.get(1)?.toDoubleOrNull()
                        if (line != null) {
                            val adjustedDiff = if (homeMatchesSel) (hScore + line) - aScore else (aScore + line) - hScore
                            val st = when {
                                adjustedDiff > 1e-6 -> BetStatus.WON
                                adjustedDiff < -1e-6 -> BetStatus.LOST
                                else -> BetStatus.VOID
                            }
                            st to "Spread $line ($hScore-$aScore)"
                        } else null
                    }
                    (isTotalsMarket || (!homeMatchesSel && !awayMatchesSel)) && (sel.contains("over") || sel.contains("under")) -> {
                        val line = Regex("(\\d+(?:\\.\\d+)?)").find(bet.selection)?.groupValues?.get(1)?.toDoubleOrNull()
                        if (line != null && !homeMatchesSel && !awayMatchesSel) {
                            val isOver = sel.contains("over")
                            val st = when {
                                totalGoals.toDouble() == line -> BetStatus.VOID
                                isOver && totalGoals > line -> BetStatus.WON
                                !isOver && totalGoals < line -> BetStatus.WON
                                else -> BetStatus.LOST
                            }
                            st to "Total $totalGoals vs ${if (isOver) "Over" else "Under"} $line"
                        } else null
                    }
                    isSpreadMarket || isTotalsMarket -> null
                    sel.contains("draw") || sel == "x" -> {
                        val won = hScore == aScore
                        (if (won) BetStatus.WON else BetStatus.LOST) to "Draw check ($hScore-$aScore)"
                    }
                    homeMatchesSel && !awayMatchesSel -> {
                        val won = hScore > aScore
                        (if (won) BetStatus.WON else BetStatus.LOST) to "${game.homeTeam} ($hScore-$aScore)"
                    }
                    awayMatchesSel && !homeMatchesSel -> {
                        val won = aScore > hScore
                        (if (won) BetStatus.WON else BetStatus.LOST) to "${game.awayTeam} ($hScore-$aScore)"
                    }
                    else -> null
                }

                if (suggested != null) {
                    candidates.add(
                        AutoSettleCandidate(
                            bet = bet,
                            finalScoreText = "${game.homeTeam} $hScore - $aScore ${game.awayTeam} (${game.statusClock})",
                            suggestedStatus = suggested.first,
                            reason = suggested.second
                        )
                    )
                }
            }
            candidates
        }

    suspend fun exportCsvShareUri(): Result<Uri> {
        val bets = database.betDao().getAllBetsSync().map { it.toDomain() }
        return backupAndExportManager.createBetsCsvShareUri(bets)
    }

    suspend fun exportJsonBackup(uri: Uri): Result<Int> =
        backupAndExportManager.exportBackupToUri(uri)

    suspend fun importJsonBackup(uri: Uri): Result<Int> =
        backupAndExportManager.importBackupFromUri(uri)

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
}

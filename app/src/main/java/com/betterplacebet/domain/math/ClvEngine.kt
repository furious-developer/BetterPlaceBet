package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerStats
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.PortfolioSummary

/**
 * Computes Closing Line Value (CLV%), ROI%, Open Exposure, and per-bookmaker analytics.
 */
object ClvEngine {

    fun calculateClvPercent(takenNetEffectiveOdds: Double, closingSharpFairOdds: Double): Double? {
        if (takenNetEffectiveOdds <= 1.0 || closingSharpFairOdds <= 1.0) return null
        return ((takenNetEffectiveOdds / closingSharpFairOdds) - 1.0) * 100.0
    }

    fun buildPortfolioSummary(
        bets: List<BetRecord>,
        totalBankrollEur: Double,
        tiltGuardEnabled: Boolean = true,
        dailyStopLossPercent: Double = 5.0,
        weeklyStopLossPercent: Double = 12.0
    ): PortfolioSummary {
        val pending = bets.filter { it.status == BetStatus.PENDING }
        val settled = bets.filter { it.status == BetStatus.WON || it.status == BetStatus.LOST }
        val won = settled.filter { it.status == BetStatus.WON }

        val openExposure = pending.sumOf { it.stakeEur }
        val safeBankroll = totalBankrollEur.coerceAtLeast(0.0)
        val openExposurePct = if (safeBankroll > 0.0) (openExposure / safeBankroll) * 100.0 else 0.0
        val liquidBankroll = (safeBankroll - openExposure).coerceAtLeast(0.0)

        val totalProfit = settled.sumOf { it.realizedProfitEur }
        val totalStakedSettled = settled.sumOf { it.stakeEur }
        val totalRoi = if (totalStakedSettled > 0.0) (totalProfit / totalStakedSettled) * 100.0 else 0.0
        val winRate = if (settled.isNotEmpty()) (won.size.toDouble() / settled.size.toDouble()) * 100.0 else 0.0

        val clvValues = bets.filter { it.status != BetStatus.VOID }.mapNotNull { it.clvPercent }
        val avgClv = if (clvValues.isNotEmpty()) clvValues.average() else null

        val byBookmaker = BookmakerVenue.entries.map { venue ->
            val venueBets = bets.filter { it.bookmaker == venue }
            val venueSettled = venueBets.filter { it.status == BetStatus.WON || it.status == BetStatus.LOST }
            val venuePending = venueBets.filter { it.status == BetStatus.PENDING }
            val venueWon = venueSettled.count { it.status == BetStatus.WON }
            val venueStaked = venueSettled.sumOf { it.stakeEur }
            val venueProfit = venueSettled.sumOf { it.realizedProfitEur }
            val venueRoi = if (venueStaked > 0.0) (venueProfit / venueStaked) * 100.0 else 0.0
            val venueClvs = venueBets.filter { it.status != BetStatus.VOID }.mapNotNull { it.clvPercent }

            BookmakerStats(
                bookmaker = venue,
                totalBets = venueBets.size,
                settledBets = venueSettled.size,
                pendingBets = venuePending.size,
                wonBets = venueWon,
                totalStakedSettled = venueStaked,
                openExposureEur = venuePending.sumOf { it.stakeEur },
                netProfitEur = venueProfit,
                roiPercent = venueRoi,
                avgClvPercent = if (venueClvs.isNotEmpty()) venueClvs.average() else null
            )
        }

        val tiltGuard = LiveHedgeAndParlayEngine.evaluateTiltGuard(
            bets = bets,
            totalBankrollEur = safeBankroll,
            dailyStopLossPercent = dailyStopLossPercent,
            weeklyStopLossPercent = weeklyStopLossPercent,
            enabled = tiltGuardEnabled
        )

        return PortfolioSummary(
            totalBankrollEur = safeBankroll,
            openExposureEur = openExposure,
            openExposurePercent = openExposurePct,
            liquidBankrollEur = liquidBankroll,
            totalProfitEur = totalProfit,
            totalRoiPercent = totalRoi,
            avgClvPercent = avgClv,
            pendingCount = pending.size,
            settledCount = settled.size,
            winRatePercent = winRate,
            byBookmaker = byBookmaker,
            tiltGuard = tiltGuard
        )
    }
}

package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.LiveHedgeComparison
import com.betterplacebet.domain.model.ParlayEvaluationResult
import com.betterplacebet.domain.model.ParlayLegInput
import com.betterplacebet.domain.model.TiltGuardStatus
import kotlin.math.max
import kotlin.math.min

/**
 * Quant Engine v2.1:
 * 1. Live Hedge vs. Bookmaker Cashout Calculator (In-Play Profit Lock with HR MT/tax awareness)
 * 2. Parlay / Kombinator True +EV & HR Tax Simulator (Parlay vs. Singles comparison)
 * 3. Daily / Weekly Stop-Loss & Tilt Guard (Bankroll Protection -> Cool-Down Kelly Halving)
 */
object LiveHedgeAndParlayEngine {

    /**
     * Compares locking guaranteed profit via a manual live counter-bet (e.g., on Cloudbet/Polymarket)
     * against a bookmaker's Cashout offer (e.g., SuperSport/Favbet), accounting for HR MT/tax & slippage.
     */
    fun calculateLiveHedgeVsCashout(
        originalStakeEur: Double,
        originalNetEffectiveOdds: Double,
        liveCounterRawOdds: Double,
        hedgeVenue: BookmakerVenue,
        hedgeApplyMt: Boolean = hedgeVenue.defaultMtEnabled,
        hedgeApplyTax: Boolean = hedgeVenue.defaultTaxEnabled,
        hedgeSlippagePercent: Double = 0.0,
        bookieCashoutOfferEur: Double? = null
    ): LiveHedgeComparison {
        val safeOrigStake = max(originalStakeEur, 1.0)
        val safeOrigNetOdds = max(originalNetEffectiveOdds, 1.01)
        val origNetPayoutIfWins = safeOrigStake * safeOrigNetOdds
        val safeCounterOdds = max(liveCounterRawOdds, 1.01)

        // Solve exact hedge stake H so that:
        //   Outcome A (Original wins): origNetPayoutIfWins - safeOrigStake - H
        //   Outcome B (Hedge wins):    hedgeNetPayout(H) - safeOrigStake - H
        // Equalizing both => hedgeNetPayout(H) == origNetPayoutIfWins
        var hedgeStake = origNetPayoutIfWins / safeCounterOdds
        var hedgeNetEffectiveOdds = safeCounterOdds
        var hedgeNetPayout = origNetPayoutIfWins

        repeat(8) {
            val calc = CroatianTaxEngine.calculate(
                stakeEur = max(hedgeStake, 0.01),
                rawOdds = safeCounterOdds,
                venue = hedgeVenue,
                applyMt = hedgeApplyMt,
                applyTax = hedgeApplyTax,
                polymarketSlippagePercent = hedgeSlippagePercent
            )
            hedgeNetEffectiveOdds = calc.netEffectiveOdds.coerceAtLeast(1.0001)
            hedgeStake = origNetPayoutIfWins / hedgeNetEffectiveOdds
            hedgeNetPayout = CroatianTaxEngine.calculate(
                stakeEur = max(hedgeStake, 0.01),
                rawOdds = safeCounterOdds,
                venue = hedgeVenue,
                applyMt = hedgeApplyMt,
                applyTax = hedgeApplyTax,
                polymarketSlippagePercent = hedgeSlippagePercent
            ).netPayout
        }

        val totalCommitted = safeOrigStake + hedgeStake
        val guaranteedReturn = min(origNetPayoutIfWins, hedgeNetPayout)
        val manualGuaranteedProfit = guaranteedReturn - totalCommitted

        val cashoutNetProfit = bookieCashoutOfferEur?.let { it - safeOrigStake }
        val cashoutShortfall = cashoutNetProfit?.let { manualGuaranteedProfit - it }

        return LiveHedgeComparison(
            originalStakeEur = safeOrigStake,
            originalNetPayoutIfWinsEur = origNetPayoutIfWins,
            hedgeStakeEur = hedgeStake,
            hedgeVenue = hedgeVenue,
            hedgeNetEffectiveOdds = hedgeNetEffectiveOdds,
            manualHedgeGuaranteedProfitEur = manualGuaranteedProfit,
            manualHedgeTotalReturnEur = safeOrigStake + manualGuaranteedProfit,
            bookieCashoutOfferEur = bookieCashoutOfferEur,
            bookieCashoutNetProfitEur = cashoutNetProfit,
            cashoutShortfallEur = cashoutShortfall,
            manualHedgeBeatsCashout = (cashoutShortfall ?: 0.0) > 0.01
        )
    }

    /**
     * Evaluates a 2-to-6 leg Parlay / Kombinator (assuming independent legs) after Croatian 5% MT
     * and progressive Porez na dobitak, comparing expected value against playing equal-split Singles.
     */
    fun evaluateParlayVsSingles(
        legs: List<ParlayLegInput>,
        totalStakeEur: Double,
        venue: BookmakerVenue,
        applyMt: Boolean = venue.defaultMtEnabled,
        applyTax: Boolean = venue.defaultTaxEnabled,
        polymarketSlippagePercent: Double = 0.0
    ): ParlayEvaluationResult {
        require(legs.size in 2..6) { "Parlay simulator requires 2 to 6 legs." }
        val safeTotalStake = max(totalStakeEur, 1.0)

        var combinedRawOdds = 1.0
        var combinedFairProb = 1.0
        val singleStake = safeTotalStake / legs.size
        var singlesTotalExpProfit = 0.0
        var singlesEvSum = 0.0

        for (leg in legs) {
            val raw = max(leg.offeredRawOdds, 1.01)
            val fairP = (1.0 / max(leg.fairOdds, 1.01)).coerceIn(0.001, 0.999)
            combinedRawOdds *= raw
            combinedFairProb *= fairP

            val singleTax = CroatianTaxEngine.calculate(
                stakeEur = singleStake,
                rawOdds = raw,
                venue = venue,
                applyMt = applyMt,
                applyTax = applyTax,
                polymarketSlippagePercent = polymarketSlippagePercent
            )
            val singleEvPct = (fairP * singleTax.netEffectiveOdds - 1.0) * 100.0
            singlesEvSum += singleEvPct
            singlesTotalExpProfit += singleStake * (singleEvPct / 100.0)
        }

        val parlayTax = CroatianTaxEngine.calculate(
            stakeEur = safeTotalStake,
            rawOdds = combinedRawOdds,
            venue = venue,
            applyMt = applyMt,
            applyTax = applyTax,
            polymarketSlippagePercent = polymarketSlippagePercent
        )
        val parlayEvPct = (combinedFairProb * parlayTax.netEffectiveOdds - 1.0) * 100.0
        val parlayExpProfit = safeTotalStake * (parlayEvPct / 100.0)
        val splitRec = CroatianTaxEngine.optimizeTicketSplit(
            totalStakeEur = safeTotalStake,
            rawOdds = combinedRawOdds,
            venue = venue,
            applyMt = applyMt,
            applyTax = applyTax
        )

        return ParlayEvaluationResult(
            legsCount = legs.size,
            totalStakeEur = safeTotalStake,
            combinedRawOdds = combinedRawOdds,
            combinedFairProbability = combinedFairProb,
            combinedFairOdds = 1.0 / combinedFairProb.coerceAtLeast(1e-6),
            parlayTaxBreakdown = parlayTax,
            parlayEvPercent = parlayEvPct,
            parlayExpectedProfitEur = parlayExpProfit,
            singlesExpectedProfitEur = singlesTotalExpProfit,
            singlesAvgEvPercent = singlesEvSum / legs.size,
            parlayIsBetterThanSingles = parlayExpProfit > singlesTotalExpProfit + 0.01,
            ticketSplitRecommendation = splitRec
        )
    }

    /**
     * Evaluates rolling 24h (daily) and 7d (weekly) realized net losses against configured stop-loss
     * percentages. If breached, activates Cool-Down Mode (0.5x Kelly scale) to prevent tilt.
     */
    fun evaluateTiltGuard(
        bets: List<BetRecord>,
        totalBankrollEur: Double,
        dailyStopLossPercent: Double,
        weeklyStopLossPercent: Double,
        enabled: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): TiltGuardStatus {
        val safeBankroll = max(totalBankrollEur, 0.0)
        val dailyLimit = safeBankroll * (dailyStopLossPercent.coerceIn(0.5, 50.0) / 100.0)
        val weeklyLimit = safeBankroll * (weeklyStopLossPercent.coerceIn(1.0, 80.0) / 100.0)

        val dayCutoff = nowMs - 24L * 3600 * 1000
        val weekCutoff = nowMs - 7L * 24 * 3600 * 1000

        val settled = bets.filter { it.status == BetStatus.WON || it.status == BetStatus.LOST }
        val dailyNetPl = settled
            .filter { (it.settledAtMs ?: it.createdAtMs) >= dayCutoff }
            .sumOf { it.realizedProfitEur }
        val weeklyNetPl = settled
            .filter { (it.settledAtMs ?: it.createdAtMs) >= weekCutoff }
            .sumOf { it.realizedProfitEur }

        val dailyLoss = max(0.0, -dailyNetPl)
        val weeklyLoss = max(0.0, -weeklyNetPl)

        return TiltGuardStatus(
            enabled = enabled,
            dailyLossEur = dailyLoss,
            weeklyLossEur = weeklyLoss,
            dailyLimitEur = dailyLimit,
            weeklyLimitEur = weeklyLimit,
            isDailyTriggered = enabled && dailyLimit > 0.0 && dailyLoss >= dailyLimit,
            isWeeklyTriggered = enabled && weeklyLimit > 0.0 && weeklyLoss >= weeklyLimit
        )
    }
}

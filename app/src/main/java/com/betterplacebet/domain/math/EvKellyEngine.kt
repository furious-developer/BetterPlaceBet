package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.EvEvaluationResult
import kotlin.math.max
import kotlin.math.min

/**
 * Quant Engine v2: True Net +EV%, Uncertainty-Adjusted Fractional Kelly,
 * Per-Bet Max Bet Cap, Total Portfolio Exposure Cap, and Croatian Ticket-Split Optimizer.
 */
object EvKellyEngine {

    fun evaluate(
        fairProbability: Double,
        offeredRawOdds: Double,
        venue: BookmakerVenue,
        bankrollEur: Double,
        kellyMultiplier: Double,
        maxBetCapPercent: Double,
        applyMt: Boolean = venue.defaultMtEnabled,
        applyTax: Boolean = venue.defaultTaxEnabled,
        polymarketSlippagePercent: Double = 0.0,
        customStakeOverrideEur: Double? = null,
        marketConfidenceScore: Double = 1.0,
        currentOpenExposureEur: Double = 0.0,
        maxPortfolioExposurePercent: Double = 100.0,
        tiltCooldownActive: Boolean = false
    ): EvEvaluationResult {
        val safeProb = fairProbability.coerceIn(0.0001, 0.9999)
        val fairOdds = 1.0 / safeProb
        val safeBankroll = max(bankrollEur, 0.0)
        val safeKellyMult = kellyMultiplier.coerceIn(0.0, 2.0)
        val safeCapPct = maxBetCapPercent.coerceIn(0.1, 100.0)
        val safePortfolioCapPct = maxPortfolioExposurePercent.coerceIn(1.0, 100.0)
        val confidenceScale = marketConfidenceScore.coerceIn(0.40, 1.0)
        val tiltScale = if (tiltCooldownActive) 0.5 else 1.0

        val maxBetCapStake = safeBankroll * (safeCapPct / 100.0)
        val maxPortfolioStakeTotal = safeBankroll * (safePortfolioCapPct / 100.0)
        val remainingPortfolioCapacity = max(0.0, maxPortfolioStakeTotal - max(0.0, currentOpenExposureEur))

        var workingStake = customStakeOverrideEur?.takeIf { it > 0.0 }
            ?: max(10.0, min(100.0, maxBetCapStake))
        var taxBreakdown = CroatianTaxEngine.calculate(
            stakeEur = workingStake,
            rawOdds = offeredRawOdds,
            venue = venue,
            applyMt = applyMt,
            applyTax = applyTax,
            polymarketSlippagePercent = polymarketSlippagePercent
        )

        var fullKelly = 0.0
        var fractionalKelly = 0.0
        var appliedFraction = 0.0
        var rawKellyStake = 0.0
        var recommendedStake = 0.0

        val passes = if (customStakeOverrideEur != null) 1 else 3
        repeat(passes) {
            val netOdds = taxBreakdown.netEffectiveOdds
            val b = netOdds - 1.0
            fullKelly = if (b > 1e-6) {
                max(0.0, ((b * safeProb) - (1.0 - safeProb)) / b)
            } else {
                0.0
            }
            // Uncertainty-adjusted & Tilt-Guard-protected fractional Kelly
            fractionalKelly = fullKelly * safeKellyMult * confidenceScale * tiltScale
            rawKellyStake = safeBankroll * fractionalKelly

            val cappedByPerBet = min(rawKellyStake, maxBetCapStake)
            recommendedStake = min(cappedByPerBet, remainingPortfolioCapacity)
            appliedFraction = if (safeBankroll > 0.0) recommendedStake / safeBankroll else 0.0

            if (customStakeOverrideEur == null && recommendedStake > 0.0) {
                workingStake = recommendedStake
                taxBreakdown = CroatianTaxEngine.calculate(
                    stakeEur = workingStake,
                    rawOdds = offeredRawOdds,
                    venue = venue,
                    applyMt = applyMt,
                    applyTax = applyTax,
                    polymarketSlippagePercent = polymarketSlippagePercent
                )
            }
        }

        val netEffectiveOdds = taxBreakdown.netEffectiveOdds
        val evPercent = (safeProb * netEffectiveOdds - 1.0) * 100.0
        val finalStake = customStakeOverrideEur?.takeIf { it > 0.0 } ?: recommendedStake
        val expectedProfitEur = finalStake * (evPercent / 100.0)
        val isCappedByMaxBet = rawKellyStake > maxBetCapStake + 1e-6
        val isCappedByPortfolio = min(rawKellyStake, maxBetCapStake) > remainingPortfolioCapacity + 1e-6

        val minProfitableRawOdds = CroatianTaxEngine.findMinimumRawOddsForTargetNetOdds(
            targetNetEffectiveOdds = fairOdds,
            referenceStakeEur = max(finalStake, 100.0),
            venue = venue,
            applyMt = applyMt,
            applyTax = applyTax,
            polymarketSlippagePercent = polymarketSlippagePercent
        )

        val splitRec = CroatianTaxEngine.optimizeTicketSplit(
            totalStakeEur = finalStake,
            rawOdds = offeredRawOdds,
            venue = venue,
            applyMt = applyMt,
            applyTax = applyTax
        )

        return EvEvaluationResult(
            fairProbability = safeProb,
            fairOdds = fairOdds,
            offeredRawOdds = offeredRawOdds,
            taxBreakdown = taxBreakdown,
            evPercent = evPercent,
            fullKellyFraction = fullKelly,
            fractionalKellyFraction = fractionalKelly,
            appliedFraction = appliedFraction,
            rawKellyStake = rawKellyStake,
            recommendedStake = recommendedStake,
            isCappedByMaxBet = isCappedByMaxBet,
            isCappedByPortfolioExposure = isCappedByPortfolio,
            isTiltCooldownHalved = tiltCooldownActive,
            confidenceScaleApplied = confidenceScale,
            maxBetCapStake = maxBetCapStake,
            remainingPortfolioCapacityEur = remainingPortfolioCapacity,
            expectedProfitEur = expectedProfitEur,
            minProfitableRawOdds = minProfitableRawOdds,
            ticketSplitRecommendation = splitRec
        )
    }
}

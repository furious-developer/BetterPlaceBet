package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.ArbLegInput
import com.betterplacebet.domain.model.ArbLegResult
import com.betterplacebet.domain.model.ArbitrageResult
import com.betterplacebet.domain.model.BonusHedgeResult
import com.betterplacebet.domain.model.BonusMode
import com.betterplacebet.domain.model.BookmakerVenue
import kotlin.math.max
import kotlin.math.min

/**
 * 2-way & 3-way Arbitrage calculator + Matched Betting Freebet/Bonus Hedge Converter,
 * fully accounting for Croatian 5% MT & progressive Porez na dobitak on SuperSport/Favbet legs.
 */
object ArbitrageAndBonusEngine {

    /**
     * Computes optimal stake allocation across 2 or 3 legs so net payout is equalized
     * across outcomes even when progressive Croatian winnings tax applies on some legs.
     */
    fun calculateArbitrage(
        legs: List<ArbLegInput>,
        totalStakeEur: Double
    ): ArbitrageResult {
        require(legs.size in 2..3) { "Arbitrage supports 2-way or 3-way markets." }
        val safeTotal = max(totalStakeEur, 1.0)

        // Start with equal stakes, then iteratively equalize net payout using net effective odds
        var stakes = DoubleArray(legs.size) { safeTotal / legs.size }

        repeat(8) {
            val netOddsList = legs.mapIndexed { idx, leg ->
                CroatianTaxEngine.calculate(
                    stakeEur = max(stakes[idx], 1.0),
                    rawOdds = leg.rawOdds,
                    venue = leg.venue,
                    applyMt = leg.applyMt,
                    applyTax = leg.applyTax,
                    polymarketSlippagePercent = leg.slippagePercent
                ).netEffectiveOdds.coerceAtLeast(1.0001)
            }
            val invSum = netOddsList.sumOf { 1.0 / it }
            stakes = DoubleArray(legs.size) { idx ->
                safeTotal * ((1.0 / netOddsList[idx]) / invSum)
            }
        }

        val legResults = legs.mapIndexed { idx, leg ->
            val stake = stakes[idx]
            val breakdown = CroatianTaxEngine.calculate(
                stakeEur = stake,
                rawOdds = leg.rawOdds,
                venue = leg.venue,
                applyMt = leg.applyMt,
                applyTax = leg.applyTax,
                polymarketSlippagePercent = leg.slippagePercent
            )
            ArbLegResult(
                label = leg.label,
                venue = leg.venue,
                rawOdds = leg.rawOdds,
                netEffectiveOdds = breakdown.netEffectiveOdds,
                stakeEur = stake,
                netPayoutEur = breakdown.netPayout,
                netProfitEur = breakdown.netPayout - safeTotal,
                taxAmountEur = breakdown.taxAmount,
                mtFeeEur = breakdown.mtFeeAmount
            )
        }

        val impliedProbSum = legResults.sumOf { 1.0 / it.netEffectiveOdds.coerceAtLeast(1.0001) } * 100.0
        val minProfit = legResults.minOf { it.netProfitEur }
        val roiPercent = (minProfit / safeTotal) * 100.0

        return ArbitrageResult(
            totalStakeEur = safeTotal,
            legs = legResults,
            guaranteedMinProfitEur = minProfit,
            guaranteedRoiPercent = roiPercent,
            impliedProbSumPercent = impliedProbSum,
            isArbitrage = minProfit > 0.0
        )
    }

    /**
     * Matched Betting Freebet & Bonus Hedge Converter.
     * Supports hedging a SuperSport/Favbet/Roobet Freebet (SNR) or Risk-Free Bonus (SR)
     * against a sharp/crypto hedge venue (Cloudbet, Polymarket, etc.).
     */
    fun calculateBonusHedge(
        mode: BonusMode,
        bonusStakeEur: Double,
        backRawOdds: Double,
        backVenue: BookmakerVenue,
        backApplyMt: Boolean,
        backApplyTax: Boolean,
        hedgeRawOdds: Double,
        hedgeVenue: BookmakerVenue,
        hedgeApplyMt: Boolean = false,
        hedgeApplyTax: Boolean = false,
        hedgeSlippageOrCommissionPercent: Double = 0.0
    ): BonusHedgeResult {
        val safeBonus = max(bonusStakeEur, 1.0)
        val safeBackOdds = max(backRawOdds, 1.01)
        val safeHedgeOdds = max(hedgeRawOdds, 1.01)

        // Compute net payout of the Back bonus leg if it wins
        val backNetPayoutIfWins = when (mode) {
            BonusMode.FREEBET_SNR -> {
                // Stake Not Returned: gross winnings = effectiveBonus * (odds - 1)
                val effectiveBonus = if (backVenue.isCroatianDomestic && backApplyMt) {
                    safeBonus / 1.05
                } else {
                    safeBonus
                }
                val grossWinnings = max(0.0, effectiveBonus * (safeBackOdds - 1.0))
                val tax = if (backVenue.isCroatianDomestic && backApplyTax) {
                    CroatianTaxEngine.calculateProgressiveWinningsTax(grossWinnings)
                } else {
                    0.0
                }
                grossWinnings - tax
            }
            BonusMode.RISK_FREE_SR -> {
                // Stake Returned: full net payout as if cash stake
                CroatianTaxEngine.calculate(
                    stakeEur = safeBonus,
                    rawOdds = safeBackOdds,
                    venue = backVenue,
                    applyMt = backApplyMt,
                    applyTax = backApplyTax
                ).netPayout
            }
        }

        val backEffectiveOdds = if (safeBonus > 0.0) {
            if (mode == BonusMode.FREEBET_SNR) 1.0 + (backNetPayoutIfWins / safeBonus)
            else backNetPayoutIfWins / safeBonus
        } else {
            safeBackOdds
        }

        // Solve hedge stake H such that:
        //   Profit if Back wins:  backNetPayoutIfWins - H
        //   Profit if Hedge wins: hedgeNetPayout(H) - H
        // Equalizing both gives: hedgeNetPayout(H) = backNetPayoutIfWins
        // Iterate for exact HR tax if hedge is domestic, or closed form if crypto/Polymarket
        var hedgeStake = backNetPayoutIfWins / safeHedgeOdds
        var hedgeNetPayout = 0.0
        var hedgeEffectiveOdds = safeHedgeOdds

        repeat(8) {
            val hedgeCalc = CroatianTaxEngine.calculate(
                stakeEur = max(hedgeStake, 0.01),
                rawOdds = safeHedgeOdds,
                venue = hedgeVenue,
                applyMt = hedgeApplyMt,
                applyTax = hedgeApplyTax,
                polymarketSlippagePercent = hedgeSlippageOrCommissionPercent
            )
            hedgeEffectiveOdds = hedgeCalc.netEffectiveOdds.coerceAtLeast(1.0001)
            hedgeStake = backNetPayoutIfWins / hedgeEffectiveOdds
            hedgeNetPayout = CroatianTaxEngine.calculate(
                stakeEur = max(hedgeStake, 0.01),
                rawOdds = safeHedgeOdds,
                venue = hedgeVenue,
                applyMt = hedgeApplyMt,
                applyTax = hedgeApplyTax,
                polymarketSlippagePercent = hedgeSlippageOrCommissionPercent
            ).netPayout
        }

        val profitIfBackWins = backNetPayoutIfWins - hedgeStake
        val profitIfHedgeWins = hedgeNetPayout - hedgeStake
        val guaranteedCash = min(profitIfBackWins, profitIfHedgeWins)
        val conversionPercent = (guaranteedCash / safeBonus) * 100.0

        return BonusHedgeResult(
            mode = mode,
            bonusStakeEur = safeBonus,
            hedgeStakeEur = hedgeStake,
            backNetPayoutIfWins = backNetPayoutIfWins,
            hedgeNetPayoutIfWins = hedgeNetPayout,
            guaranteedCashProfitEur = guaranteedCash,
            conversionPercent = conversionPercent,
            backEffectiveOdds = backEffectiveOdds,
            hedgeEffectiveOdds = hedgeEffectiveOdds
        )
    }
}

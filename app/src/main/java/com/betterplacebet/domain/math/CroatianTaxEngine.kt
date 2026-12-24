package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.TaxBreakdown
import com.betterplacebet.domain.model.TicketSplitRecommendation
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Exact Croatian Manipulativni trošak (5% MT) and progressive Porez na dobitak (EUR brackets)
 * calculator, plus HR Ticket-Split Optimizer and zero-tax crypto/Web3 venue net effective odds.
 */
object CroatianTaxEngine {

    private const val MT_DIVISOR = 1.05
    private const val BRACKET_1_LIMIT = 1_500.0
    private const val BRACKET_2_LIMIT = 4_000.0
    private const val BRACKET_3_LIMIT = 70_000.0

    fun calculateProgressiveWinningsTax(winningsEur: Double): Double {
        if (winningsEur <= 0.0) return 0.0
        var tax = 0.0

        val b1 = min(winningsEur, BRACKET_1_LIMIT)
        tax += b1 * 0.10

        if (winningsEur > BRACKET_1_LIMIT) {
            val b2 = min(winningsEur - BRACKET_1_LIMIT, BRACKET_2_LIMIT - BRACKET_1_LIMIT)
            tax += b2 * 0.15
        }
        if (winningsEur > BRACKET_2_LIMIT) {
            val b3 = min(winningsEur - BRACKET_2_LIMIT, BRACKET_3_LIMIT - BRACKET_2_LIMIT)
            tax += b3 * 0.20
        }
        if (winningsEur > BRACKET_3_LIMIT) {
            val b4 = winningsEur - BRACKET_3_LIMIT
            tax += b4 * 0.30
        }
        return tax
    }

    fun calculate(
        stakeEur: Double,
        rawOdds: Double,
        venue: BookmakerVenue,
        applyMt: Boolean = venue.defaultMtEnabled,
        applyTax: Boolean = venue.defaultTaxEnabled,
        polymarketSlippagePercent: Double = 0.0
    ): TaxBreakdown {
        val safeStake = max(stakeEur, 0.0)
        val safeOdds = max(rawOdds, 1.0)

        if (!venue.isCroatianDomestic) {
            val slippage = if (venue == BookmakerVenue.POLYMARKET) max(polymarketSlippagePercent, 0.0) else 0.0
            val effectiveOdds = if (slippage > 0.0) {
                max(1.0, safeOdds / (1.0 + slippage / 100.0))
            } else {
                safeOdds
            }
            val payout = safeStake * effectiveOdds
            val profit = payout - safeStake
            return TaxBreakdown(
                grossStake = safeStake,
                effectiveStake = safeStake,
                mtFeeAmount = 0.0,
                grossPayout = payout,
                grossWinnings = max(0.0, profit),
                taxAmount = 0.0,
                netPayout = payout,
                netProfit = profit,
                netEffectiveOdds = effectiveOdds,
                mtApplied = false,
                taxApplied = false,
                slippageAppliedPercent = slippage
            )
        }

        val effectiveStake = if (applyMt) safeStake / MT_DIVISOR else safeStake
        val mtFee = safeStake - effectiveStake
        val grossPayout = effectiveStake * safeOdds
        val grossWinnings = max(0.0, grossPayout - effectiveStake)
        val taxAmount = if (applyTax) calculateProgressiveWinningsTax(grossWinnings) else 0.0
        val netPayout = grossPayout - taxAmount
        val netProfit = netPayout - safeStake
        val netEffectiveOdds = if (safeStake > 0.0) netPayout / safeStake else {
            calculate(100.0, safeOdds, venue, applyMt, applyTax, polymarketSlippagePercent).netEffectiveOdds
        }

        return TaxBreakdown(
            grossStake = safeStake,
            effectiveStake = effectiveStake,
            mtFeeAmount = mtFee,
            grossPayout = grossPayout,
            grossWinnings = grossWinnings,
            taxAmount = taxAmount,
            netPayout = netPayout,
            netProfit = netProfit,
            netEffectiveOdds = netEffectiveOdds,
            mtApplied = applyMt,
            taxApplied = applyTax,
            slippageAppliedPercent = 0.0
        )
    }

    /**
     * HR Ticket-Split Optimizer:
     * Because Croatian Porez na dobitak jumps from 10% -> 15% above €1,500 winnings per ticket
     * (and 20% above €4,000), splitting a high-payout slip into N identical tickets keeps each
     * ticket inside the 10% bracket, strictly increasing Net Effective Odds and saving tax.
     */
    fun optimizeTicketSplit(
        totalStakeEur: Double,
        rawOdds: Double,
        venue: BookmakerVenue,
        applyMt: Boolean = venue.defaultMtEnabled,
        applyTax: Boolean = venue.defaultTaxEnabled
    ): TicketSplitRecommendation? {
        if (!venue.isCroatianDomestic || !applyTax || totalStakeEur <= 0.0 || rawOdds <= 1.01) return null
        val single = calculate(totalStakeEur, rawOdds, venue, applyMt, applyTax)
        if (single.grossWinnings <= BRACKET_1_LIMIT + 1.0) return null

        val idealCount = ceil(single.grossWinnings / BRACKET_1_LIMIT).toInt().coerceIn(2, 10)
        val stakePerTicket = totalStakeEur / idealCount
        val perTicket = calculate(stakePerTicket, rawOdds, venue, applyMt, applyTax)
        val totalSplitTax = perTicket.taxAmount * idealCount
        val taxSaved = single.taxAmount - totalSplitTax
        if (taxSaved <= 0.50) return null

        val splitTotalNetPayout = perTicket.netPayout * idealCount
        val splitNetEffectiveOdds = splitTotalNetPayout / totalStakeEur

        return TicketSplitRecommendation(
            ticketCount = idealCount,
            stakePerTicketEur = stakePerTicket,
            singleTicketTaxEur = single.taxAmount,
            splitTotalTaxEur = totalSplitTax,
            taxSavedEur = taxSaved,
            singleNetEffectiveOdds = single.netEffectiveOdds,
            splitNetEffectiveOdds = splitNetEffectiveOdds
        )
    }

    fun findMinimumRawOddsForTargetNetOdds(
        targetNetEffectiveOdds: Double,
        referenceStakeEur: Double,
        venue: BookmakerVenue,
        applyMt: Boolean = venue.defaultMtEnabled,
        applyTax: Boolean = venue.defaultTaxEnabled,
        polymarketSlippagePercent: Double = 0.0
    ): Double {
        if (targetNetEffectiveOdds <= 1.0) return 1.01
        val refStake = if (referenceStakeEur > 0.0) referenceStakeEur else 100.0

        if (!venue.isCroatianDomestic) {
            return if (venue == BookmakerVenue.POLYMARKET && polymarketSlippagePercent > 0.0) {
                targetNetEffectiveOdds * (1.0 + polymarketSlippagePercent / 100.0)
            } else {
                targetNetEffectiveOdds
            }
        }
        if (!applyMt && !applyTax) return targetNetEffectiveOdds

        var low = targetNetEffectiveOdds
        var high = max(targetNetEffectiveOdds * 2.5, 10.0)
        while (calculate(refStake, high, venue, applyMt, applyTax).netEffectiveOdds < targetNetEffectiveOdds && high < 10_000.0) {
            high *= 2.0
        }

        repeat(70) {
            val mid = (low + high) * 0.5
            val net = calculate(refStake, mid, venue, applyMt, applyTax).netEffectiveOdds
            if (net < targetNetEffectiveOdds) {
                low = mid
            } else {
                high = mid
            }
        }
        return (low + high) * 0.5
    }
}

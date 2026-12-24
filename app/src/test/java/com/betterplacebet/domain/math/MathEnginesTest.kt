package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.ArbLegInput
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BonusMode
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.ParlayLegInput
import com.betterplacebet.domain.model.SportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEnginesTest {

    @Test
    fun croatianTax_progressiveBrackets_exactMath() {
        assertEquals(100.0, CroatianTaxEngine.calculateProgressiveWinningsTax(1_000.0), 1e-6)
        assertEquals(375.0, CroatianTaxEngine.calculateProgressiveWinningsTax(3_000.0), 1e-6)
        assertEquals(1_725.0, CroatianTaxEngine.calculateProgressiveWinningsTax(10_000.0), 1e-6)
        assertEquals(16_725.0, CroatianTaxEngine.calculateProgressiveWinningsTax(80_000.0), 1e-6)
    }

    @Test
    fun croatianTax_superSport_5pctMt_and_10pctTax_netEffectiveOdds() {
        val result = CroatianTaxEngine.calculate(
            stakeEur = 105.0,
            rawOdds = 2.00,
            venue = BookmakerVenue.SUPERSPORT,
            applyMt = true,
            applyTax = true
        )
        assertEquals(100.0, result.effectiveStake, 1e-6)
        assertEquals(200.0, result.grossPayout, 1e-6)
        assertEquals(10.0, result.taxAmount, 1e-6)
        assertEquals(190.0, result.netPayout, 1e-6)
        assertEquals(190.0 / 105.0, result.netEffectiveOdds, 1e-6)
    }

    @Test
    fun croatianTax_ticketSplitOptimizer_savesProgressiveTaxAbove1500() {
        // €500 stake at odds 7.00 (0% MT promo, HR tax ON):
        // Gross winnings = 500 * 6 = €3,000 -> Single ticket tax = 1500*10% + 1500*15% = €375
        // Split into 2 tickets of €250 -> each wins €1,500 -> tax = 2 * €150 = €300 -> SAVES €75!
        val split = CroatianTaxEngine.optimizeTicketSplit(
            totalStakeEur = 500.0,
            rawOdds = 7.00,
            venue = BookmakerVenue.SUPERSPORT,
            applyMt = false,
            applyTax = true
        )
        assertNotNull(split)
        assertEquals(2, split!!.ticketCount)
        assertEquals(250.0, split.stakePerTicketEur, 1e-6)
        assertEquals(75.0, split.taxSavedEur, 1e-6)
        assertTrue(split.splitNetEffectiveOdds > split.singleNetEffectiveOdds)
    }

    @Test
    fun cryptoVenue_zeroTax_zeroMt() {
        val result = CroatianTaxEngine.calculate(
            stakeEur = 100.0,
            rawOdds = 2.10,
            venue = BookmakerVenue.CLOUDBET
        )
        assertEquals(0.0, result.mtFeeAmount, 1e-6)
        assertEquals(0.0, result.taxAmount, 1e-6)
        assertEquals(2.10, result.netEffectiveOdds, 1e-6)
    }

    @Test
    fun devigEngine_allThreeMethods_sumToOne_andShinReducesLongshotBias() {
        val odds = listOf(1.25, 4.20)
        val mult = DevigEngine.devig(odds, DevigMethod.MULTIPLICATIVE)
        val power = DevigEngine.devig(odds, DevigMethod.POWER)
        val shin = DevigEngine.devig(odds, DevigMethod.SHIN)

        assertEquals(1.0, mult.fairProbabilities.sum(), 1e-6)
        assertEquals(1.0, power.fairProbabilities.sum(), 1e-6)
        assertEquals(1.0, shin.fairProbabilities.sum(), 1e-6)
        assertTrue(power.fairProbabilities[0] > mult.fairProbabilities[0])
        assertTrue(shin.fairProbabilities[0] > mult.fairProbabilities[0])
        assertTrue(shin.fairProbabilities[1] < mult.fairProbabilities[1])
    }

    @Test
    fun sharpConsensusEngine_weightsSharpBooksHigherThanSoftBooks() {
        val consensus = SharpConsensusEngine.computeConsensus(
            quotes = listOf(
                BookmakerMarketQuote("pinnacle", "Pinnacle", listOf(1.95, 1.95)),
                BookmakerMarketQuote("betfair_ex_eu", "Betfair Exchange", listOf(1.98, 1.94)),
                BookmakerMarketQuote("cloudbet", "Cloudbet", listOf(1.96, 1.94)),
                BookmakerMarketQuote("softbook_x", "SoftBook", listOf(1.70, 2.20)) // Ignored when sharps present
            ),
            method = DevigMethod.SHIN
        )
        assertEquals(1.0, consensus.fairProbabilities.sum(), 1e-6)
        assertEquals(1.0, consensus.confidenceScore, 1e-6)
        assertTrue(consensus.contributors.contains("Pinnacle"))
        assertFalse(consensus.contributors.contains("SoftBook"))
        // Fair prob stays near 50% rather than being polluted by SoftBook's skewed 1.70
        assertEquals(0.50, consensus.fairProbabilities[0], 0.02)
    }

    @Test
    fun evKellyEngine_enforcesMaxBetCap_andPortfolioExposureCap_andUncertaintyScale() {
        // SuperSport 2.15 on 2.00 fair must be -EV after 5% MT + 10% tax
        val hrEval = EvKellyEngine.evaluate(
            fairProbability = 0.50,
            offeredRawOdds = 2.15,
            venue = BookmakerVenue.SUPERSPORT,
            bankrollEur = 1000.0,
            kellyMultiplier = 0.25,
            maxBetCapPercent = 3.0,
            applyMt = true,
            applyTax = true
        )
        assertTrue(hrEval.evPercent < 0.0)
        assertEquals(0.0, hrEval.recommendedStake, 1e-6)
        assertTrue(hrEval.minProfitableRawOdds > 2.20)

        // Huge edge on Cloudbet capped by Per-Bet Max Cap (3% = €30)
        val cappedEval = EvKellyEngine.evaluate(
            fairProbability = 0.60,
            offeredRawOdds = 2.50,
            venue = BookmakerVenue.CLOUDBET,
            bankrollEur = 1000.0,
            kellyMultiplier = 0.50,
            maxBetCapPercent = 3.0,
            currentOpenExposureEur = 0.0,
            maxPortfolioExposurePercent = 15.0
        )
        assertTrue(cappedEval.isCappedByMaxBet)
        assertFalse(cappedEval.isCappedByPortfolioExposure)
        assertEquals(30.0, cappedEval.recommendedStake, 1e-6)

        // Same bet when already €140 open out of €150 Portfolio Cap (15% of €1000) -> MUST throttle to €10!
        val portfolioCapped = EvKellyEngine.evaluate(
            fairProbability = 0.60,
            offeredRawOdds = 2.50,
            venue = BookmakerVenue.CLOUDBET,
            bankrollEur = 1000.0,
            kellyMultiplier = 0.50,
            maxBetCapPercent = 3.0,
            currentOpenExposureEur = 140.0,
            maxPortfolioExposurePercent = 15.0
        )
        assertTrue(portfolioCapped.isCappedByPortfolioExposure)
        assertEquals(10.0, portfolioCapped.recommendedStake, 1e-6)
    }

    @Test
    fun arbitrageEngine_detectsTrueCryptoArb_andRejectsFalseHrTaxArb() {
        val cryptoArb = ArbitrageAndBonusEngine.calculateArbitrage(
            legs = listOf(
                ArbLegInput("Home", 2.10, BookmakerVenue.CLOUDBET, false, false),
                ArbLegInput("Away", 2.10, BookmakerVenue.POLYMARKET, false, false)
            ),
            totalStakeEur = 100.0
        )
        assertTrue(cryptoArb.isArbitrage)
        assertEquals(5.0, cryptoArb.guaranteedMinProfitEur, 0.05)

        val hrArb = ArbitrageAndBonusEngine.calculateArbitrage(
            legs = listOf(
                ArbLegInput("Home", 2.10, BookmakerVenue.SUPERSPORT, true, true),
                ArbLegInput("Away", 2.10, BookmakerVenue.CLOUDBET, false, false)
            ),
            totalStakeEur = 100.0
        )
        assertFalse(hrArb.isArbitrage)
        assertTrue(hrArb.guaranteedMinProfitEur < 0.0)
    }

    @Test
    fun bonusHedgeConverter_snrFreebet_producesGuaranteedCash() {
        val res = ArbitrageAndBonusEngine.calculateBonusHedge(
            mode = BonusMode.FREEBET_SNR,
            bonusStakeEur = 50.0,
            backRawOdds = 5.00,
            backVenue = BookmakerVenue.SUPERSPORT,
            backApplyMt = false,
            backApplyTax = true,
            hedgeRawOdds = 1.25,
            hedgeVenue = BookmakerVenue.CLOUDBET
        )
        assertEquals(144.0, res.hedgeStakeEur, 0.05)
        assertEquals(36.0, res.guaranteedCashProfitEur, 0.05)
        assertEquals(72.0, res.conversionPercent, 0.1)
    }

    @Test
    fun clvEngine_portfolioAndOpenExposure() {
        val bets = listOf(
            BetRecord(
                id = 1,
                matchName = "Arsenal vs Chelsea",
                sport = SportType.FOOTBALL,
                market = "1X2",
                selection = "Arsenal",
                bookmaker = BookmakerVenue.CLOUDBET,
                stakeEur = 50.0,
                rawOdds = 2.10,
                netEffectiveOdds = 2.10,
                hrMtApplied = false,
                hrTaxApplied = false,
                closingSharpOdds = 2.00,
                status = BetStatus.WON
            ),
            BetRecord(
                id = 2,
                matchName = "Lakers vs Celtics",
                sport = SportType.NBA,
                market = "ML",
                selection = "Celtics",
                bookmaker = BookmakerVenue.SUPERSPORT,
                stakeEur = 100.0,
                rawOdds = 2.25,
                netEffectiveOdds = 2.02,
                hrMtApplied = true,
                hrTaxApplied = true,
                closingSharpOdds = 1.95,
                status = BetStatus.PENDING
            )
        )
        val summary = ClvEngine.buildPortfolioSummary(bets, totalBankrollEur = 1000.0)
        assertEquals(100.0, summary.openExposureEur, 1e-6)
        assertEquals(10.0, summary.openExposurePercent, 1e-6)
        assertEquals(900.0, summary.liquidBankrollEur, 1e-6)
        assertEquals(55.0, summary.totalProfitEur, 1e-6)
        assertTrue((summary.avgClvPercent ?: 0.0) > 4.0)
    }

    @Test
    fun liveHedgeVsCashout_detectsBookmakerCashoutShortfall() {
        // €50 open @ net odds 3.20 -> net payout €160 if wins.
        // Live counter odds on Cloudbet = 3.80 -> exact hedge stake = 160 / 3.80 = €42.105
        // Guaranteed profit = 160 - 50 - 42.105 = €67.895
        // If bookie only offers €106.50 cashout (net profit €56.50), shortfall = €11.395!
        val res = LiveHedgeAndParlayEngine.calculateLiveHedgeVsCashout(
            originalStakeEur = 50.0,
            originalNetEffectiveOdds = 3.20,
            liveCounterRawOdds = 3.80,
            hedgeVenue = BookmakerVenue.CLOUDBET,
            bookieCashoutOfferEur = 106.50
        )
        assertEquals(42.105, res.hedgeStakeEur, 0.02)
        assertEquals(67.895, res.manualHedgeGuaranteedProfitEur, 0.02)
        assertTrue(res.manualHedgeBeatsCashout)
        assertEquals(11.395, res.cashoutShortfallEur ?: 0.0, 0.02)
    }

    @Test
    fun parlaySimulator_comparesParlayVsSinglesWithHrTax() {
        // Two strong +EV legs on Cloudbet (0% tax): 2.20 offered on 2.00 fair (+10% EV each)
        // Compounded parlay EV = (1.10 * 1.10 - 1) = +21% EV vs +10% average on singles!
        val res = LiveHedgeAndParlayEngine.evaluateParlayVsSingles(
            legs = listOf(
                ParlayLegInput("Leg 1", fairOdds = 2.00, offeredRawOdds = 2.20),
                ParlayLegInput("Leg 2", fairOdds = 2.00, offeredRawOdds = 2.20)
            ),
            totalStakeEur = 100.0,
            venue = BookmakerVenue.CLOUDBET,
            applyMt = false,
            applyTax = false
        )
        assertEquals(21.0, res.parlayEvPercent, 0.05)
        assertTrue(res.parlayIsBetterThanSingles)
        assertTrue(res.parlayExpectedProfitEur > res.singlesExpectedProfitEur)
    }

    @Test
    fun tiltGuard_triggersDailyStopLoss_andHalvesKellyStake() {
        val now = System.currentTimeMillis()
        val lossesToday = listOf(
            BetRecord(
                id = 1, matchName = "M1", sport = SportType.FOOTBALL, market = "1X2", selection = "Home",
                bookmaker = BookmakerVenue.CLOUDBET, stakeEur = 60.0, rawOdds = 2.0, netEffectiveOdds = 2.0,
                hrMtApplied = false, hrTaxApplied = false, status = BetStatus.LOST,
                createdAtMs = now - 3600_000L, settledAtMs = now - 1800_000L
            )
        )
        val status = LiveHedgeAndParlayEngine.evaluateTiltGuard(
            bets = lossesToday,
            totalBankrollEur = 1000.0,
            dailyStopLossPercent = 5.0,
            weeklyStopLossPercent = 12.0,
            enabled = true,
            nowMs = now
        )
        assertTrue(status.isDailyTriggered)
        assertTrue(status.isCooldownActive)
        assertEquals(0.5, status.kellyScaleFactor, 1e-6)

        val normal = EvKellyEngine.evaluate(
            fairProbability = 0.55, offeredRawOdds = 2.00, venue = BookmakerVenue.CLOUDBET,
            bankrollEur = 1000.0, kellyMultiplier = 0.25, maxBetCapPercent = 10.0, tiltCooldownActive = false
        )
        val halved = EvKellyEngine.evaluate(
            fairProbability = 0.55, offeredRawOdds = 2.00, venue = BookmakerVenue.CLOUDBET,
            bankrollEur = 1000.0, kellyMultiplier = 0.25, maxBetCapPercent = 10.0, tiltCooldownActive = true
        )
        assertEquals(normal.recommendedStake * 0.5, halved.recommendedStake, 1e-6)
        assertTrue(halved.isTiltCooldownHalved)
    }

    @Test
    fun poissonDerivedOdds_recovers1x2AndProducesCoherentBttsAndDoubleChance() {
        val derived = PoissonDerivedOddsEngine.deriveFrom1x2AndTotals(
            pHome = 0.50,
            pDraw = 0.27,
            pAway = 0.23,
            pOver25 = 0.54
        )
        assertTrue("Home lambda must exceed Away lambda", derived.lambdaHome > derived.lambdaAway)
        // BTTS Yes + BTTS No implied probabilities must sum to 1.0
        val bttsSum = (1.0 / derived.bttsYesFairOdds) + (1.0 / derived.bttsNoFairOdds)
        assertEquals(1.0, bttsSum, 1e-5)
        // Double chance 1X fair probability must equal pHome + pDraw = 0.77
        assertEquals(1.0 / 0.77, derived.doubleChance1XFairOdds, 1e-5)
        assertEquals(6, derived.topCorrectScores.size)
    }

    @Test
    fun monteCarloStats_detectsStatisticallySignificantPositiveClv() {
        val now = System.currentTimeMillis()
        val clvBets = (1..25).map { idx ->
            BetRecord(
                id = idx.toLong(),
                matchName = "Match $idx",
                sport = SportType.FOOTBALL,
                market = "1X2",
                selection = "Home",
                bookmaker = BookmakerVenue.AZURO,
                stakeEur = 25.0,
                rawOdds = 2.12,
                netEffectiveOdds = 2.12,
                hrMtApplied = false,
                hrTaxApplied = false,
                closingSharpOdds = 2.02 + (idx % 3) * 0.01,
                status = if (idx % 2 == 0) BetStatus.WON else BetStatus.LOST,
                createdAtMs = now - idx * 3600_000L
            )
        }
        val report = MonteCarloStatsEngine.analyzeAndSimulate(
            bets = clvBets,
            startingBankrollEur = 1000.0,
            kellyMultiplier = 0.25,
            maxBetCapPercent = 3.0
        )
        assertEquals(25, report.sampleSize)
        assertTrue((report.avgClvPercent ?: 0.0) > 3.0)
        assertTrue((report.clvPValue ?: 1.0) < 0.01)
        assertTrue(report.medianEndingBankrollEur > 1000.0)
        assertTrue(report.p95BankrollEur > report.medianEndingBankrollEur)
    }
}

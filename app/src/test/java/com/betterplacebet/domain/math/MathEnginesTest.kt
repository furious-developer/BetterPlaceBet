package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.ArbLegInput
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BonusMode
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.LiveStatItem
import com.betterplacebet.domain.model.LiveTimelineEvent
import com.betterplacebet.domain.model.MarketLine
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.OutcomeOdds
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

    @Test
    fun sharpConsensusEngine_penalizesDispersionAndAppliesBetfairCommission() {
        // Exchange commission reduces 2.00 decimal odds by 2% of net profit -> 1.98
        assertEquals(1.98, SharpConsensusEngine.applyExchangeCommission(2.00, 0.02), 1e-6)

        // Strong disagreement between Pinnacle (~55%) and Betfair (~47%) must lower confidence & report dispersion
        val disagree = SharpConsensusEngine.computeConsensus(
            quotes = listOf(
                BookmakerMarketQuote("pinnacle", "Pinnacle", listOf(1.78, 2.18)),
                BookmakerMarketQuote("betfair_ex_eu", "Betfair Exchange", listOf(2.12, 1.85))
            ),
            method = DevigMethod.SHIN
        )
        assertTrue("Expected dispersion > 2%", disagree.dispersionStdDev > 0.02)
        assertTrue("Expected confidence penalty < 0.90", disagree.confidenceScore < 0.90)
    }

    @Test
    fun topPicksEngine_separatesPlayNowVsWatchlist_scansAllMarkets_andUsesAzuroAndKelly() {
        val now = System.currentTimeMillis()
        val settings = AppSettings(
            enabledVenues = setOf(BookmakerVenue.AZURO, BookmakerVenue.POLYMARKET, BookmakerVenue.SUPERSPORT, BookmakerVenue.FAVBET),
            includeEuOddsApiSoftBooks = false,
            kellyMultiplier = 0.25,
            maxBetCapPercent = 3.0
        )

        // Match 1: Efficient H2H & Spreads, but +EV on 3rd market (Totals) on Azuro (0% tax)!
        val matchWithAzuroTotalsEv = MatchOddsCard(
            eventId = "ev_azuro",
            sport = SportType.FOOTBALL,
            leagueName = "Premier League",
            homeTeam = "Arsenal",
            awayTeam = "Chelsea",
            commenceTimeEpochMs = now + 3_600_000L,
            fetchedAtEpochMs = now,
            isPropOrNiche = false,
            sharpSourceName = "Pinnacle",
            markets = listOf(
                MarketLine("h2h", "Moneyline / 1X2", listOf(
                    OutcomeOdds("Arsenal", null, 1.95, "Pinnacle", 0.50, 2.00),
                    OutcomeOdds("Draw", null, 3.40, "Pinnacle", 0.28, 3.57),
                    OutcomeOdds("Chelsea", null, 4.30, "Pinnacle", 0.22, 4.55)
                ), 3.0, DevigMethod.SHIN, 0.95),
                MarketLine("spreads", "Spread / Handicap", listOf(
                    OutcomeOdds("Arsenal (-0.5)", -0.5, 1.95, "Pinnacle", 0.50, 2.00),
                    OutcomeOdds("Chelsea (+0.5)", 0.5, 1.95, "Pinnacle", 0.50, 2.00)
                ), 2.5, DevigMethod.SHIN, 0.95),
                MarketLine("totals", "Totals (O/U)", listOf(
                    OutcomeOdds("Over (2.5)", 2.5, 1.96, "Pinnacle", 0.50, 2.00, azuroDecimalOdds = 2.14, azuroConditionId = "c1", azuroOutcomeId = "21"),
                    OutcomeOdds("Under (2.5)", 2.5, 1.96, "Pinnacle", 0.50, 2.00, azuroDecimalOdds = 1.85, azuroConditionId = "c1", azuroOutcomeId = "22")
                ), 2.0, DevigMethod.SHIN, 0.95)
            )
        )

        // Match 2: Completely efficient match with NO edge on enabled venues (only an excluded EU soft book has +EV)
        val matchNoEdge = MatchOddsCard(
            eventId = "ev_watch",
            sport = SportType.FOOTBALL,
            leagueName = "La Liga",
            homeTeam = "Real Madrid",
            awayTeam = "Sevilla",
            commenceTimeEpochMs = now + 7_200_000L,
            fetchedAtEpochMs = now,
            isPropOrNiche = false,
            sharpSourceName = "Pinnacle",
            markets = listOf(
                MarketLine("h2h", "Moneyline / 1X2", listOf(
                    OutcomeOdds("Real Madrid", null, 1.85, "Pinnacle", 0.52, 1.92, bestSoftOdds = 2.15, bestSoftBookmaker = "Unibet", bestSoftBookmakerKey = "unibet_eu"),
                    OutcomeOdds("Sevilla", null, 2.05, "Pinnacle", 0.48, 2.08)
                ), 2.8, DevigMethod.SHIN, 0.92)
            )
        )

        val existingPending = listOf(
            BetRecord(
                id = 99L,
                matchName = "Arsenal vs Chelsea",
                sport = SportType.FOOTBALL,
                market = "1X2",
                selection = "Arsenal",
                bookmaker = BookmakerVenue.AZURO,
                stakeEur = 20.0,
                rawOdds = 2.05,
                netEffectiveOdds = 2.05,
                hrMtApplied = false,
                hrTaxApplied = false,
                status = BetStatus.PENDING
            )
        )

        val bundle = TopPicksEngine.buildRecommendations(
            matches = listOf(matchWithAzuroTotalsEv, matchNoEdge),
            settings = settings,
            bankrollEur = 1000.0,
            openExposureEur = 20.0,
            tiltCooldownActive = false,
            pendingBets = existingPending
        )

        // Match 1's 3rd market (Totals on Azuro) must be in PLAY NOW with Kelly stake & duplicate warning
        assertEquals(1, bundle.playNow.size)
        val play = bundle.playNow.first()
        assertTrue(play.isActionable)
        assertEquals("Totals (O/U)", play.marketLabel)
        assertEquals(BookmakerVenue.AZURO, play.bestVenue)
        assertEquals("c1", play.azuroConditionId)
        assertEquals("21", play.azuroOutcomeId)
        assertTrue("Expected positive net EV ~7%", (play.netEvPercent ?: 0.0) > 6.0)
        assertTrue("Expected positive Kelly stake", play.recommendedStakeEur > 5.0)
        assertTrue("Expected duplicate exposure warning", play.hasExistingExposureWarning)

        // Match 2 must NOT be in PLAY NOW (since EU soft books are disabled), only in WATCHLIST
        assertEquals(1, bundle.watchlist.size)
        val watch = bundle.watchlist.first()
        assertFalse(watch.isActionable)
        assertEquals("WATCHLIST", watch.badgeType)
        assertEquals(0.0, watch.recommendedStakeEur, 1e-6)
    }

    @Test
    fun poissonEngine_leagueCalibrationAndCroatianOcrDerivedMatching() {
        // Without O/U 2.5 anchor, Bundesliga prior (3.12 xG) yields higher total implied goals than HNL (2.45 xG)
        val bundes = PoissonDerivedOddsEngine.deriveFrom1x2AndTotals(0.45, 0.27, 0.28, null, "Bundesliga")
        val hnl = PoissonDerivedOddsEngine.deriveFrom1x2AndTotals(0.45, 0.27, 0.28, null, "SuperSport HNL")
        assertTrue(
            "Bundesliga total lambda (${bundes.lambdaHome + bundes.lambdaAway}) should exceed HNL (${hnl.lambdaHome + hnl.lambdaAway})",
            (bundes.lambdaHome + bundes.lambdaAway) > (hnl.lambdaHome + hnl.lambdaAway)
        )
        assertTrue(bundes.calibratedLeagueLabel.contains("Bundesliga"))
        assertTrue(hnl.calibratedLeagueLabel.contains("HNL"))

        // Croatian OCR text fallback matching
        val bttsYes = PoissonDerivedOddsEngine.matchDerivedFairOddsForText(bundes, "Oba daju gol", "DA")
        val bttsNo = PoissonDerivedOddsEngine.matchDerivedFairOddsForText(bundes, "Oba daju gol", "NE")
        val dc1x = PoissonDerivedOddsEngine.matchDerivedFairOddsForText(bundes, "Dupla šansa", "1X")
        val ov35 = PoissonDerivedOddsEngine.matchDerivedFairOddsForText(bundes, "Zbroj golova", "Više od 3.5")
        assertEquals(bundes.bttsYesFairOdds, bttsYes!!, 1e-6)
        assertEquals(bundes.bttsNoFairOdds, bttsNo!!, 1e-6)
        assertEquals(bundes.doubleChance1XFairOdds, dc1x!!, 1e-6)
        assertEquals(bundes.over35FairOdds, ov35!!, 1e-6)
    }

    @Test
    fun altLineDerivedEngine_nbaGaussianAndNhlSkellamCoherent() {
        val nba = AltLineDerivedOddsEngine.deriveGaussian(
            sport = SportType.NBA,
            homeTeam = "Celtics",
            awayTeam = "Lakers",
            homeSpreadPoint = -6.5,
            homeSpreadFairProb = 0.50,
            homeMoneylineFairProb = null,
            totalPoint = 226.5,
            overFairProb = 0.50
        )
        assertNotNull(nba)
        // Implied score ~ 116.5 vs 110.0
        assertEquals(116.5, nba!!.impliedHomeScore, 0.2)
        assertEquals(110.0, nba.impliedAwayScore, 0.2)
        assertEquals(4, nba.altSpreads.size)
        // Easier spread (+delta) must have strictly higher cover probability than harder spread (-delta)
        assertTrue(nba.altSpreads.last().fairProbability > nba.altSpreads.first().fairProbability)

        val nhl = AltLineDerivedOddsEngine.deriveNhlFromProbs(
            homeTeam = "Oilers",
            awayTeam = "Flames",
            homeWinProb = 0.62,
            totalPoint = 6.5,
            overTotalProb = 0.52
        )
        assertTrue(nhl.impliedHomeScore > nhl.impliedAwayScore)
        // Over 4.5 must be more likely than Over 5.5, which is more likely than Over 6.5
        val p45 = nhl.altTotals.first { it.selectionLabel == "Over 4.5" }.fairProbability
        val p55 = nhl.altTotals.first { it.selectionLabel == "Over 5.5" }.fairProbability
        val p65 = nhl.altTotals.first { it.selectionLabel == "Over 6.5" }.fairProbability
        assertTrue(p45 > p55 && p55 > p65)
    }

    @Test
    fun liveInPlayModel_footballLeadRedCardAndNbaClockProjection() {
        val now = System.currentTimeMillis()
        val footballCard = MatchOddsCard(
            eventId = "live_f1",
            sport = SportType.FOOTBALL,
            leagueName = "Premier League",
            homeTeam = "Arsenal",
            awayTeam = "Chelsea",
            commenceTimeEpochMs = now - 4_500_000L,
            fetchedAtEpochMs = now,
            isPropOrNiche = false,
            sharpSourceName = "Pinnacle",
            markets = listOf(
                MarketLine("h2h", "1X2", listOf(
                    OutcomeOdds("Arsenal", null, 2.00, "Pinnacle", 0.48, 2.08),
                    OutcomeOdds("Draw", null, 3.40, "Pinnacle", 0.28, 3.57),
                    OutcomeOdds("Chelsea", null, 4.00, "Pinnacle", 0.24, 4.17)
                ), 3.0, DevigMethod.SHIN, 0.95)
            )
        )

        val liveLead = LiveMatchInfo(
            espnEventId = "e1", espnPath = "soccer/eng.1", leagueLabel = "EPL",
            homeTeam = "Arsenal", awayTeam = "Chelsea",
            homeScore = "1", awayScore = "0", statusClock = "75'",
            isLive = true, isFinished = false,
            stats = listOf(
                LiveStatItem("Shots on Target", "7", "2"),
                LiveStatItem("Possession", "62%", "38%")
            )
        )
        val projLead = LiveInPlayModelEngine.project(footballCard, liveLead)
        assertNotNull(projLead)
        assertTrue("1-0 lead at 75' with 7-2 SOT must give Home > 78% win prob", projLead!!.homeWinProb > 0.78)
        assertEquals(1.0, projLead.homeWinProb + (projLead.drawProb ?: 0.0) + projLead.awayWinProb, 1e-3)
        assertNotNull(projLead.hedgeOrValueSignalHr)

        // Away red card at 30' (0-0) must raise Home win prob vs 11v11
        val liveEven = liveLead.copy(homeScore = "0", awayScore = "0", statusClock = "30'", stats = emptyList())
        val liveAwayRed = liveEven.copy(
            timeline = listOf(LiveTimelineEvent("28'", "RED", "Chelsea", "Red Card"))
        )
        val pNoRed = LiveInPlayModelEngine.project(footballCard, liveEven)!!
        val pWithRed = LiveInPlayModelEngine.project(footballCard, liveAwayRed)!!
        assertTrue("Away red card must raise Home win probability", pWithRed.homeWinProb > pNoRed.homeWinProb + 0.05)
        assertNotNull(pWithRed.redCardNoteHr)

        // NBA Q4 10-point lead with 3 minutes left must give strong win probability
        val nbaCard = footballCard.copy(eventId = "live_nba", sport = SportType.NBA, leagueName = "NBA", homeTeam = "Celtics", awayTeam = "Heat", markets = emptyList())
        val liveNba = LiveMatchInfo(
            espnEventId = "e2", espnPath = "basketball/nba", leagueLabel = "NBA",
            homeTeam = "Celtics", awayTeam = "Heat",
            homeScore = "108", awayScore = "98", statusClock = "Q4 03:00",
            isLive = true, isFinished = false
        )
        val projNba = LiveInPlayModelEngine.project(nbaCard, liveNba)
        assertNotNull(projNba)
        assertTrue("10-pt lead with 3:00 left in Q4 must be > 95% win prob", projNba!!.homeWinProb > 0.95)
    }

    @Test
    fun edgeProfileAndComboBuilder_shrinksClvComputesBrierAndBuildsEvCombo() {
        val now = System.currentTimeMillis()
        // 8 strong +CLV football bets on Azuro + 6 negative-CLV tennis bets
        val history = (1..8).map { i ->
            BetRecord(
                id = i.toLong(), matchName = "F$i", sport = SportType.FOOTBALL, market = "1X2", selection = "Home",
                bookmaker = BookmakerVenue.AZURO, stakeEur = 25.0, rawOdds = 2.15, netEffectiveOdds = 2.15,
                hrMtApplied = false, hrTaxApplied = false, sharpFairOddsAtPlacement = 2.00, closingSharpOdds = 2.02,
                status = if (i <= 5) BetStatus.WON else BetStatus.LOST, createdAtMs = now - i * 86_400_000L
            )
        } + (9..14).map { i ->
            BetRecord(
                id = i.toLong(), matchName = "T$i", sport = SportType.TENNIS, market = "ML", selection = "P1",
                bookmaker = BookmakerVenue.SUPERSPORT, stakeEur = 25.0, rawOdds = 2.00, netEffectiveOdds = 1.81,
                hrMtApplied = true, hrTaxApplied = true, sharpFairOddsAtPlacement = 2.00, closingSharpOdds = 2.00,
                status = if (i <= 10) BetStatus.WON else BetStatus.LOST, createdAtMs = now - i * 86_400_000L
            )
        }

        val profile = EdgeProfileEngine.buildProfile(history)
        assertEquals(14, profile.totalClvBets)
        assertNotNull(profile.brierScore)
        assertNotNull(profile.logLoss)
        assertTrue("Brier score should be in valid (0..0.35) range", profile.brierScore!! in 0.05..0.35)

        val (footDelta, footNote) = EdgeProfileEngine.evaluateNicheAdjustment(profile, SportType.FOOTBALL, BookmakerVenue.AZURO)
        val (tenDelta, tenNote) = EdgeProfileEngine.evaluateNicheAdjustment(profile, SportType.TENNIS, BookmakerVenue.SUPERSPORT)
        assertTrue("Football positive CLV niche should get positive bonus", footDelta > 2.0)
        assertTrue(footNote?.contains("jaka niša") == true)
        assertTrue("Tennis negative CLV niche should get negative penalty", tenDelta < -2.0)
        assertTrue(tenNote?.contains("Oprez") == true)

        // Two distinct +EV Azuro matches -> Simultaneous Kelly scale < 1.0 AND SuggestedCombo created!
        val settings = AppSettings(enabledVenues = setOf(BookmakerVenue.AZURO, BookmakerVenue.POLYMARKET))
        fun evMatch(id: String, h: String, a: String) = MatchOddsCard(
            eventId = id, sport = SportType.FOOTBALL, leagueName = "Premier League",
            homeTeam = h, awayTeam = a, commenceTimeEpochMs = now + 7_200_000L, fetchedAtEpochMs = now,
            isPropOrNiche = false, sharpSourceName = "Pinnacle",
            markets = listOf(
                MarketLine("h2h", "1X2", listOf(
                    OutcomeOdds(h, null, 1.98, "Pinnacle", 0.50, 2.00, azuroDecimalOdds = 2.16, azuroConditionId = "c_$id", azuroOutcomeId = "29"),
                    OutcomeOdds(a, null, 1.98, "Pinnacle", 0.50, 2.00, azuroDecimalOdds = 1.86, azuroConditionId = "c_$id", azuroOutcomeId = "31")
                ), 2.0, DevigMethod.SHIN, 0.95)
            )
        )

        val bundle = TopPicksEngine.buildRecommendations(
            matches = listOf(evMatch("m1", "Arsenal", "Fulham"), evMatch("m2", "Liverpool", "Everton")),
            settings = settings,
            bankrollEur = 1000.0,
            historicalBets = history
        )
        assertEquals(2, bundle.playNow.size)
        assertTrue("Simultaneous Kelly scale should dampen concurrent stakes", bundle.simultaneousKellyScaleApplied < 0.95)
        assertNotNull("Expected 2-leg +EV SuggestedCombo", bundle.suggestedCombo)
        assertEquals(2, bundle.suggestedCombo!!.legs.size)
        assertTrue("Compounded +8% x +8% combo EV should exceed +15%", bundle.suggestedCombo!!.comboNetEvPercent > 15.0)
        assertTrue(bundle.suggestedCombo!!.comboBeatsSingles)
        assertNotNull(bundle.playNow.first().personalEdgeNoteHr)
        // Simultaneous Kelly scaled stake must match reasonHr text
        val firstPick = bundle.playNow.first()
        val expectedRounded = String.format(java.util.Locale.US, "%.0f", firstPick.recommendedStakeEur)
        assertTrue(
            "reasonHr (${firstPick.reasonHr}) must reflect scaled stake €${expectedRounded}",
            firstPick.reasonHr.contains("Kelly ulog: €$expectedRounded")
        )
    }

    @Test
    fun liveInPlayModel_matchesNonStandardHomeAwayDrawOutcomeOrdering() {
        val now = System.currentTimeMillis()
        // Outcomes ordered [Home, Away, Draw] (common on The Odds API) — Draw is at index 2, NOT index 1!
        val card = MatchOddsCard(
            eventId = "live_order",
            sport = SportType.FOOTBALL,
            leagueName = "Premier League",
            homeTeam = "Arsenal",
            awayTeam = "Chelsea",
            commenceTimeEpochMs = now - 4_500_000L,
            fetchedAtEpochMs = now,
            isPropOrNiche = false,
            sharpSourceName = "Pinnacle",
            markets = listOf(
                MarketLine("h2h", "1X2", listOf(
                    OutcomeOdds("Arsenal", null, 1.05, "Pinnacle", 0.78, 1.28),
                    OutcomeOdds("Chelsea", null, 12.0, "Pinnacle", 0.08, 12.50, azuroDecimalOdds = 12.0),
                    OutcomeOdds("Draw", null, 5.50, "Pinnacle", 0.14, 7.14, azuroDecimalOdds = 20.0)
                ), 3.0, DevigMethod.SHIN, 0.95)
            )
        )
        val live = LiveMatchInfo(
            espnEventId = "e_ord", espnPath = "soccer/eng.1", leagueLabel = "EPL",
            homeTeam = "Arsenal", awayTeam = "Chelsea",
            homeScore = "1", awayScore = "0", statusClock = "75'",
            isLive = true, isFinished = false
        )
        val proj = LiveInPlayModelEngine.project(card, live)!!
        // Signal must highlight Draw (true mispricing @ 9.50 vs ~5.5 fair), NOT falsely pair Away @ 12.0 with Draw's prob!
        assertTrue(
            "Expected Draw signal rather than mis-indexed Chelsea signal, got: ${proj.hedgeOrValueSignalHr}",
            proj.hedgeOrValueSignalHr?.contains("Draw") == true
        )
    }

    @Test
    fun nonDomesticSlippageAndVoidClvExclusion_workConsistently() {
        val cloudbetWithFee = CroatianTaxEngine.calculate(
            stakeEur = 100.0,
            rawOdds = 2.04,
            venue = BookmakerVenue.CLOUDBET,
            polymarketSlippagePercent = 2.0
        )
        assertEquals(2.00, cloudbetWithFee.netEffectiveOdds, 1e-6)

        val hedgeWithFee = ArbitrageAndBonusEngine.calculateBonusHedge(
            mode = BonusMode.FREEBET_SNR,
            bonusStakeEur = 50.0,
            backRawOdds = 5.0,
            backVenue = BookmakerVenue.SUPERSPORT,
            backApplyMt = false,
            backApplyTax = true,
            hedgeRawOdds = 1.25,
            hedgeVenue = BookmakerVenue.CLOUDBET,
            hedgeSlippageOrCommissionPercent = 2.0
        )
        val hedgeNoFee = ArbitrageAndBonusEngine.calculateBonusHedge(
            mode = BonusMode.FREEBET_SNR,
            bonusStakeEur = 50.0,
            backRawOdds = 5.0,
            backVenue = BookmakerVenue.SUPERSPORT,
            backApplyMt = false,
            backApplyTax = true,
            hedgeRawOdds = 1.25,
            hedgeVenue = BookmakerVenue.CLOUDBET,
            hedgeSlippageOrCommissionPercent = 0.0
        )
        assertTrue("2% hedge commission must lower guaranteed cash", hedgeWithFee.guaranteedCashProfitEur < hedgeNoFee.guaranteedCashProfitEur)

        // VOID bet must not pollute portfolio avgClvPercent
        val bets = listOf(
            BetRecord(
                id = 1, matchName = "A vs B", sport = SportType.FOOTBALL, market = "1X2", selection = "A",
                bookmaker = BookmakerVenue.AZURO, stakeEur = 50.0, rawOdds = 2.10, netEffectiveOdds = 2.10,
                hrMtApplied = false, hrTaxApplied = false, closingSharpOdds = 2.00, status = BetStatus.WON
            ),
            BetRecord(
                id = 2, matchName = "C vs D", sport = SportType.FOOTBALL, market = "1X2", selection = "C",
                bookmaker = BookmakerVenue.AZURO, stakeEur = 50.0, rawOdds = 1.50, netEffectiveOdds = 1.50,
                hrMtApplied = false, hrTaxApplied = false, closingSharpOdds = 2.00, status = BetStatus.VOID
            )
        )
        val summary = ClvEngine.buildPortfolioSummary(bets, 1000.0)
        assertEquals(5.0, summary.avgClvPercent ?: 0.0, 1e-6)
    }
}

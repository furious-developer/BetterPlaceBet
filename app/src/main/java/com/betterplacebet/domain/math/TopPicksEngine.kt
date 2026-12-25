package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.ParlayLegInput
import com.betterplacebet.domain.model.SuggestedCombo
import com.betterplacebet.domain.model.TopPicksBundle
import com.betterplacebet.domain.model.TopRecommendedPick
import java.util.Locale
import kotlin.math.sqrt

/**
 * Quant Engine v3 Recommendation Router:
 * - Scans ALL markets (1X2/ML, Spreads, Totals, Props — never truncated to first 2).
 * - Evaluates ONLY venues the user actually enabled (Azuro 0%, Polymarket VWAP, Cloudbet/Roobet,
 *   optional EU Soft API books, and HR SuperSport/Favbet net-after-tax targets).
 * - Strictly separates genuine actionable edges (PLAY NOW: ARB, Net +EV, Sharp Steam) from
 *   non-actionable WATCHLIST benchmarks ("Čekaj kvotu") to eliminate forced-action bias.
 * - Computes real Uncertainty-Adjusted & Tilt-Guard Fractional Kelly stakes (€) and flags
 *   duplicate match exposure against open PENDING bets.
 */
object TopPicksEngine {

    private data class ScoredCandidate(
        val score: Double,
        val pick: TopRecommendedPick
    )

    private data class VenueOffer(
        val venue: BookmakerVenue?,
        val venueLabel: String,
        val rawOdds: Double,
        val netEvPercent: Double,
        val recommendedStakeEur: Double
    )

    fun buildRecommendations(
        matches: List<MatchOddsCard>,
        settings: AppSettings,
        bankrollEur: Double = 1000.0,
        openExposureEur: Double = 0.0,
        tiltCooldownActive: Boolean = false,
        pendingBets: List<BetRecord> = emptyList(),
        historicalBets: List<BetRecord> = emptyList(),
        maxPlayNow: Int = 4,
        maxWatchlist: Int = 4
    ): TopPicksBundle {
        if (matches.isEmpty()) return TopPicksBundle()

        val edgeProfile = EdgeProfileEngine.buildProfile(historicalBets)
        val activePendingNorm = pendingBets
            .filter { it.status == BetStatus.PENDING }
            .map { normalizeText(it.matchName) }

        val playNowCandidates = mutableListOf<ScoredCandidate>()
        val watchlistCandidates = mutableListOf<ScoredCandidate>()

        for (card in matches) {
            var bestPlayForMatch: ScoredCandidate? = null
            var bestWatchForMatch: ScoredCandidate? = null

            val hasDuplicateExposure = hasOpenExposureOnMatch(card, activePendingNorm)

            // Scan ALL markets (h2h, spreads, totals, player props)
            for (market in card.markets) {
                val conf = market.consensusConfidence.coerceIn(0.40, 1.0)
                val confPct = (conf * 100.0).toInt().coerceIn(40, 99)
                val vig = market.overroundPercent.coerceAtLeast(0.5)
                val dispersionPct = market.consensusDispersionStdDev * 100.0

                for (out in market.outcomes) {
                    if (out.fairDecimalOdds <= 1.05 || out.fairDecimalOdds > 12.0) continue

                    val hrRefVenue = if (BookmakerVenue.FAVBET in settings.enabledVenues && BookmakerVenue.SUPERSPORT !in settings.enabledVenues) {
                        BookmakerVenue.FAVBET
                    } else {
                        BookmakerVenue.SUPERSPORT
                    }
                    val hrRefMt = if (hrRefVenue == BookmakerVenue.FAVBET) settings.favbetMtDefault else settings.superSportMtDefault
                    val hrRefTax = if (hrRefVenue == BookmakerVenue.FAVBET) settings.favbetTaxDefault else settings.superSportTaxDefault
                    val minHrNetOdds = CroatianTaxEngine.findMinimumRawOddsForTargetNetOdds(
                        targetNetEffectiveOdds = out.fairDecimalOdds,
                        referenceStakeEur = 100.0,
                        venue = hrRefVenue,
                        applyMt = hrRefMt,
                        applyTax = hrRefTax
                    )
                    val minCryptoOdds = (out.fairDecimalOdds * 1.005).coerceAtLeast(1.02)

                    val bestOffer = evaluateBestEnabledOffer(
                        fairProb = out.fairProbability,
                        azuroOdds = out.azuroDecimalOdds,
                        polymarketOdds = out.polymarketDecimalOdds,
                        bestSoftOdds = out.bestSoftOdds,
                        bestSoftBookmaker = out.bestSoftBookmaker,
                        bestSoftBookmakerKey = out.bestSoftBookmakerKey,
                        settings = settings,
                        bankrollEur = bankrollEur,
                        openExposureEur = openExposureEur,
                        marketConfidence = conf,
                        tiltCooldownActive = tiltCooldownActive,
                        duplicateExposure = hasDuplicateExposure
                    )

                    val arbPct = card.polymarketArbPercent?.takeIf { it > 0.3 }
                    val bestCryptoLiveOdds = listOfNotNull(
                        out.azuroDecimalOdds.takeIf { BookmakerVenue.AZURO in settings.enabledVenues },
                        out.polymarketDecimalOdds.takeIf { BookmakerVenue.POLYMARKET in settings.enabledVenues }
                    ).maxOrNull()

                    val steamDropPct = out.previousSharpOdds?.takeIf { it > 1.01 }?.let { prev ->
                        ((prev - out.sharpRawOdds) / prev) * 100.0
                    }

                    val dupNote = if (hasDuplicateExposure) " ⚠️ Već imaš otvorenu okladu na ovaj meč (ulog prepolovljen)." else ""
                    val dispNote = if (dispersionPct >= 1.5) " · Rasipanje sharpova ${fmt(dispersionPct, 1)}%" else ""

                    // 1) Actionable PLAY NOW signals (ARB / Net +EV on enabled venue / Sharp Steam)
                    val actionable = when {
                        arbPct != null && bestCryptoLiveOdds != null && bestCryptoLiveOdds > out.fairDecimalOdds -> {
                            val arbVenue = if (out.azuroDecimalOdds != null && out.azuroDecimalOdds == bestCryptoLiveOdds) {
                                BookmakerVenue.AZURO to "Azuro (0%)"
                            } else {
                                BookmakerVenue.POLYMARKET to "Polymarket"
                            }
                            val stakeEval = EvKellyEngine.evaluate(
                                fairProbability = out.fairProbability,
                                offeredRawOdds = bestCryptoLiveOdds,
                                venue = arbVenue.first,
                                bankrollEur = bankrollEur,
                                kellyMultiplier = settings.kellyMultiplier,
                                maxBetCapPercent = settings.maxBetCapPercent,
                                polymarketSlippagePercent = if (arbVenue.first == BookmakerVenue.POLYMARKET) settings.polymarketSlippagePercent else 0.0,
                                marketConfidenceScore = conf,
                                currentOpenExposureEur = openExposureEur,
                                maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                                tiltCooldownActive = tiltCooldownActive
                            )
                            val adjStake = if (hasDuplicateExposure) stakeEval.recommendedStake * 0.5 else stakeEval.recommendedStake
                            val score = 220.0 + arbPct * 20.0 + confPct * 0.2 - dispersionPct * 3.0
                            val txt = "ARB +${fmt(arbPct, 2)}% · ${arbVenue.second} nudi ${fmt(bestCryptoLiveOdds)} vs fair ${fmt(out.fairDecimalOdds)} (0% HR porez).$dispNote$dupNote"
                            ScoredCandidate(
                                score = score,
                                pick = TopRecommendedPick(
                                    rank = 0,
                                    eventId = card.eventId,
                                    sport = card.sport,
                                    leagueName = card.leagueName,
                                    matchTitle = card.matchTitle,
                                    marketLabel = market.marketLabel,
                                    recommendedSelection = out.name,
                                    badgeLabel = "ARB +${fmt(arbPct, 1)}%",
                                    badgeType = "ARB",
                                    isActionable = true,
                                    bestVenue = arbVenue.first,
                                    bestVenueLabel = arbVenue.second,
                                    fairDecimalOdds = out.fairDecimalOdds,
                                    referenceOdds = bestCryptoLiveOdds,
                                    minEvOddsCrypto = minCryptoOdds,
                                    minEvOddsHrNet = minHrNetOdds,
                                    evPercentCrypto = stakeEval.evPercent,
                                    netEvPercent = stakeEval.evPercent,
                                    recommendedStakeEur = adjStake,
                                    confidencePercent = confPct,
                                    dispersionPercent = dispersionPct,
                                    hasExistingExposureWarning = hasDuplicateExposure,
                                    azuroConditionId = out.azuroConditionId,
                                    azuroOutcomeId = out.azuroOutcomeId,
                                    reasonHr = txt,
                                    commenceTimeEpochMs = card.commenceTimeEpochMs,
                                    isLive = card.liveInfo?.isLive == true
                                )
                            )
                        }

                        bestOffer != null && bestOffer.netEvPercent >= 1.5 -> {
                            val (nicheBonus, nicheNote) = EdgeProfileEngine.evaluateNicheAdjustment(edgeProfile, card.sport, bestOffer.venue)
                            val score = 100.0 + bestOffer.netEvPercent * 9.0 + confPct * 0.28 - vig * 0.5 - dispersionPct * 4.0 + nicheBonus
                            val stakeStr = if (bestOffer.recommendedStakeEur >= 1.0) {
                                " · Kelly ulog: €${fmt(bestOffer.recommendedStakeEur, 0)}"
                            } else ""
                            val txt = "+${fmt(bestOffer.netEvPercent, 1)}% neto EV na ${bestOffer.venueLabel} (${fmt(bestOffer.rawOdds)} vs fair ${fmt(out.fairDecimalOdds)}, ${settings.devigMethod.label})$stakeStr.$dispNote$dupNote"
                            ScoredCandidate(
                                score = score,
                                pick = TopRecommendedPick(
                                    rank = 0,
                                    eventId = card.eventId,
                                    sport = card.sport,
                                    leagueName = card.leagueName,
                                    matchTitle = card.matchTitle,
                                    marketLabel = market.marketLabel,
                                    recommendedSelection = out.name,
                                    badgeLabel = "+${fmt(bestOffer.netEvPercent, 1)}% EV",
                                    badgeType = "EV",
                                    isActionable = true,
                                    bestVenue = bestOffer.venue,
                                    bestVenueLabel = bestOffer.venueLabel,
                                    fairDecimalOdds = out.fairDecimalOdds,
                                    referenceOdds = bestOffer.rawOdds,
                                    minEvOddsCrypto = minCryptoOdds,
                                    minEvOddsHrNet = minHrNetOdds,
                                    evPercentCrypto = bestOffer.netEvPercent,
                                    netEvPercent = bestOffer.netEvPercent,
                                    recommendedStakeEur = bestOffer.recommendedStakeEur,
                                    confidencePercent = confPct,
                                    dispersionPercent = dispersionPct,
                                    hasExistingExposureWarning = hasDuplicateExposure,
                                    personalEdgeNoteHr = nicheNote,
                                    azuroConditionId = out.azuroConditionId,
                                    azuroOutcomeId = out.azuroOutcomeId,
                                    reasonHr = txt,
                                    commenceTimeEpochMs = card.commenceTimeEpochMs,
                                    isLive = card.liveInfo?.isLive == true
                                )
                            )
                        }

                        out.isSteamMove && steamDropPct != null && steamDropPct >= 4.0 -> {
                            val velocityBonus = (out.steamVelocityPctPerHour ?: 0.0).coerceAtMost(10.0) * 1.5
                            val score = 75.0 + steamDropPct * 4.5 + velocityBonus + confPct * 0.2 - dispersionPct * 2.5
                            val prev = out.previousSharpOdds ?: out.sharpRawOdds
                            val velLabel = out.steamVelocityPctPerHour?.let { " (${fmt(it, 1)}%/h)" }.orEmpty()
                            val txt = "Sharp Steam 📉 (${fmt(prev)} → ${fmt(out.sharpRawOdds)}, -${fmt(steamDropPct, 1)}%$velLabel) na ${out.sharpBookmaker}. Ako Azuro/kripto kasni iznad ${fmt(minCryptoOdds)} ili SS/Favbet ≥ ${fmt(minHrNetOdds)}, imaš jak +EV.$dupNote"
                            ScoredCandidate(
                                score = score,
                                pick = TopRecommendedPick(
                                    rank = 0,
                                    eventId = card.eventId,
                                    sport = card.sport,
                                    leagueName = card.leagueName,
                                    matchTitle = card.matchTitle,
                                    marketLabel = market.marketLabel,
                                    recommendedSelection = out.name,
                                    badgeLabel = "STEAM -${fmt(steamDropPct, 0)}%",
                                    badgeType = "STEAM",
                                    isActionable = true,
                                    bestVenue = bestOffer?.venue ?: preferredDefaultVenue(settings),
                                    bestVenueLabel = "Provjeri ${preferredVenuesSummary(settings)}",
                                    fairDecimalOdds = out.fairDecimalOdds,
                                    referenceOdds = bestOffer?.rawOdds ?: out.sharpRawOdds,
                                    minEvOddsCrypto = minCryptoOdds,
                                    minEvOddsHrNet = minHrNetOdds,
                                    evPercentCrypto = bestOffer?.netEvPercent,
                                    netEvPercent = bestOffer?.netEvPercent,
                                    recommendedStakeEur = bestOffer?.recommendedStakeEur ?: 0.0,
                                    confidencePercent = confPct,
                                    dispersionPercent = dispersionPct,
                                    hasExistingExposureWarning = hasDuplicateExposure,
                                    azuroConditionId = out.azuroConditionId,
                                    azuroOutcomeId = out.azuroOutcomeId,
                                    reasonHr = txt,
                                    commenceTimeEpochMs = card.commenceTimeEpochMs,
                                    isLive = card.liveInfo?.isLive == true
                                )
                            )
                        }

                        else -> null
                    }

                    if (actionable != null) {
                        if (bestPlayForMatch == null || actionable.score > bestPlayForMatch.score) {
                            bestPlayForMatch = actionable
                        }
                    } else {
                        // 2) WATCHLIST benchmark candidate (no immediate edge yet — explicit target odds)
                        val balanceBonus = if (out.fairDecimalOdds in 1.55..3.10) 18.0 else 6.0
                        val vigBonus = (8.0 - vig).coerceIn(0.0, 8.0) * 2.5
                        val watchScore = 30.0 + balanceBonus + vigBonus + confPct * 0.35 - dispersionPct * 3.0 +
                            (if (card.liveInfo?.isLive == true) 5.0 else 0.0)
                        val txt = "Nema +EV još — sharp konsenzus $confPct% (vig ${fmt(vig, 1)}%$dispNote). Čekaj kvotu ≥ ${fmt(minCryptoOdds)} na Azuro/Polymarket ili ≥ ${fmt(minHrNetOdds)} na SS/Favbet."
                        val watchCand = ScoredCandidate(
                            score = watchScore,
                            pick = TopRecommendedPick(
                                rank = 0,
                                eventId = card.eventId,
                                sport = card.sport,
                                leagueName = card.leagueName,
                                matchTitle = card.matchTitle,
                                marketLabel = market.marketLabel,
                                recommendedSelection = out.name,
                                badgeLabel = "ČEKAJ ≥${fmt(minCryptoOdds)}",
                                badgeType = "WATCHLIST",
                                isActionable = false,
                                bestVenue = preferredDefaultVenue(settings),
                                bestVenueLabel = "Ciljana kvota",
                                fairDecimalOdds = out.fairDecimalOdds,
                                referenceOdds = out.azuroDecimalOdds ?: out.polymarketDecimalOdds ?: out.sharpRawOdds,
                                minEvOddsCrypto = minCryptoOdds,
                                minEvOddsHrNet = minHrNetOdds,
                                evPercentCrypto = bestOffer?.netEvPercent,
                                netEvPercent = bestOffer?.netEvPercent,
                                recommendedStakeEur = 0.0,
                                confidencePercent = confPct,
                                dispersionPercent = dispersionPct,
                                hasExistingExposureWarning = hasDuplicateExposure,
                                azuroConditionId = out.azuroConditionId,
                                azuroOutcomeId = out.azuroOutcomeId,
                                reasonHr = txt,
                                commenceTimeEpochMs = card.commenceTimeEpochMs,
                                isLive = card.liveInfo?.isLive == true
                            )
                        )
                        if (bestWatchForMatch == null || watchCand.score > bestWatchForMatch.score) {
                            bestWatchForMatch = watchCand
                        }
                    }
                }
            }

            if (bestPlayForMatch != null) {
                playNowCandidates.add(bestPlayForMatch)
            } else if (bestWatchForMatch != null) {
                watchlistCandidates.add(bestWatchForMatch)
            }
        }

        val rawPlay = playNowCandidates
            .sortedByDescending { it.score }
            .take(maxPlayNow)

        // Simultaneous Kelly Scaling: gently dampens stakes when placing N>=2 concurrent slate bets
        val simCount = rawPlay.count { it.pick.recommendedStakeEur > 0.0 }
        val simScale = if (simCount >= 2) (1.0 / sqrt(1.0 + 0.25 * (simCount - 1))).coerceIn(0.55, 1.0) else 1.0

        val rankedPlay = rawPlay.mapIndexed { idx, sc ->
            val scaledStake = sc.pick.recommendedStakeEur * simScale
            val updatedReason = if (simScale < 0.999 && sc.pick.recommendedStakeEur >= 1.0) {
                sc.pick.reasonHr.replace(
                    Regex("""Kelly ulog: €\d+"""),
                    "Kelly ulog: €${fmt(scaledStake, 0)}"
                )
            } else {
                sc.pick.reasonHr
            }
            sc.pick.copy(rank = idx + 1, recommendedStakeEur = scaledStake, reasonHr = updatedReason)
        }

        val rankedWatch = watchlistCandidates
            .sortedByDescending { it.score }
            .take(maxWatchlist)
            .mapIndexed { idx, sc -> sc.pick.copy(rank = idx + 1) }

        val combo = buildSuggestedEvCombo(
            playNow = rankedPlay,
            settings = settings,
            bankrollEur = bankrollEur,
            openExposureEur = openExposureEur,
            tiltCooldownActive = tiltCooldownActive
        )

        return TopPicksBundle(
            playNow = rankedPlay,
            watchlist = rankedWatch,
            suggestedCombo = combo,
            simultaneousKellyScaleApplied = simScale
        )
    }

    /**
     * Automatically builds the strongest 2-to-3 leg +EV Parlay / Combo from distinct PLAY NOW edges
     * and compares net compounded EV against equal-split singles.
     */
    private fun buildSuggestedEvCombo(
        playNow: List<TopRecommendedPick>,
        settings: AppSettings,
        bankrollEur: Double,
        openExposureEur: Double,
        tiltCooldownActive: Boolean
    ): SuggestedCombo? {
        val eligible = playNow
            .filter { (it.netEvPercent ?: 0.0) >= 1.5 && it.referenceOdds > 1.05 && it.fairDecimalOdds > 1.05 }
            .distinctBy { it.eventId }
            .take(3)
        if (eligible.size < 2) return null

        val comboVenue = if (BookmakerVenue.AZURO in settings.enabledVenues) BookmakerVenue.AZURO
        else preferredDefaultVenue(settings)

        val legs = eligible.map {
            ParlayLegInput(
                label = "${it.matchTitle}: ${it.recommendedSelection}",
                fairOdds = it.fairDecimalOdds,
                offeredRawOdds = it.referenceOdds
            )
        }
        val comboApplyMt = when (comboVenue) {
            BookmakerVenue.SUPERSPORT -> settings.superSportMtDefault
            BookmakerVenue.FAVBET -> settings.favbetMtDefault
            else -> false
        }
        val comboApplyTax = when (comboVenue) {
            BookmakerVenue.SUPERSPORT -> settings.superSportTaxDefault
            BookmakerVenue.FAVBET -> settings.favbetTaxDefault
            else -> false
        }
        val comboSlippage = if (comboVenue == BookmakerVenue.POLYMARKET) settings.polymarketSlippagePercent else 0.0
        val eval = LiveHedgeAndParlayEngine.evaluateParlayVsSingles(
            legs = legs,
            totalStakeEur = 100.0,
            venue = comboVenue,
            applyMt = comboApplyMt,
            applyTax = comboApplyTax,
            polymarketSlippagePercent = comboSlippage
        )
        if (eval.parlayEvPercent <= 0.5) return null

        // Use half of normal Kelly multiplier for combos due to higher parlay variance
        val comboKelly = EvKellyEngine.evaluate(
            fairProbability = eval.combinedFairProbability,
            offeredRawOdds = eval.combinedRawOdds,
            venue = comboVenue,
            bankrollEur = bankrollEur,
            kellyMultiplier = (settings.kellyMultiplier * 0.5).coerceAtLeast(0.05),
            maxBetCapPercent = (settings.maxBetCapPercent * 0.65).coerceAtLeast(0.5),
            applyMt = comboApplyMt,
            applyTax = comboApplyTax,
            polymarketSlippagePercent = comboSlippage,
            marketConfidenceScore = eligible.map { it.confidencePercent / 100.0 }.average(),
            currentOpenExposureEur = openExposureEur,
            maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
            tiltCooldownActive = tiltCooldownActive
        )

        val verdict = if (eval.parlayIsBetterThanSingles) {
            "Kombo (+${fmt(eval.parlayEvPercent, 1)}% EV) matematički nadmašuje singlove (+${fmt(eval.singlesAvgEvPercent, 1)}%) na ${comboVenue.displayName}!"
        } else {
            "Singlovi imaju nižu varijancu, ali kombo i dalje drži +${fmt(eval.parlayEvPercent, 1)}% EV @ ${fmt(eval.combinedRawOdds)}."
        }

        return SuggestedCombo(
            legs = eligible,
            venue = comboVenue,
            combinedOdds = eval.combinedRawOdds,
            combinedFairOdds = eval.combinedFairOdds,
            comboNetEvPercent = eval.parlayEvPercent,
            singlesAvgEvPercent = eval.singlesAvgEvPercent,
            comboBeatsSingles = eval.parlayIsBetterThanSingles,
            recommendedStakeEur = comboKelly.recommendedStake,
            summaryHr = verdict
        )
    }

    /** Backwards-compatible wrapper returning combined top picks (Play Now first, then Watchlist). */
    fun selectTop4Picks(
        matches: List<MatchOddsCard>,
        settings: AppSettings,
        maxCount: Int = 4
    ): List<TopRecommendedPick> {
        val bundle = buildRecommendations(matches, settings, maxPlayNow = maxCount, maxWatchlist = maxCount)
        return (bundle.playNow + bundle.watchlist).take(maxCount)
    }

    private fun evaluateBestEnabledOffer(
        fairProb: Double,
        azuroOdds: Double?,
        polymarketOdds: Double?,
        bestSoftOdds: Double?,
        bestSoftBookmaker: String?,
        bestSoftBookmakerKey: String?,
        settings: AppSettings,
        bankrollEur: Double,
        openExposureEur: Double,
        marketConfidence: Double,
        tiltCooldownActive: Boolean,
        duplicateExposure: Boolean
    ): VenueOffer? {
        val offers = mutableListOf<VenueOffer>()
        val enabled = settings.enabledVenues

        fun addVenueQuote(venue: BookmakerVenue, label: String, rawOdds: Double, slippagePct: Double = 0.0) {
            val eval = EvKellyEngine.evaluate(
                fairProbability = fairProb,
                offeredRawOdds = rawOdds,
                venue = venue,
                bankrollEur = bankrollEur,
                kellyMultiplier = settings.kellyMultiplier,
                maxBetCapPercent = settings.maxBetCapPercent,
                applyMt = when (venue) {
                    BookmakerVenue.SUPERSPORT -> settings.superSportMtDefault
                    BookmakerVenue.FAVBET -> settings.favbetMtDefault
                    else -> false
                },
                applyTax = when (venue) {
                    BookmakerVenue.SUPERSPORT -> settings.superSportTaxDefault
                    BookmakerVenue.FAVBET -> settings.favbetTaxDefault
                    else -> false
                },
                polymarketSlippagePercent = slippagePct,
                marketConfidenceScore = marketConfidence,
                currentOpenExposureEur = openExposureEur,
                maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                tiltCooldownActive = tiltCooldownActive
            )
            val adjStake = if (duplicateExposure) eval.recommendedStake * 0.5 else eval.recommendedStake
            offers.add(
                VenueOffer(
                    venue = venue,
                    venueLabel = label,
                    rawOdds = rawOdds,
                    netEvPercent = eval.evPercent,
                    recommendedStakeEur = adjStake
                )
            )
        }

        if (BookmakerVenue.AZURO in enabled && azuroOdds != null && azuroOdds > 1.01) {
            addVenueQuote(BookmakerVenue.AZURO, "Azuro (0%)", azuroOdds)
        }

        if (BookmakerVenue.POLYMARKET in enabled && polymarketOdds != null && polymarketOdds > 1.01) {
            addVenueQuote(
                BookmakerVenue.POLYMARKET,
                "Polymarket",
                polymarketOdds,
                slippagePct = settings.polymarketSlippagePercent
            )
        }

        if (bestSoftOdds != null && bestSoftOdds > 1.01) {
            val keyLower = bestSoftBookmakerKey?.lowercase().orEmpty()
            val isCloudbet = keyLower == "cloudbet" || bestSoftBookmaker.orEmpty().contains("cloudbet", ignoreCase = true)
            if (isCloudbet && BookmakerVenue.CLOUDBET in enabled) {
                addVenueQuote(BookmakerVenue.CLOUDBET, "Cloudbet (0%)", bestSoftOdds)
            } else if (settings.includeEuOddsApiSoftBooks) {
                val eval = EvKellyEngine.evaluate(
                    fairProbability = fairProb,
                    offeredRawOdds = bestSoftOdds,
                    venue = BookmakerVenue.CLOUDBET, // 0% HR tax EU/offshore quote calculation
                    bankrollEur = bankrollEur,
                    kellyMultiplier = settings.kellyMultiplier,
                    maxBetCapPercent = settings.maxBetCapPercent,
                    applyMt = false,
                    applyTax = false,
                    polymarketSlippagePercent = 0.0,
                    marketConfidenceScore = marketConfidence,
                    currentOpenExposureEur = openExposureEur,
                    maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                    tiltCooldownActive = tiltCooldownActive
                )
                val adjStake = if (duplicateExposure) eval.recommendedStake * 0.5 else eval.recommendedStake
                offers.add(
                    VenueOffer(
                        venue = if (isCloudbet) BookmakerVenue.CLOUDBET else null,
                        venueLabel = bestSoftBookmaker ?: "EU Soft",
                        rawOdds = bestSoftOdds,
                        netEvPercent = eval.evPercent,
                        recommendedStakeEur = adjStake
                    )
                )
            }
        }

        return offers.maxByOrNull { it.netEvPercent }
    }

    private fun hasOpenExposureOnMatch(card: MatchOddsCard, pendingMatchTitlesNorm: List<String>): Boolean {
        if (pendingMatchTitlesNorm.isEmpty()) return false
        val homeNorm = normalizeText(card.homeTeam)
        val awayNorm = normalizeText(card.awayTeam)
        val homeToken = homeNorm.split(" ").firstOrNull { it.length >= 4 } ?: homeNorm
        val awayToken = awayNorm.split(" ").firstOrNull { it.length >= 4 } ?: awayNorm
        return pendingMatchTitlesNorm.any { p ->
            (homeToken.length >= 4 && p.contains(homeToken)) &&
                (awayToken.length >= 4 && p.contains(awayToken))
        }
    }

    private fun preferredDefaultVenue(settings: AppSettings): BookmakerVenue = when {
        BookmakerVenue.AZURO in settings.enabledVenues -> BookmakerVenue.AZURO
        BookmakerVenue.POLYMARKET in settings.enabledVenues -> BookmakerVenue.POLYMARKET
        BookmakerVenue.CLOUDBET in settings.enabledVenues -> BookmakerVenue.CLOUDBET
        BookmakerVenue.SUPERSPORT in settings.enabledVenues -> BookmakerVenue.SUPERSPORT
        BookmakerVenue.FAVBET in settings.enabledVenues -> BookmakerVenue.FAVBET
        else -> BookmakerVenue.AZURO
    }

    private fun preferredVenuesSummary(settings: AppSettings): String =
        settings.enabledVenues.take(3).joinToString("/") { it.shortCode }.ifBlank { "Azuro/SS" }

    private fun normalizeText(s: String): String =
        s.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun fmt(v: Double, decimals: Int = 2): String =
        String.format(Locale.US, "%.${decimals}f", v)
}

package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.TopRecommendedPick
import java.util.Locale

/**
 * Pure-Kotlin quantitative ranking engine that selects up to 4 top distinct matches
 * from the active feed and generates concise Croatian rationales explaining WHY
 * each selection represents mathematical value (Arbitrage, +EV outlier, Sharp Steam,
 * or High-Confidence Low-Vig Sharp benchmark).
 */
object TopPicksEngine {

    private data class ScoredCandidate(
        val score: Double,
        val pick: TopRecommendedPick
    )

    fun selectTop4Picks(
        matches: List<MatchOddsCard>,
        settings: AppSettings,
        maxCount: Int = 4
    ): List<TopRecommendedPick> {
        if (matches.isEmpty()) return emptyList()

        val candidates = mutableListOf<ScoredCandidate>()

        for (card in matches) {
            var bestForMatch: ScoredCandidate? = null

            for (market in card.markets.take(2)) {
                val confPct = (market.consensusConfidence * 100.0).toInt().coerceIn(50, 99)
                val vig = market.overroundPercent.coerceAtLeast(0.5)

                for (out in market.outcomes) {
                    if (out.fairDecimalOdds <= 1.05 || out.fairDecimalOdds > 12.0) continue

                    val bestCryptoOdds = listOfNotNull(out.bestSoftOdds, out.polymarketDecimalOdds).maxOrNull()
                    val evCrypto = bestCryptoOdds?.let { (out.fairProbability * it - 1.0) * 100.0 }
                    val minHrNetOdds = CroatianTaxEngine.findMinimumRawOddsForTargetNetOdds(
                        targetNetEffectiveOdds = out.fairDecimalOdds,
                        referenceStakeEur = 100.0,
                        venue = BookmakerVenue.SUPERSPORT,
                        applyMt = settings.superSportMtDefault,
                        applyTax = settings.superSportTaxDefault
                    )
                    val minCryptoOdds = (out.fairDecimalOdds * 1.005).coerceAtLeast(1.02)

                    val arbPct = card.polymarketArbPercent?.takeIf { it > 0.3 }
                    val steamDropPct = out.previousSharpOdds?.takeIf { it > 1.01 }?.let { prev ->
                        ((prev - out.sharpRawOdds) / prev) * 100.0
                    }

                    val (score, badgeLabel, badgeType, refOdds, reasonHr) = when {
                        arbPct != null && out.polymarketDecimalOdds != null && out.polymarketDecimalOdds > out.fairDecimalOdds -> {
                            val s = 220.0 + arbPct * 20.0 + confPct * 0.2
                            val txt = "ARB +${fmt(arbPct, 2)}% (Polymarket vs Sharp) · Polymarket nudi ${fmt(out.polymarketDecimalOdds)} dok je no-vig fair ${fmt(out.fairDecimalOdds)} — čist matematički rub bez ovisnosti o ishodu."
                            Quint(s, "ARB +${fmt(arbPct, 1)}%", "ARB", out.polymarketDecimalOdds, txt)
                        }
                        evCrypto != null && evCrypto >= 1.5 -> {
                            val s = 90.0 + evCrypto * 8.0 + confPct * 0.25 - vig * 0.5
                            val bookLabel = out.bestSoftBookmaker ?: "Polymarket/Kripto"
                            val txt = "+${fmt(evCrypto, 1)}% EV na $bookLabel (${fmt(bestCryptoOdds)} vs fair ${fmt(out.fairDecimalOdds)}, ${settings.devigMethod.label} devig). Na Azuro/kripto 0% poreza je profitabilno već od ${fmt(minCryptoOdds)}, a na SS/Favbet traži ≥ ${fmt(minHrNetOdds)}."
                            Quint(s, "+${fmt(evCrypto, 1)}% EV", "EV", bestCryptoOdds, txt)
                        }
                        out.isSteamMove && steamDropPct != null && steamDropPct >= 4.0 -> {
                            val s = 75.0 + steamDropPct * 4.5 + confPct * 0.2
                            val prev = out.previousSharpOdds ?: out.sharpRawOdds
                            val txt = "Sharp Steam 📉 (${fmt(prev)} → ${fmt(out.sharpRawOdds)}, -${fmt(steamDropPct, 1)}%) na ${out.sharpBookmaker}. Pametni novac snažno ruši kvotu — ako domaća kladionica ili Azuro kasni iznad ${fmt(minCryptoOdds)} (HR ≥ ${fmt(minHrNetOdds)}), imaš jak +EV."
                            Quint(s, "STEAM -${fmt(steamDropPct, 0)}%", "STEAM", out.sharpRawOdds, txt)
                        }
                        else -> {
                            // Sharp benchmark: prefer balanced odds (1.55..3.10), low overround, high consensus confidence
                            val balanceBonus = if (out.fairDecimalOdds in 1.55..3.10) 18.0 else 6.0
                            val vigBonus = (8.0 - vig).coerceIn(0.0, 8.0) * 2.5
                            val s = 30.0 + balanceBonus + vigBonus + confPct * 0.35 + (if (card.liveInfo?.isLive == true) 5.0 else 0.0)
                            val txt = "Visoki sharp konsenzus ($confPct%, vig samo ${fmt(vig, 1)}%, ${card.sharpSourceName}). Fair kvota je ${fmt(out.fairDecimalOdds)} (${fmt(out.fairProbability * 100.0, 0)}%) — igraj na Azuro/kripto iznad ${fmt(minCryptoOdds)} (0% porez) ili na SS/Favbet iznad ${fmt(minHrNetOdds)}."
                            Quint(s, "SHARP $confPct%", "SHARP", out.sharpRawOdds, txt)
                        }
                    }

                    val candidate = ScoredCandidate(
                        score = score,
                        pick = TopRecommendedPick(
                            rank = 0,
                            eventId = card.eventId,
                            sport = card.sport,
                            leagueName = card.leagueName,
                            matchTitle = card.matchTitle,
                            marketLabel = market.marketLabel,
                            recommendedSelection = out.name,
                            badgeLabel = badgeLabel,
                            badgeType = badgeType,
                            fairDecimalOdds = out.fairDecimalOdds,
                            referenceOdds = refOdds,
                            minEvOddsCrypto = minCryptoOdds,
                            minEvOddsHrNet = minHrNetOdds,
                            evPercentCrypto = evCrypto,
                            confidencePercent = confPct,
                            reasonHr = reasonHr,
                            commenceTimeEpochMs = card.commenceTimeEpochMs,
                            isLive = card.liveInfo?.isLive == true
                        )
                    )

                    if (bestForMatch == null || candidate.score > bestForMatch.score) {
                        bestForMatch = candidate
                    }
                }
            }

            if (bestForMatch != null) {
                candidates.add(bestForMatch)
            }
        }

        return candidates
            .sortedByDescending { it.score }
            .take(maxCount)
            .mapIndexed { idx, sc -> sc.pick.copy(rank = idx + 1) }
    }

    private data class Quint(
        val score: Double,
        val badgeLabel: String,
        val badgeType: String,
        val refOdds: Double,
        val reasonHr: String
    )

    private fun fmt(v: Double, decimals: Int = 2): String =
        String.format(Locale.US, "%.${decimals}f", v)
}

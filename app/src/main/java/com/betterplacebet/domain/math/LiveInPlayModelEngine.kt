package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.LiveInPlayProjection
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.SportType
import java.util.Locale
import kotlin.math.sqrt

/**
 * Zero-API-cost Live In-Play Predictive Engine powered by free ESPN scoreboard & boxscore stats.
 * Combines pre-match sharp/Poisson/Gaussian priors with live score, clock remaining, red cards,
 * and live shots-on-target / possession momentum to produce live fair probabilities & hedge alerts.
 */
object LiveInPlayModelEngine {

    fun project(card: MatchOddsCard, liveInfo: LiveMatchInfo?): LiveInPlayProjection? {
        if (liveInfo == null || (!liveInfo.isLive && !liveInfo.isFinished)) return null
        val homeScore = liveInfo.homeScore.trim().toIntOrNull() ?: return null
        val awayScore = liveInfo.awayScore.trim().toIntOrNull() ?: return null

        return when (card.sport) {
            SportType.FOOTBALL -> projectFootball(card, liveInfo, homeScore, awayScore)
            SportType.NBA, SportType.NFL, SportType.NHL -> projectClockedSport(card, liveInfo, homeScore, awayScore)
            else -> null
        }
    }

    fun projectFootball(
        card: MatchOddsCard,
        liveInfo: LiveMatchInfo,
        homeScore: Int,
        awayScore: Int
    ): LiveInPlayProjection {
        val derivedPre = PoissonDerivedOddsEngine.deriveForCard(card)
        val cal = PoissonDerivedOddsEngine.calibrationForLeague(card.leagueName)
        val preLH = derivedPre?.lambdaHome ?: (cal.avgTotalGoals * 0.54)
        val preLA = derivedPre?.lambdaAway ?: (cal.avgTotalGoals * 0.46)

        val minute = if (liveInfo.isFinished) 90 else parseFootballMinute(liveInfo.statusClock)
        val remFrac = if (liveInfo.isFinished) 0.0 else ((90.0 - minute) / 90.0).coerceIn(0.015, 1.0)

        // Extract live ESPN stats for Bayesian momentum & red-card adjustment
        val (hSot, aSot) = extractStatPair(liveInfo, "shots on target", "shotsontarget", "on target")
        val (hShots, aShots) = extractStatPair(liveInfo, "total shots", "shots")
        val (hPoss, aPoss) = extractStatPair(liveInfo, "possession")
        val (hRedStat, aRedStat) = extractStatPair(liveInfo, "red card")

        var hReds = hRedStat?.toInt() ?: 0
        var aReds = aRedStat?.toInt() ?: 0
        if (hReds == 0 && aReds == 0) {
            liveInfo.timeline.filter { it.type == "RED" }.forEach { ev ->
                if (ev.team.contains(card.homeTeam, true) || card.homeTeam.contains(ev.team, true)) hReds++
                else if (ev.team.contains(card.awayTeam, true) || card.awayTeam.contains(ev.team, true)) aReds++
            }
        }

        // Red card impact: ~-22% attack & +24% opponent attack per man down
        var homeMult = 1.0
        var awayMult = 1.0
        val redDiff = aReds - hReds // positive = Home has man advantage
        if (redDiff > 0) {
            homeMult *= (1.0 + 0.24 * redDiff).coerceAtMost(1.55)
            awayMult *= (1.0 - 0.22 * redDiff).coerceAtLeast(0.55)
        } else if (redDiff < 0) {
            val disadv = -redDiff
            homeMult *= (1.0 - 0.22 * disadv).coerceAtLeast(0.55)
            awayMult *= (1.0 + 0.24 * disadv).coerceAtMost(1.55)
        }

        // Live shots-on-target & possession dominance (bounded [0.75..1.30] so early noise stays controlled)
        val momentumSignals = mutableListOf<String>()
        val elapsedWeight = (minute / 60.0).coerceIn(0.15, 1.0)
        if (hSot != null && aSot != null && (hSot + aSot) >= 3.0) {
            val sotDiff = (hSot - aSot) / (hSot + aSot + 2.0)
            homeMult *= (1.0 + sotDiff * 0.28 * elapsedWeight).coerceIn(0.78, 1.28)
            awayMult *= (1.0 - sotDiff * 0.28 * elapsedWeight).coerceIn(0.78, 1.28)
            momentumSignals.add("Udarci u okvir ${hSot.toInt()}-${aSot.toInt()}")
        } else if (hShots != null && aShots != null && (hShots + aShots) >= 5.0) {
            val shDiff = (hShots - aShots) / (hShots + aShots + 3.0)
            homeMult *= (1.0 + shDiff * 0.20 * elapsedWeight).coerceIn(0.82, 1.22)
            awayMult *= (1.0 - shDiff * 0.20 * elapsedWeight).coerceIn(0.82, 1.22)
            momentumSignals.add("Udarci ${hShots.toInt()}-${aShots.toInt()}")
        }
        if (hPoss != null && aPoss != null && (hPoss + aPoss) > 50.0) {
            val possEdge = ((hPoss - 50.0) / 50.0).coerceIn(-0.4, 0.4)
            homeMult *= (1.0 + possEdge * 0.12 * elapsedWeight)
            awayMult *= (1.0 - possEdge * 0.12 * elapsedWeight)
            momentumSignals.add("Posjed ${hPoss.toInt()}%-${aPoss.toInt()}%")
        }

        // Score-state game dynamics: trailing team pushes forward slightly in 2nd half
        if (minute >= 55 && homeScore != awayScore) {
            if (homeScore < awayScore) {
                homeMult *= 1.07
                awayMult *= 1.04 // counter-attack space
            } else {
                awayMult *= 1.07
                homeMult *= 1.04
            }
        }

        val remLH = (preLH * remFrac * homeMult).coerceAtLeast(0.005)
        val remLA = (preLA * remFrac * awayMult).coerceAtLeast(0.005)

        var pHomeWin = 0.0
        var pDraw = 0.0
        var pAwayWin = 0.0
        var pNext05 = 0.0
        var pNext15 = 0.0

        if (liveInfo.isFinished) {
            when {
                homeScore > awayScore -> pHomeWin = 1.0
                homeScore == awayScore -> pDraw = 1.0
                else -> pAwayWin = 1.0
            }
        } else {
            val matrix = PoissonDerivedOddsEngine.buildDixonColesMatrix(remLH, remLA, cal.dixonColesRho * remFrac)
            for (dh in 0..8) {
                for (da in 0..8) {
                    val p = matrix[dh][da]
                    val finalH = homeScore + dh
                    val finalA = awayScore + da
                    when {
                        finalH > finalA -> pHomeWin += p
                        finalH == finalA -> pDraw += p
                        else -> pAwayWin += p
                    }
                    if (dh + da >= 1) pNext05 += p
                    if (dh + da >= 2) pNext15 += p
                }
            }
        }

        val sum = (pHomeWin + pDraw + pAwayWin).coerceAtLeast(1e-6)
        pHomeWin = (pHomeWin / sum).coerceIn(0.005, 0.995)
        pDraw = (pDraw / sum).coerceIn(0.005, 0.995)
        pAwayWin = (pAwayWin / sum).coerceIn(0.005, 0.995)

        val redNote = when {
            hReds > 0 || aReds > 0 -> "🟥 Crveni kartoni: ${card.homeTeam.take(10)} $hReds · ${card.awayTeam.take(10)} $aReds (prilagođen preostali xG)"
            else -> null
        }

        val momentumNote = buildString {
            append("Preostali xG: ${fmt(remLH)} - ${fmt(remLA)}")
            if (momentumSignals.isNotEmpty()) append(" · ${momentumSignals.joinToString(" · ")}")
        }

        // Compare live model vs available live odds (if any) to emit Live EV or Hedge/Cashout signal
        val hedgeSignal = buildLiveEdgeOrHedgeNote(card, pHomeWin, pDraw, pAwayWin, homeScore, awayScore, minute)

        return LiveInPlayProjection(
            sport = SportType.FOOTBALL,
            elapsedLabel = liveInfo.statusClock,
            remainingFraction = remFrac,
            homeWinProb = pHomeWin,
            drawProb = pDraw,
            awayWinProb = pAwayWin,
            homeFairOdds = 1.0 / pHomeWin,
            drawFairOdds = 1.0 / pDraw,
            awayFairOdds = 1.0 / pAwayWin,
            projectedTotalRemaining = remLH + remLA,
            overNext05FairOdds = if (liveInfo.isFinished) null else 1.0 / pNext05.coerceIn(0.01, 0.99),
            overNext15FairOdds = if (liveInfo.isFinished) null else 1.0 / pNext15.coerceIn(0.01, 0.99),
            momentumNoteHr = momentumNote,
            redCardNoteHr = redNote,
            hedgeOrValueSignalHr = hedgeSignal
        )
    }

    private fun projectClockedSport(
        card: MatchOddsCard,
        liveInfo: LiveMatchInfo,
        homeScore: Int,
        awayScore: Int
    ): LiveInPlayProjection {
        val remFrac = if (liveInfo.isFinished) 0.0 else parseClockedRemainingFraction(card.sport, liveInfo.statusClock)
        val derivedPre = AltLineDerivedOddsEngine.deriveForCard(card)

        val preMargin = derivedPre?.let { it.impliedHomeScore - it.impliedAwayScore } ?: 0.0
        val preTotal = derivedPre?.let { it.impliedHomeScore + it.impliedAwayScore } ?: when (card.sport) {
            SportType.NBA -> 224.0
            SportType.NFL -> 44.5
            else -> 6.0
        }
        val fullSigma = when (card.sport) {
            SportType.NBA -> 12.0
            SportType.NFL -> 13.4
            else -> 2.35
        }

        val currentDiff = (homeScore - awayScore).toDouble()
        val pHome = if (liveInfo.isFinished || remFrac <= 0.002) {
            when {
                homeScore > awayScore -> 0.995
                homeScore < awayScore -> 0.005
                else -> 0.50
            }
        } else {
            val expectedFinalDiff = currentDiff + preMargin * remFrac
            val remSigma = (fullSigma * sqrt(remFrac)).coerceAtLeast(0.5)
            AltLineDerivedOddsEngine.normalCdf(expectedFinalDiff / remSigma).coerceIn(0.005, 0.995)
        }
        val pAway = (1.0 - pHome).coerceIn(0.005, 0.995)
        val projRemaining = preTotal * remFrac

        val signal = when {
            pHome >= 0.80 && currentDiff > 0 -> "📈 Visoka vjerojatnost za ${card.homeTeam} (${(pHome * 100).toInt()}%) — provjeri Live Hedge za zaključavanje profita."
            pAway >= 0.80 && currentDiff < 0 -> "📈 Visoka vjerojatnost za ${card.awayTeam} (${(pAway * 100).toInt()}%) — provjeri Live Hedge za zaključavanje profita."
            else -> null
        }

        return LiveInPlayProjection(
            sport = card.sport,
            elapsedLabel = liveInfo.statusClock,
            remainingFraction = remFrac,
            homeWinProb = pHome,
            drawProb = null,
            awayWinProb = pAway,
            homeFairOdds = 1.0 / pHome,
            drawFairOdds = null,
            awayFairOdds = 1.0 / pAway,
            projectedTotalRemaining = projRemaining,
            momentumNoteHr = "Preostalo ~${(remFrac * 100).toInt()}% utakmice · Očekivano još ~${fmt(projRemaining, 1)} poena/golova",
            hedgeOrValueSignalHr = signal
        )
    }

    private fun buildLiveEdgeOrHedgeNote(
        card: MatchOddsCard,
        pHome: Double,
        pDraw: Double,
        pAway: Double,
        homeScore: Int,
        awayScore: Int,
        minute: Int
    ): String? {
        val h2h = card.markets.firstOrNull { it.marketKey == "h2h" && it.outcomes.size == 3 }
        if (h2h != null) {
            val drawOut = h2h.outcomes.firstOrNull {
                it.name.contains("draw", true) || it.name.equals("x", true)
            }
            val homeOut = h2h.outcomes.firstOrNull {
                it !== drawOut && (it.name.contains(card.homeTeam, true) || card.homeTeam.contains(it.name, true))
            }
            val awayOut = h2h.outcomes.firstOrNull {
                it !== drawOut && it !== homeOut && (it.name.contains(card.awayTeam, true) || card.awayTeam.contains(it.name, true))
            }
            val paired = listOfNotNull(
                homeOut?.let { it to pHome },
                drawOut?.let { it to pDraw },
                awayOut?.let { it to pAway }
            )
            val bestGap = paired.mapNotNull { (out, modelProb) ->
                val liveQuote = listOfNotNull(out.azuroDecimalOdds, out.polymarketDecimalOdds, out.sharpRawOdds).maxOrNull()
                    ?: return@mapNotNull null
                val modelEv = (modelProb * liveQuote - 1.0) * 100.0
                if (modelEv >= 4.0) {
                    modelEv to "${out.name} @ ${fmt(liveQuote)} (Model fair ${fmt(1.0 / modelProb)}, +${fmt(modelEv, 1)}%)"
                } else null
            }.maxByOrNull { it.first }?.second
            if (bestGap != null) {
                return "⚡ LIVE MODEL SIGNAL: $bestGap"
            }
        }
        return when {
            minute >= 60 && homeScore > awayScore && pHome >= 0.78 ->
                "🛡️ Hedge zona: ${card.homeTeam} vodi u $minute.' (Model ${(pHome * 100).toInt()}%) — usporedi Live Hedge vs Cashout."
            minute >= 60 && awayScore > homeScore && pAway >= 0.78 ->
                "🛡️ Hedge zona: ${card.awayTeam} vodi u $minute.' (Model ${(pAway * 100).toInt()}%) — usporedi Live Hedge vs Cashout."
            else -> null
        }
    }

    internal fun parseFootballMinute(clock: String): Int {
        val norm = clock.trim().uppercase(Locale.US)
        if (norm == "HT" || norm.contains("HALF")) return 45
        if (norm == "FT" || norm.contains("FINAL")) return 90
        val plusMatch = Regex("""(\d+)\s*\+\s*(\d+)""").find(norm)
        if (plusMatch != null) {
            val base = plusMatch.groupValues[1].toIntOrNull() ?: 45
            return base.coerceIn(1, 90)
        }
        val digits = Regex("""(\d+)""").find(norm)?.groupValues?.get(1)?.toIntOrNull()
        return (digits ?: 45).coerceIn(1, 89)
    }

    internal fun parseClockedRemainingFraction(sport: SportType, clock: String): Double {
        val norm = clock.trim().uppercase(Locale.US)
        if (norm.contains("FINAL") || norm == "FT") return 0.0
        if (norm == "HT" || norm.contains("HALF")) return 0.50

        val totalPeriods = when (sport) {
            SportType.NBA, SportType.NFL -> 4
            SportType.NHL -> 3
            else -> 4
        }
        val periodMinutes = when (sport) {
            SportType.NBA -> 12.0
            SportType.NFL -> 15.0
            SportType.NHL -> 20.0
            else -> 12.0
        }

        val period = when {
            norm.contains("OT") -> return 0.05
            Regex("""Q([1-4])""").containsMatchIn(norm) -> Regex("""Q([1-4])""").find(norm)!!.groupValues[1].toInt()
            Regex("""([1-4])(ST|ND|RD|TH)""").containsMatchIn(norm) -> Regex("""([1-4])(ST|ND|RD|TH)""").find(norm)!!.groupValues[1].toInt()
            else -> 2
        }.coerceIn(1, totalPeriods)

        val timeMatch = Regex("""(\d{1,2}):(\d{2})""").find(norm)
        val minsLeftInPeriod = if (timeMatch != null) {
            val m = timeMatch.groupValues[1].toIntOrNull() ?: 0
            val s = timeMatch.groupValues[2].toIntOrNull() ?: 0
            (m + s / 60.0).coerceIn(0.0, periodMinutes)
        } else {
            periodMinutes * 0.5
        }

        val fullMinutes = totalPeriods * periodMinutes
        val remainingMinutes = (totalPeriods - period) * periodMinutes + minsLeftInPeriod
        return (remainingMinutes / fullMinutes).coerceIn(0.01, 1.0)
    }

    private fun extractStatPair(liveInfo: LiveMatchInfo, vararg keywords: String): Pair<Double?, Double?> {
        val stat = liveInfo.stats.firstOrNull { item ->
            val lbl = item.label.lowercase(Locale.US)
            keywords.any { kw -> lbl.contains(kw) }
        } ?: return null to null
        val h = stat.homeValue.replace("%", "").trim().toDoubleOrNull()
        val a = stat.awayValue.replace("%", "").trim().toDoubleOrNull()
        return h to a
    }

    private fun fmt(v: Double, decimals: Int = 2): String = String.format(Locale.US, "%.${decimals}f", v)
}

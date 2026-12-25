package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.DerivedFootballMarkets
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.SportType
import java.util.Locale
import kotlin.math.exp
import kotlin.math.pow

/**
 * League-Calibrated Dixon-Coles Adjusted Bivariate Poisson Engine (0 extra API calls).
 * Inverts devigged 1X2 fair probabilities (+ optional Over/Under 2.5 fair probability) into
 * implied expected goals (lambdaHome, lambdaAway) using league-specific goal priors and
 * low-score correlation parameter (rho), deriving no-vig fair odds for:
 * BTTS Yes/No, Double Chance (1X/X2/12), O/U 1.5/2.5/3.5, Team Totals, and Top 6 Correct Scores.
 */
object PoissonDerivedOddsEngine {

    private const val MAX_GOALS = 8

    data class LeagueCalibration(
        val avgTotalGoals: Double,
        val dixonColesRho: Double,
        val label: String
    )

    fun calibrationForLeague(leagueName: String?): LeagueCalibration {
        val norm = leagueName.orEmpty().lowercase(Locale.US)
        return when {
            norm.contains("bundes") || norm.contains("germany") ->
                LeagueCalibration(3.12, -0.040, "Bundesliga (3.12 xG)")
            norm.contains("eredivisie") || norm.contains("netherlands") ->
                LeagueCalibration(3.05, -0.045, "Eredivisie (3.05 xG)")
            norm.contains("champions") || norm.contains("ucl") ->
                LeagueCalibration(2.95, -0.050, "UCL (2.95 xG)")
            norm.contains("premier") || norm.contains("epl") || norm.contains("eng") ->
                LeagueCalibration(2.85, -0.055, "EPL (2.85 xG)")
            norm.contains("europa") ->
                LeagueCalibration(2.80, -0.055, "UEL (2.80 xG)")
            norm.contains("ligue") || norm.contains("france") ->
                LeagueCalibration(2.68, -0.065, "Ligue 1 (2.68 xG)")
            norm.contains("serie a") || norm.contains("italy") ->
                LeagueCalibration(2.58, -0.070, "Serie A (2.58 xG)")
            norm.contains("la liga") || norm.contains("spain") ->
                LeagueCalibration(2.55, -0.075, "La Liga (2.55 xG)")
            norm.contains("hnl") || norm.contains("croatia") ->
                LeagueCalibration(2.45, -0.080, "HNL (2.45 xG)")
            else ->
                LeagueCalibration(2.65, -0.060, "Standard (2.65 xG)")
        }
    }

    /**
     * Convenience wrapper deriving football markets directly from a MatchOddsCard if it has a 3-way 1X2 line.
     */
    fun deriveForCard(card: MatchOddsCard): DerivedFootballMarkets? {
        if (card.sport != SportType.FOOTBALL) return null
        val h2h = card.markets.firstOrNull { it.marketKey == "h2h" && it.outcomes.size == 3 } ?: return null
        val homeOut = h2h.outcomes.firstOrNull { it.name.contains(card.homeTeam, true) } ?: h2h.outcomes[0]
        val drawOut = h2h.outcomes.firstOrNull {
            it.name.contains("draw", true) || it.name.equals("x", true)
        } ?: h2h.outcomes[1]
        val awayOut = h2h.outcomes.firstOrNull { it.name.contains(card.awayTeam, true) } ?: h2h.outcomes[2]

        val totals25 = card.markets.firstOrNull { m ->
            m.marketKey == "totals" && m.outcomes.any { it.point == 2.5 }
        }
        val pOver25 = totals25?.outcomes
            ?.firstOrNull { it.name.contains("over", true) && it.point == 2.5 }
            ?.fairProbability

        return deriveFrom1x2AndTotals(
            pHome = homeOut.fairProbability,
            pDraw = drawOut.fairProbability,
            pAway = awayOut.fairProbability,
            pOver25 = pOver25,
            leagueName = card.leagueName
        )
    }

    fun deriveFrom1x2AndTotals(
        pHome: Double,
        pDraw: Double,
        pAway: Double,
        pOver25: Double? = null,
        leagueName: String? = null
    ): DerivedFootballMarkets {
        val cal = calibrationForLeague(leagueName)
        val sum = (pHome + pDraw + pAway).coerceAtLeast(1e-6)
        val tH = (pHome / sum).coerceIn(0.02, 0.94)
        val tD = (pDraw / sum).coerceIn(0.02, 0.60)
        val tA = (pAway / sum).coerceIn(0.02, 0.94)

        var bestLH = cal.avgTotalGoals * 0.54
        var bestLA = cal.avgTotalGoals * 0.46
        var bestLoss = Double.MAX_VALUE

        // Coarse grid search over [0.30..3.50] x [0.30..3.50]
        var lh = 0.30
        while (lh <= 3.50) {
            var la = 0.30
            while (la <= 3.50) {
                val loss = objectiveLoss(lh, la, tH, tD, tA, pOver25, cal)
                if (loss < bestLoss) {
                    bestLoss = loss
                    bestLH = lh
                    bestLA = la
                }
                la += 0.20
            }
            lh += 0.20
        }

        // Local coordinate refinement down to ~0.0003 precision
        var step = 0.15
        repeat(10) {
            var improved = true
            while (improved) {
                improved = false
                for (dh in doubleArrayOf(-step, 0.0, step)) {
                    for (da in doubleArrayOf(-step, 0.0, step)) {
                        if (dh == 0.0 && da == 0.0) continue
                        val candH = (bestLH + dh).coerceIn(0.10, 4.80)
                        val candA = (bestLA + da).coerceIn(0.10, 4.80)
                        val loss = objectiveLoss(candH, candA, tH, tD, tA, pOver25, cal)
                        if (loss < bestLoss - 1e-10) {
                            bestLoss = loss
                            bestLH = candH
                            bestLA = candA
                            improved = true
                        }
                    }
                }
            }
            step *= 0.5
        }

        val matrix = buildDixonColesMatrix(bestLH, bestLA, cal.dixonColesRho)

        var pBttsYes = 0.0
        var pOver15 = 0.0
        var pOver25Calc = 0.0
        var pOver35 = 0.0
        var pHomeOver05 = 0.0
        var pHomeOver15 = 0.0
        var pAwayOver05 = 0.0
        var pAwayOver15 = 0.0
        val scores = mutableListOf<Pair<String, Double>>()

        for (h in 0..MAX_GOALS) {
            for (a in 0..MAX_GOALS) {
                val p = matrix[h][a]
                if (h >= 1 && a >= 1) pBttsYes += p
                if (h + a >= 2) pOver15 += p
                if (h + a >= 3) pOver25Calc += p
                if (h + a >= 4) pOver35 += p
                if (h >= 1) pHomeOver05 += p
                if (h >= 2) pHomeOver15 += p
                if (a >= 1) pAwayOver05 += p
                if (a >= 2) pAwayOver15 += p
                if (h <= 4 && a <= 4) {
                    scores.add("$h-$a" to p)
                }
            }
        }

        val topScores = scores
            .sortedByDescending { it.second }
            .take(6)
            .map { (score, prob) -> score to toFairOdds(prob) }

        return DerivedFootballMarkets(
            lambdaHome = bestLH,
            lambdaAway = bestLA,
            bttsYesFairOdds = toFairOdds(pBttsYes),
            bttsNoFairOdds = toFairOdds(1.0 - pBttsYes),
            doubleChance1XFairOdds = toFairOdds(tH + tD),
            doubleChanceX2FairOdds = toFairOdds(tA + tD),
            doubleChance12FairOdds = toFairOdds(tH + tA),
            over15FairOdds = toFairOdds(pOver15),
            under15FairOdds = toFairOdds(1.0 - pOver15),
            over25FairOdds = toFairOdds(pOver25 ?: pOver25Calc),
            under25FairOdds = toFairOdds(1.0 - (pOver25 ?: pOver25Calc)),
            over35FairOdds = toFairOdds(pOver35),
            under35FairOdds = toFairOdds(1.0 - pOver35),
            homeOver05FairOdds = toFairOdds(pHomeOver05),
            homeOver15FairOdds = toFairOdds(pHomeOver15),
            awayOver05FairOdds = toFairOdds(pAwayOver05),
            awayOver15FairOdds = toFairOdds(pAwayOver15),
            topCorrectScores = topScores,
            calibratedLeagueLabel = cal.label,
            appliedRho = cal.dixonColesRho
        )
    }

    /**
     * Matches Croatian/English OCR slip text (e.g. "oba daju gol", "BTTS Yes", "1X", "više od 1.5",
     * "Over 3.5", "2-1") against Dixon-Coles derived fair odds at 0 API cost.
     */
    fun matchDerivedFairOddsForText(
        derived: DerivedFootballMarkets,
        marketText: String,
        selectionText: String
    ): Double? {
        val text = "$marketText $selectionText".lowercase(Locale.US)
            .replace(",", ".")
            .replace("č", "c").replace("ć", "c").replace("š", "s").replace("ž", "z").replace("đ", "d")

        return when {
            // BTTS (Croatian: "oba daju", "odg", "gg" / English: "btts", "both teams to score")
            text.contains("btts") || text.contains("oba daju") || text.contains("odg") || text.contains("both teams") -> {
                if (text.contains("ne") || text.contains("no") || text.contains("ng")) derived.bttsNoFairOdds
                else derived.bttsYesFairOdds
            }
            // Double chance
            Regex("""\b1x\b""").containsMatchIn(text) -> derived.doubleChance1XFairOdds
            Regex("""\bx2\b""").containsMatchIn(text) -> derived.doubleChanceX2FairOdds
            Regex("""\b12\b""").containsMatchIn(text) && (text.contains("dupla") || text.contains("double") || text.contains("sansa")) -> derived.doubleChance12FairOdds
            // Totals 1.5 / 2.5 / 3.5
            text.contains("1.5") && (text.contains("over") || text.contains("vise") || text.contains("2+")) -> derived.over15FairOdds
            text.contains("1.5") && (text.contains("under") || text.contains("manje")) -> derived.under15FairOdds
            text.contains("2.5") && (text.contains("over") || text.contains("vise") || text.contains("3+")) -> derived.over25FairOdds
            text.contains("2.5") && (text.contains("under") || text.contains("manje")) -> derived.under25FairOdds
            text.contains("3.5") && (text.contains("over") || text.contains("vise") || text.contains("4+")) -> derived.over35FairOdds
            text.contains("3.5") && (text.contains("under") || text.contains("manje")) -> derived.under35FairOdds
            // Correct score e.g. "2-1" or "2:1"
            else -> {
                val scoreMatch = Regex("""\b([0-4])[-:]([0-4])\b""").find(text)
                if (scoreMatch != null) {
                    val key = "${scoreMatch.groupValues[1]}-${scoreMatch.groupValues[2]}"
                    derived.topCorrectScores.firstOrNull { it.first == key }?.second
                } else null
            }
        }
    }

    private fun objectiveLoss(
        lh: Double,
        la: Double,
        tH: Double,
        tD: Double,
        tA: Double,
        tOver25: Double?,
        cal: LeagueCalibration
    ): Double {
        val m = buildDixonColesMatrix(lh, la, cal.dixonColesRho)
        var ph = 0.0
        var pd = 0.0
        var pa = 0.0
        var po25 = 0.0
        for (h in 0..MAX_GOALS) {
            for (a in 0..MAX_GOALS) {
                val p = m[h][a]
                when {
                    h > a -> ph += p
                    h == a -> pd += p
                    else -> pa += p
                }
                if (h + a >= 3) po25 += p
            }
        }
        val d1 = (ph - tH) * (ph - tH) + (pd - tD) * (pd - tD) + (pa - tA) * (pa - tA)
        val dTot = if (tOver25 != null) {
            2.5 * (po25 - tOver25) * (po25 - tOver25)
        } else {
            // League-calibrated prior when O/U 2.5 is absent
            0.012 * ((lh + la) - cal.avgTotalGoals) * ((lh + la) - cal.avgTotalGoals)
        }
        return d1 + dTot
    }

    internal fun buildDixonColesMatrix(lh: Double, la: Double, rho: Double = -0.06): Array<DoubleArray> {
        val ph = DoubleArray(MAX_GOALS + 1) { k -> poissonPmf(k, lh) }
        val pa = DoubleArray(MAX_GOALS + 1) { k -> poissonPmf(k, la) }
        val matrix = Array(MAX_GOALS + 1) { DoubleArray(MAX_GOALS + 1) }
        var sum = 0.0

        for (h in 0..MAX_GOALS) {
            for (a in 0..MAX_GOALS) {
                val tau = dixonColesTau(h, a, lh, la, rho)
                val p = (ph[h] * pa[a] * tau).coerceAtLeast(0.0)
                matrix[h][a] = p
                sum += p
            }
        }
        if (sum > 0.0) {
            for (h in 0..MAX_GOALS) {
                for (a in 0..MAX_GOALS) {
                    matrix[h][a] /= sum
                }
            }
        }
        return matrix
    }

    private fun dixonColesTau(h: Int, a: Int, lh: Double, la: Double, rho: Double): Double = when {
        h == 0 && a == 0 -> (1.0 - lh * la * rho).coerceAtLeast(0.1)
        h == 0 && a == 1 -> (1.0 + lh * rho).coerceAtLeast(0.1)
        h == 1 && a == 0 -> (1.0 + la * rho).coerceAtLeast(0.1)
        h == 1 && a == 1 -> (1.0 - rho).coerceAtLeast(0.1)
        else -> 1.0
    }

    internal fun poissonPmf(k: Int, lambda: Double): Double {
        val safeL = lambda.coerceAtLeast(1e-4)
        var fact = 1.0
        for (i in 2..k) fact *= i
        return exp(-safeL) * safeL.pow(k) / fact
    }

    private fun toFairOdds(prob: Double): Double = 1.0 / prob.coerceIn(0.005, 0.995)
}

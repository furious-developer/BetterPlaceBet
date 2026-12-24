package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.DerivedFootballMarkets
import kotlin.math.exp
import kotlin.math.pow

/**
 * Dixon-Coles Adjusted Bivariate Poisson Engine (0 extra API calls).
 * Inverts devigged 1X2 fair probabilities (+ optional Over/Under 2.5 fair probability) into
 * implied expected goals (lambdaHome, lambdaAway) and derives no-vig fair odds for:
 * BTTS Yes/No, Double Chance (1X/X2/12), O/U 1.5/2.5/3.5, Team Totals, and Top 6 Correct Scores.
 */
object PoissonDerivedOddsEngine {

    private const val MAX_GOALS = 8
    private const val DIXON_COLES_RHO = -0.06

    fun deriveFrom1x2AndTotals(
        pHome: Double,
        pDraw: Double,
        pAway: Double,
        pOver25: Double? = null
    ): DerivedFootballMarkets {
        val sum = (pHome + pDraw + pAway).coerceAtLeast(1e-6)
        val tH = (pHome / sum).coerceIn(0.02, 0.94)
        val tD = (pDraw / sum).coerceIn(0.02, 0.60)
        val tA = (pAway / sum).coerceIn(0.02, 0.94)

        // Infer total expected goals from O/U 2.5 if available, otherwise solve jointly with 2.65 prior
        var bestLH = 1.4
        var bestLA = 1.2
        var bestLoss = Double.MAX_VALUE

        // Coarse grid search over [0.25..3.6] x [0.25..3.6]
        var lh = 0.30
        while (lh <= 3.50) {
            var la = 0.30
            while (la <= 3.50) {
                val loss = objectiveLoss(lh, la, tH, tD, tA, pOver25)
                if (loss < bestLoss) {
                    bestLoss = loss
                    bestLH = lh
                    bestLA = la
                }
                la += 0.20
            }
            lh += 0.20
        }

        // Local coordinate refinement down to 0.002 precision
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
                        val loss = objectiveLoss(candH, candA, tH, tD, tA, pOver25)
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

        val matrix = buildDixonColesMatrix(bestLH, bestLA)

        var pHomeWin = 0.0
        var pDrawCalc = 0.0
        var pAwayWin = 0.0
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
                when {
                    h > a -> pHomeWin += p
                    h == a -> pDrawCalc += p
                    else -> pAwayWin += p
                }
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
            topCorrectScores = topScores
        )
    }

    private fun objectiveLoss(
        lh: Double,
        la: Double,
        tH: Double,
        tD: Double,
        tA: Double,
        tOver25: Double?
    ): Double {
        val m = buildDixonColesMatrix(lh, la)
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
            // Weak prior toward 2.65 league average goals when O/U 2.5 is absent
            0.008 * ((lh + la) - 2.65) * ((lh + la) - 2.65)
        }
        return d1 + dTot
    }

    private fun buildDixonColesMatrix(lh: Double, la: Double): Array<DoubleArray> {
        val ph = DoubleArray(MAX_GOALS + 1) { k -> poissonPmf(k, lh) }
        val pa = DoubleArray(MAX_GOALS + 1) { k -> poissonPmf(k, la) }
        val matrix = Array(MAX_GOALS + 1) { DoubleArray(MAX_GOALS + 1) }
        var sum = 0.0

        for (h in 0..MAX_GOALS) {
            for (a in 0..MAX_GOALS) {
                val tau = dixonColesTau(h, a, lh, la, DIXON_COLES_RHO)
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

    private fun poissonPmf(k: Int, lambda: Double): Double {
        var fact = 1.0
        for (i in 2..k) fact *= i
        return exp(-lambda) * lambda.pow(k) / fact
    }

    private fun toFairOdds(prob: Double): Double = 1.0 / prob.coerceIn(0.005, 0.995)
}

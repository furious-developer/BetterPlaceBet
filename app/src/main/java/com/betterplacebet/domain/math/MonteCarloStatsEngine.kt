package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.MonteCarloReport
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Statistical Significance (CLV t-test / p-value) & 1,000-Path Monte Carlo Bankroll Simulator.
 * Evaluates whether historical performance reflects genuine edge vs. short-term variance
 * and simulates 250 future bets under the user's Kelly multiplier and Max Bet Cap.
 */
object MonteCarloStatsEngine {

    private const val SIM_PATHS = 1_000
    private const val HORIZON_BETS = 250
    private const val CURVE_POINTS = 26

    fun analyzeAndSimulate(
        bets: List<BetRecord>,
        startingBankrollEur: Double,
        kellyMultiplier: Double,
        maxBetCapPercent: Double,
        seed: Long = 2026_1224L
    ): MonteCarloReport {
        val safeBankroll = max(startingBankrollEur, 100.0)
        val clvValues = bets.mapNotNull { it.clvPercent }
        val avgClv = clvValues.takeIf { it.isNotEmpty() }?.average()

        var zScore: Double? = null
        var pValue: Double? = null
        if (clvValues.size >= 5) {
            val mean = clvValues.average()
            val variance = clvValues.sumOf { (it - mean) * (it - mean) } / (clvValues.size - 1)
            val stdDev = sqrt(variance).coerceAtLeast(0.25)
            val se = stdDev / sqrt(clvValues.size.toDouble())
            val z = mean / se
            zScore = z
            pValue = oneSidedUpperTailNormalPValue(z)
        }

        val verdict = when {
            clvValues.size < 5 -> "Building Sample (${clvValues.size} CLV bets — log ≥15 for statistical significance)"
            (pValue ?: 1.0) < 0.01 && (avgClv ?: 0.0) > 0 -> "Strong Statistical Edge (p < 0.01 · High Skill Confidence)"
            (pValue ?: 1.0) < 0.05 && (avgClv ?: 0.0) > 0 -> "Statistically Significant +CLV Edge (p < 0.05)"
            (avgClv ?: 0.0) > 0 -> "Positive CLV Trend — Variance Still Possible (need larger sample)"
            else -> "Negative / Flat CLV — Review Venue Tax Drag & Line Selection"
        }

        // Simulation parameters: use user's empirical avg CLV (or +2.5% default if empty) and avg net odds
        val edgePct = (avgClv ?: bets.mapNotNull { it.evPercentAtPlacement }.takeIf { it.isNotEmpty() }?.average() ?: 2.5)
            .coerceIn(-5.0, 12.0)
        val avgOdds = bets.map { it.netEffectiveOdds }.filter { it > 1.05 }.takeIf { it.isNotEmpty() }?.average() ?: 2.15
        val winProb = ((1.0 + edgePct / 100.0) / avgOdds).coerceIn(0.05, 0.92)

        val b = avgOdds - 1.0
        val fullKelly = max(0.0, ((b * winProb) - (1.0 - winProb)) / b)
        val stakeFraction = if (fullKelly > 0.0) {
            min(fullKelly * kellyMultiplier.coerceIn(0.05, 1.0), maxBetCapPercent.coerceIn(0.5, 25.0) / 100.0)
        } else {
            min(0.01, maxBetCapPercent / 100.0)
        }

        val rng = Random(seed)
        val stepInterval = HORIZON_BETS / (CURVE_POINTS - 1)
        val snapshotsAtStep = Array(CURVE_POINTS) { DoubleArray(SIM_PATHS) }
        val terminalBankrolls = DoubleArray(SIM_PATHS)
        val maxDrawdowns = DoubleArray(SIM_PATHS)
        var ruinCount = 0

        for (p in 0 until SIM_PATHS) {
            var br = safeBankroll
            var peak = br
            var worstDd = 0.0
            snapshotsAtStep[0][p] = br
            var snapIdx = 1

            for (step in 1..HORIZON_BETS) {
                val stake = br * stakeFraction
                if (rng.nextDouble() < winProb) {
                    br += stake * b
                } else {
                    br = (br - stake).coerceAtLeast(0.0)
                }
                if (br > peak) peak = br
                if (peak > 0.0) {
                    val dd = (peak - br) / peak
                    if (dd > worstDd) worstDd = dd
                }
                if (step % stepInterval == 0 && snapIdx < CURVE_POINTS) {
                    snapshotsAtStep[snapIdx][p] = br
                    snapIdx++
                }
            }
            terminalBankrolls[p] = br
            maxDrawdowns[p] = worstDd * 100.0
            if (worstDd >= 0.50 || br <= safeBankroll * 0.50) {
                ruinCount++
            }
        }

        terminalBankrolls.sort()
        val p5Curve = mutableListOf<Double>()
        val medianCurve = mutableListOf<Double>()
        val p95Curve = mutableListOf<Double>()
        for (i in 0 until CURVE_POINTS) {
            val arr = snapshotsAtStep[i]
            arr.sort()
            p5Curve.add(arr[(SIM_PATHS * 0.05).toInt()])
            medianCurve.add(arr[(SIM_PATHS * 0.50).toInt()])
            p95Curve.add(arr[(SIM_PATHS * 0.95).toInt().coerceAtMost(SIM_PATHS - 1)])
        }

        val edgeProfile = EdgeProfileEngine.buildProfile(bets)

        return MonteCarloReport(
            sampleSize = clvValues.size,
            avgClvPercent = avgClv,
            clvZScore = zScore,
            clvPValue = pValue,
            skillVerdict = verdict,
            simulatedEdgePercent = edgePct,
            simulatedAvgOdds = avgOdds,
            startingBankrollEur = safeBankroll,
            medianEndingBankrollEur = terminalBankrolls[(SIM_PATHS * 0.50).toInt()],
            p5BankrollEur = terminalBankrolls[(SIM_PATHS * 0.05).toInt()],
            p95BankrollEur = terminalBankrolls[(SIM_PATHS * 0.95).toInt().coerceAtMost(SIM_PATHS - 1)],
            riskOfRuinPercent = (ruinCount.toDouble() / SIM_PATHS.toDouble()) * 100.0,
            expectedMaxDrawdownPercent = maxDrawdowns.average(),
            p5Curve = p5Curve,
            medianCurve = medianCurve,
            p95Curve = p95Curve,
            brierScore = edgeProfile.brierScore,
            logLoss = edgeProfile.logLoss,
            calibrationSampleSize = edgeProfile.calibrationSampleSize
        )
    }

    /**
     * Abramowitz & Stegun normal survival function approximation for one-sided upper-tail p-value.
     */
    private fun oneSidedUpperTailNormalPValue(z: Double): Double {
        val x = abs(z)
        val t = 1.0 / (1.0 + 0.2316419 * x)
        val d = 0.3989422804014327 * exp(-0.5 * x * x)
        val poly = t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))))
        val tail = (d * poly).coerceIn(1e-6, 0.5)
        return if (z >= 0.0) tail else 1.0 - tail
    }
}

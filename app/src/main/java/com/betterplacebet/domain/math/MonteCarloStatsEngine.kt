package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.MonteCarloReport
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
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
        val clvValues = bets.filter { it.status != BetStatus.VOID }.mapNotNull { it.clvPercent }
        val avgClv = clvValues.takeIf { it.isNotEmpty() }?.average()

        var zScore: Double? = null
        var pValue: Double? = null
        if (clvValues.size >= 5) {
            val mean = clvValues.average()
            val variance = clvValues.sumOf { (it - mean) * (it - mean) } / (clvValues.size - 1)
            val stdDev = sqrt(variance).coerceAtLeast(0.25)
            val se = stdDev / sqrt(clvValues.size.toDouble())
            val tStat = mean / se
            zScore = tStat
            pValue = oneSidedUpperTailStudentTPValue(tStat, df = clvValues.size - 1)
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
        val safeKellyMult = kellyMultiplier.coerceIn(0.0, 2.0)
        val safeCapPct = maxBetCapPercent.coerceIn(0.1, 100.0)
        val stakeFraction = if (fullKelly > 0.0 && safeKellyMult > 0.0) {
            min(fullKelly * safeKellyMult, safeCapPct / 100.0)
        } else {
            min(0.01, safeCapPct / 100.0)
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
     * Exact one-sided upper-tail Student's t-distribution p-value via numerical Simpson integration
     * of the Student-t PDF (reduces to normal approximation for large df >= 60).
     */
    private fun oneSidedUpperTailStudentTPValue(tStat: Double, df: Int): Double {
        if (df >= 60) return oneSidedUpperTailNormalPValue(tStat)
        val absT = abs(tStat)
        if (absT < 1e-9) return 0.5
        if (absT > 30.0) return if (tStat >= 0.0) 1e-6 else 1.0 - 1e-6

        val v = df.toDouble()
        val logCoeff = logGamma((v + 1.0) * 0.5) - logGamma(v * 0.5) - 0.5 * ln(v * kotlin.math.PI)
        val coeff = exp(logCoeff)
        fun pdf(x: Double): Double = coeff * (1.0 + (x * x) / v).pow(-(v + 1.0) * 0.5)

        val steps = 200
        val h = absT / steps
        var integral = pdf(0.0) + pdf(absT)
        for (i in 1 until steps) {
            val weight = if (i % 2 == 0) 2.0 else 4.0
            integral += weight * pdf(i * h)
        }
        val cdfHalf = (integral * h / 3.0).coerceIn(0.0, 0.5 - 1e-6)
        val upperTail = (0.5 - cdfHalf).coerceIn(1e-6, 0.5)
        return if (tStat >= 0.0) upperTail else 1.0 - upperTail
    }

    /** Lanczos approximation of ln(Gamma(z)). */
    private fun logGamma(z: Double): Double {
        val coeffs = doubleArrayOf(
            76.18009172947146, -86.50532032941677, 24.01409824083091,
            -1.231739572450155, 0.001208650973866179, -0.000005395239384953
        )
        var x = z
        var tmp = z + 5.5
        tmp -= (z + 0.5) * ln(tmp)
        var ser = 1.000000000190015
        for (c in coeffs) {
            x += 1.0
            ser += c / x
        }
        return -tmp + ln(2.5066282746310005 * ser / z)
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

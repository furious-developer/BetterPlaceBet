package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.DevigMethod
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

data class DevigResult(
    val fairProbabilities: List<Double>,
    val fairDecimalOdds: List<Double>,
    val impliedProbabilities: List<Double>,
    val overroundPercent: Double,
    val vigPercent: Double,
    val method: DevigMethod
)

/**
 * Quantitative No-Vig Fair Odds engine supporting:
 * 1. Multiplicative (proportional)
 * 2. Power (solves sum(p_i ^ k) = 1)
 * 3. Shin (solves insider trading parameter z for sharp markets & favorite-longshot bias)
 */
object DevigEngine {

    fun devig(rawDecimalOdds: List<Double>, method: DevigMethod): DevigResult {
        require(rawDecimalOdds.size >= 2) { "Devigging requires at least 2 outcomes." }
        val safeOdds = rawDecimalOdds.map { it.coerceAtLeast(1.0001) }
        val rawProbs = safeOdds.map { 1.0 / it }
        val sumProbs = rawProbs.sum()
        val overroundPercent = (sumProbs - 1.0) * 100.0
        val vigPercent = if (sumProbs > 0.0) (1.0 - (1.0 / sumProbs)) * 100.0 else 0.0

        val fairProbs = when {
            sumProbs <= 1.000001 -> rawProbs.map { it / sumProbs }
            method == DevigMethod.MULTIPLICATIVE -> devigMultiplicative(rawProbs, sumProbs)
            method == DevigMethod.POWER -> devigPower(rawProbs)
            method == DevigMethod.SHIN -> devigShin(rawProbs, sumProbs)
            else -> devigMultiplicative(rawProbs, sumProbs)
        }.let { probs ->
            // Final numerical renormalization to guarantee sum == 1.0
            val s = probs.sum()
            if (s > 0.0) probs.map { (it / s).coerceIn(1e-6, 1.0 - 1e-6) } else probs
        }

        val fairOdds = fairProbs.map { 1.0 / it }
        return DevigResult(
            fairProbabilities = fairProbs,
            fairDecimalOdds = fairOdds,
            impliedProbabilities = rawProbs,
            overroundPercent = overroundPercent,
            vigPercent = vigPercent,
            method = method
        )
    }

    private fun devigMultiplicative(rawProbs: List<Double>, sumProbs: Double): List<Double> {
        return rawProbs.map { it / sumProbs }
    }

    /**
     * Power devigging: find exponent k > 1 such that sum(p_i^k) = 1.
     * As k increases, p_i^k decreases monotonically (since 0 < p_i < 1).
     */
    private fun devigPower(rawProbs: List<Double>): List<Double> {
        var low = 1.0
        var high = 20.0

        fun f(k: Double): Double = rawProbs.sumOf { it.pow(k) } - 1.0

        // Expand upper bound if extremely high vig
        while (f(high) > 0.0 && high < 200.0) {
            high *= 2.0
        }

        repeat(80) {
            val mid = (low + high) * 0.5
            val value = f(mid)
            if (abs(value) < 1e-12) return rawProbs.map { it.pow(mid) }
            if (value > 0.0) {
                low = mid
            } else {
                high = mid
            }
        }
        val k = (low + high) * 0.5
        return rawProbs.map { it.pow(k) }
    }

    /**
     * Shin's model (1991/1993) for n-way markets:
     * Given implied probabilities p_i and sum S = sum(p_i) > 1,
     * solve for insider-trading proportion z in (0, 1) such that:
     *   sum_i [ (sqrt(z^2 + 4 * (1 - z) * p_i^2 / S) - z) / (2 * (1 - z)) ] = 1
     */
    private fun devigShin(rawProbs: List<Double>, sumProbs: Double): List<Double> {
        fun shinProb(p: Double, z: Double): Double {
            val denom = 2.0 * (1.0 - z)
            val inside = z * z + 4.0 * (1.0 - z) * (p * p) / sumProbs
            return (sqrt(inside) - z) / denom
        }

        fun g(z: Double): Double = rawProbs.sumOf { shinProb(it, z) } - 1.0

        // At z = 0: sum(p_i / sqrt(S)) = sqrt(S) > 1, so g(0) > 0.
        // As z -> 1: sum approaches 0, so g(z) decreases monotonically with z.
        var low = 0.0
        var high = 0.9999

        repeat(80) {
            val mid = (low + high) * 0.5
            val value = g(mid)
            if (abs(value) < 1e-12) return rawProbs.map { shinProb(it, mid) }
            if (value > 0.0) {
                low = mid
            } else {
                high = mid
            }
        }
        val z = (low + high) * 0.5
        return rawProbs.map { shinProb(it, z) }
    }
}

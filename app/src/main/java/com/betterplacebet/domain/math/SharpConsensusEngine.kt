package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.DevigMethod

data class BookmakerMarketQuote(
    val bookmakerKey: String,
    val bookmakerTitle: String,
    val rawOdds: List<Double>
)

data class SharpConsensusResult(
    val fairProbabilities: List<Double>,
    val fairDecimalOdds: List<Double>,
    val weightedOverroundPercent: Double,
    val confidenceScore: Double, // 0.35 .. 1.0
    val contributors: List<String>,
    val primarySharpName: String
)

/**
 * Quant Engine v2: Weighted Sharp Consensus Engine.
 * Combines devigged probabilities from sharp venues (Pinnacle, Betfair Exchange, Matchbook,
 * Cloudbet, Betcris, LowVig, Marathonbet) rather than relying on a single bookmaker,
 * and computes a Market Confidence Score used for Uncertainty-Adjusted Kelly sizing.
 */
object SharpConsensusEngine {

    private val sharpWeights: Map<String, Double> = mapOf(
        "pinnacle" to 0.55,
        "betfair_ex_eu" to 0.25,
        "betfair_ex_uk" to 0.25,
        "matchbook" to 0.25,
        "cloudbet" to 0.20,
        "betcris" to 0.18,
        "lowvig" to 0.16,
        "bookmaker" to 0.16,
        "marathonbet" to 0.15,
        "betonlineag" to 0.14
    )

    fun isSharpBookmaker(key: String): Boolean = sharpWeights.containsKey(key.lowercase())

    fun computeConsensus(
        quotes: List<BookmakerMarketQuote>,
        method: DevigMethod
    ): SharpConsensusResult {
        require(quotes.isNotEmpty()) { "At least one bookmaker quote is required." }
        val outcomeCount = quotes.first().rawOdds.size
        require(outcomeCount >= 2) { "Market must have at least 2 outcomes." }

        val validQuotes = quotes.filter { it.rawOdds.size == outcomeCount && it.rawOdds.all { o -> o > 1.001 } }
        require(validQuotes.isNotEmpty()) { "No valid quotes with matching outcome count." }

        val sharpQuotes = validQuotes.filter { isSharpBookmaker(it.bookmakerKey) }
        val selectedQuotes = if (sharpQuotes.isNotEmpty()) sharpQuotes else validQuotes.take(3)

        val weightedEntries = selectedQuotes.map { q ->
            val baseWeight = sharpWeights[q.bookmakerKey.lowercase()] ?: 0.10
            val devig = DevigEngine.devig(q.rawOdds, method)
            // Slightly downweight books with unusually high vig (> 8%)
            val vigPenalty = if (devig.overroundPercent > 8.0) 0.7 else 1.0
            Triple(q, devig, baseWeight * vigPenalty)
        }

        val totalWeight = weightedEntries.sumOf { it.third }.coerceAtLeast(1e-6)
        val combinedProbs = DoubleArray(outcomeCount)
        var weightedOverround = 0.0

        for ((_, devig, w) in weightedEntries) {
            val normW = w / totalWeight
            weightedOverround += devig.overroundPercent * normW
            for (i in 0 until outcomeCount) {
                combinedProbs[i] += devig.fairProbabilities[i] * normW
            }
        }

        val probSum = combinedProbs.sum().coerceAtLeast(1e-6)
        val fairProbs = combinedProbs.map { (it / probSum).coerceIn(1e-6, 1.0 - 1e-6) }
        val fairOdds = fairProbs.map { 1.0 / it }

        // Confidence Score (0.40 .. 1.0):
        // - Has Pinnacle or Exchange? +high confidence
        // - Multiple sharp books agree? +bonus
        // - Wide overround (> 5%)? penalty
        val hasTier1Sharp = sharpQuotes.any {
            val k = it.bookmakerKey.lowercase()
            k == "pinnacle" || k.startsWith("betfair_ex") || k == "matchbook"
        }
        var confidence = when {
            sharpQuotes.size >= 2 && hasTier1Sharp -> 1.0
            hasTier1Sharp -> 0.90
            sharpQuotes.isNotEmpty() -> 0.78
            else -> 0.55 // Soft-book consensus only
        }
        if (weightedOverround > 6.0) {
            confidence -= ((weightedOverround - 6.0) * 0.035).coerceAtMost(0.28)
        }
        confidence = confidence.coerceIn(0.40, 1.0)

        val sortedContributors = weightedEntries
            .sortedByDescending { it.third }
            .map { it.first.bookmakerTitle.ifBlank { it.first.bookmakerKey } }
            .distinct()

        return SharpConsensusResult(
            fairProbabilities = fairProbs,
            fairDecimalOdds = fairOdds,
            weightedOverroundPercent = weightedOverround,
            confidenceScore = confidence,
            contributors = sortedContributors,
            primarySharpName = sortedContributors.firstOrNull() ?: "Consensus"
        )
    }
}

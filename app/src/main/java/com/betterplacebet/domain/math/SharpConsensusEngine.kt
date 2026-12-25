package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.DevigMethod
import kotlin.math.sqrt

data class BookmakerMarketQuote(
    val bookmakerKey: String,
    val bookmakerTitle: String,
    val rawOdds: List<Double>,
    val lastUpdateEpochMs: Long? = null
)

data class SharpConsensusResult(
    val fairProbabilities: List<Double>,
    val fairDecimalOdds: List<Double>,
    val weightedOverroundPercent: Double,
    val confidenceScore: Double, // 0.35 .. 1.0
    val dispersionStdDev: Double = 0.0, // Probability std-dev across sharp books (0.01 = 1%)
    val contributors: List<String>,
    val primarySharpName: String
)

/**
 * Quant Engine v3: Weighted Sharp Consensus Engine with:
 * 1. Betfair Exchange net-winnings commission adjustment (~2%) prior to devigging.
 * 2. Inter-bookmaker dispersion (standard deviation) tracking — penalizes confidence when sharp books disagree.
 * 3. Quote staleness and time-to-kickoff limit-depth adjustments for Uncertainty-Adjusted Kelly sizing.
 */
object SharpConsensusEngine {

    private const val BETFAIR_EXCHANGE_COMMISSION = 0.02
    private const val DISPERSION_PENALTY_THRESHOLD = 0.012 // 1.2% probability std-dev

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

    private fun isExchangeBookmaker(key: String): Boolean {
        val k = key.lowercase()
        return k.startsWith("betfair_ex") || k == "matchbook"
    }

    /**
     * Adjusts exchange decimal odds for net-winnings commission before devigging:
     * netOdds = 1 + (rawOdds - 1) * (1 - commission)
     */
    fun applyExchangeCommission(rawOdds: Double, commission: Double = BETFAIR_EXCHANGE_COMMISSION): Double {
        val safeRaw = rawOdds.coerceAtLeast(1.001)
        return 1.0 + (safeRaw - 1.0) * (1.0 - commission.coerceIn(0.0, 0.10))
    }

    fun computeConsensus(
        quotes: List<BookmakerMarketQuote>,
        method: DevigMethod,
        commenceTimeEpochMs: Long? = null,
        nowMs: Long = System.currentTimeMillis()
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
            val adjustedOdds = if (isExchangeBookmaker(q.bookmakerKey)) {
                q.rawOdds.map { applyExchangeCommission(it) }
            } else {
                q.rawOdds
            }
            val devig = DevigEngine.devig(adjustedOdds, method)

            // Slightly downweight books with unusually high vig (> 8%)
            val vigPenalty = if (devig.overroundPercent > 8.0) 0.7 else 1.0

            // Downweight stale quotes (> 30 minutes old) when timestamps are available
            val stalenessPenalty = q.lastUpdateEpochMs?.let { updated ->
                val ageMin = (nowMs - updated) / 60_000.0
                when {
                    ageMin > 180.0 -> 0.55
                    ageMin > 60.0 -> 0.75
                    ageMin > 30.0 -> 0.90
                    else -> 1.0
                }
            } ?: 1.0

            Triple(q, devig, baseWeight * vigPenalty * stalenessPenalty)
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

        // Compute weighted probability dispersion (max outcome std-dev across contributors)
        val dispersionStdDev = if (weightedEntries.size >= 2) {
            var maxStdDev = 0.0
            for (i in 0 until outcomeCount) {
                val meanP = fairProbs[i]
                var weightedVar = 0.0
                for ((_, devig, w) in weightedEntries) {
                    val diff = devig.fairProbabilities[i] - meanP
                    weightedVar += (w / totalWeight) * diff * diff
                }
                val std = sqrt(weightedVar.coerceAtLeast(0.0))
                if (std > maxStdDev) maxStdDev = std
            }
            maxStdDev
        } else {
            0.0
        }

        // Confidence Score (0.40 .. 1.0):
        // - Tier-1 sharp presence (Pinnacle / Betfair Exchange / Matchbook)
        // - Multiple sharp books agreeing
        // - Penalize wide overround (> 6%)
        // - Penalize sharp-book disagreement (dispersion > 1.2%)
        // - Penalize far-out early lines (> 48h before kickoff where sharp limits are low)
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
        if (dispersionStdDev > DISPERSION_PENALTY_THRESHOLD) {
            // e.g. 3% disagreement -> -0.11 confidence, 6% disagreement -> -0.29 confidence
            confidence -= ((dispersionStdDev - DISPERSION_PENALTY_THRESHOLD) * 6.0).coerceAtMost(0.35)
        }
        if (commenceTimeEpochMs != null) {
            val hoursToKickoff = (commenceTimeEpochMs - nowMs) / 3_600_000.0
            if (hoursToKickoff > 72.0) {
                confidence -= 0.08
            } else if (hoursToKickoff > 48.0) {
                confidence -= 0.04
            }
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
            dispersionStdDev = dispersionStdDev,
            contributors = sortedContributors,
            primarySharpName = sortedContributors.firstOrNull() ?: "Consensus"
        )
    }
}

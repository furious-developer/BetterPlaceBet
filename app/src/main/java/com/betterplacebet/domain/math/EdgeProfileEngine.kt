package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.NicheEdgeStat
import com.betterplacebet.domain.model.PersonalEdgeProfile
import com.betterplacebet.domain.model.SportType
import java.util.Locale
import kotlin.math.ln

/**
 * Closed-Loop Personal Edge Profile & Probability Calibration Engine.
 * Learns from the user's historical BetTracker ledger using Empirical Bayes shrinkage
 * so profitable CLV niches get prioritized while negative-CLV niches emit cautions,
 * and evaluates model probability calibration via Brier Score and Log-Loss.
 */
object EdgeProfileEngine {

    private const val SHRINKAGE_PRIOR_N = 8.0

    fun buildProfile(bets: List<BetRecord>): PersonalEdgeProfile {
        if (bets.isEmpty()) return PersonalEdgeProfile()

        val clvBets = bets.filter { it.clvPercent != null }

        // Probability calibration (Brier Score & Log-Loss) on settled bets with recorded fair odds
        val calBets = bets.filter {
            (it.status == BetStatus.WON || it.status == BetStatus.LOST) &&
                (it.closingSharpOdds ?: it.sharpFairOddsAtPlacement ?: 0.0) > 1.02
        }
        val brierScore = if (calBets.isNotEmpty()) {
            calBets.map { b ->
                val fairOdds = b.closingSharpOdds ?: b.sharpFairOddsAtPlacement!!
                val p = (1.0 / fairOdds).coerceIn(0.01, 0.99)
                val y = if (b.status == BetStatus.WON) 1.0 else 0.0
                (p - y) * (p - y)
            }.average()
        } else null

        val logLoss = if (calBets.isNotEmpty()) {
            calBets.map { b ->
                val fairOdds = b.closingSharpOdds ?: b.sharpFairOddsAtPlacement!!
                val p = (1.0 / fairOdds).coerceIn(0.01, 0.99)
                val y = if (b.status == BetStatus.WON) 1.0 else 0.0
                -(y * ln(p) + (1.0 - y) * ln(1.0 - p))
            }.average()
        } else null

        val bySport = SportType.entries.mapNotNull { sp ->
            val spBets = bets.filter { it.sport == sp }
            val stat = computeNicheStat(sp.displayName, spBets) ?: return@mapNotNull null
            sp to stat
        }.toMap()

        val byVenue = BookmakerVenue.entries.mapNotNull { v ->
            val vBets = bets.filter { it.bookmaker == v }
            val stat = computeNicheStat(v.displayName, vBets) ?: return@mapNotNull null
            v to stat
        }.toMap()

        return PersonalEdgeProfile(
            totalClvBets = clvBets.size,
            brierScore = brierScore,
            logLoss = logLoss,
            calibrationSampleSize = calBets.size,
            bySport = bySport,
            byVenue = byVenue
        )
    }

    /**
     * Returns a bounded score adjustment ([-12..+12]) and optional Croatian note for TopPicksEngine.
     */
    fun evaluateNicheAdjustment(
        profile: PersonalEdgeProfile,
        sport: SportType,
        venue: BookmakerVenue?
    ): Pair<Double, String?> {
        val spStat = profile.bySport[sport]
        val vStat = venue?.let { profile.byVenue[it] }

        val combinedShrunkClv = when {
            spStat != null && vStat != null -> spStat.shrunkClvPercent * 0.6 + vStat.shrunkClvPercent * 0.4
            spStat != null -> spStat.shrunkClvPercent
            vStat != null -> vStat.shrunkClvPercent
            else -> return 0.0 to null
        }

        val scoreDelta = (combinedShrunkClv * 2.5).coerceIn(-12.0, 12.0)
        val note = when {
            spStat != null && spStat.sampleSize >= 5 && spStat.avgClvPercent >= 1.5 ->
                "🎯 Tvoja jaka niša (${sport.shortCode}: +${fmt(spStat.avgClvPercent)}% CLV na ${spStat.sampleSize} oklada)"
            spStat != null && spStat.sampleSize >= 5 && spStat.avgClvPercent <= -1.5 ->
                "⚠️ Oprez: tvoj ${sport.shortCode} CLV je ${fmt(spStat.avgClvPercent)}% (${spStat.sampleSize} oklada)"
            vStat != null && vStat.sampleSize >= 5 && vStat.avgClvPercent <= -1.5 ->
                "⚠️ Oprez: ${vStat.label} ima negativan CLV (${fmt(vStat.avgClvPercent)}%)"
            else -> null
        }
        return scoreDelta to note
    }

    private fun computeNicheStat(label: String, nicheBets: List<BetRecord>): NicheEdgeStat? {
        val clvs = nicheBets.mapNotNull { it.clvPercent }
        if (clvs.size < 3) return null
        val avgClv = clvs.average()
        val shrunk = (clvs.size.toDouble() / (clvs.size.toDouble() + SHRINKAGE_PRIOR_N)) * avgClv
        val settled = nicheBets.filter { it.status == BetStatus.WON || it.status == BetStatus.LOST }
        val staked = settled.sumOf { it.stakeEur }
        val profit = settled.sumOf { it.realizedProfitEur }
        val roi = if (staked > 0.0) (profit / staked) * 100.0 else 0.0
        return NicheEdgeStat(
            label = label,
            sampleSize = clvs.size,
            avgClvPercent = avgClv,
            shrunkClvPercent = shrunk,
            roiPercent = roi
        )
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)
}

package com.betterplacebet.domain.math

import com.betterplacebet.domain.model.DerivedAltLines
import com.betterplacebet.domain.model.DerivedAltOutcome
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.SportType
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Zero-API-cost Gaussian (NBA/NFL) & Skellam/Poisson (NHL) Alt-Line Fair Odds Engine.
 * Infers implied scoring means from the sharp main Spread, Moneyline, and Total lines and
 * derives no-vig fair odds for alternate spreads, alternate totals, and team totals.
 */
object AltLineDerivedOddsEngine {

    fun deriveForCard(card: MatchOddsCard): DerivedAltLines? {
        return when (card.sport) {
            SportType.NBA, SportType.NFL -> deriveGaussianSport(card)
            SportType.NHL -> deriveNhlPoisson(card)
            else -> null
        }
    }

    fun deriveGaussian(
        sport: SportType,
        homeTeam: String,
        awayTeam: String,
        homeSpreadPoint: Double?,
        homeSpreadFairProb: Double?,
        homeMoneylineFairProb: Double?,
        totalPoint: Double?,
        overFairProb: Double?
    ): DerivedAltLines? {
        if (sport != SportType.NBA && sport != SportType.NFL) return null
        val sigmaMargin = if (sport == SportType.NBA) 12.0 else 13.4
        val sigmaTotal = if (sport == SportType.NBA) 18.5 else 13.8
        val defaultTotal = if (sport == SportType.NBA) 224.5 else 44.5

        // Infer expected home margin: muMargin = E[Home - Away]
        // Covering homeSpreadPoint means: (Home - Away) + homeSpreadPoint > 0 => (Home - Away) > -homeSpreadPoint
        val muMargin = when {
            homeSpreadPoint != null && homeSpreadFairProb != null -> {
                val z = inverseNormalCdf(homeSpreadFairProb.coerceIn(0.02, 0.98))
                -homeSpreadPoint + z * sigmaMargin
            }
            homeMoneylineFairProb != null -> {
                inverseNormalCdf(homeMoneylineFairProb.coerceIn(0.02, 0.98)) * sigmaMargin
            }
            else -> return null
        }

        val muTotal = if (totalPoint != null && overFairProb != null) {
            val zOver = inverseNormalCdf(overFairProb.coerceIn(0.02, 0.98))
            totalPoint + zOver * sigmaTotal
        } else {
            defaultTotal
        }

        val impliedHome = ((muTotal + muMargin) * 0.5).coerceAtLeast(if (sport == SportType.NBA) 75.0 else 7.0)
        val impliedAway = ((muTotal - muMargin) * 0.5).coerceAtLeast(if (sport == SportType.NBA) 75.0 else 7.0)

        val baseSpreadHalf = roundToHalf(-muMargin)
        val spreadSteps = if (sport == SportType.NBA) listOf(-4.0, -2.0, 2.0, 4.0) else listOf(-3.5, -1.5, 1.5, 3.5)
        val altSpreads = spreadSteps.map { delta ->
            val pt = roundToHalf(baseSpreadHalf + delta)
            // P(Home - Away > -pt) = 1 - Phi((-pt - muMargin) / sigmaMargin)
            val pCover = (1.0 - normalCdf((-pt - muMargin) / sigmaMargin)).coerceIn(0.02, 0.98)
            val sign = if (pt > 0) "+" else ""
            DerivedAltOutcome(
                marketLabel = "Alt Spread (${sport.shortCode})",
                selectionLabel = "${homeTeam.take(12)} $sign${fmtHalf(pt)}",
                fairProbability = pCover,
                fairDecimalOdds = 1.0 / pCover
            )
        }

        val baseTotalHalf = roundToHalf(muTotal)
        val totalSteps = if (sport == SportType.NBA) listOf(-6.0, -3.0, 3.0, 6.0) else listOf(-4.0, -2.0, 2.0, 4.0)
        val altTotals = totalSteps.map { delta ->
            val pt = roundToHalf(baseTotalHalf + delta)
            val pOver = (1.0 - normalCdf((pt - muTotal) / sigmaTotal)).coerceIn(0.02, 0.98)
            val isOver = delta <= 0.0
            val pSel = if (isOver) pOver else (1.0 - pOver)
            DerivedAltOutcome(
                marketLabel = "Alt Total (${sport.shortCode})",
                selectionLabel = "${if (isOver) "Over" else "Under"} ${fmtHalf(pt)}",
                fairProbability = pSel,
                fairDecimalOdds = 1.0 / pSel
            )
        }

        val sigmaTeam = sigmaTotal / sqrt(2.0)
        val homeLine = roundToHalf(impliedHome)
        val awayLine = roundToHalf(impliedAway)
        val pHomeOver = (1.0 - normalCdf((homeLine - impliedHome) / sigmaTeam)).coerceIn(0.05, 0.95)
        val pAwayOver = (1.0 - normalCdf((awayLine - impliedAway) / sigmaTeam)).coerceIn(0.05, 0.95)

        val teamTotals = listOf(
            DerivedAltOutcome("Team Total", "${homeTeam.take(10)} Ov ${fmtHalf(homeLine)}", pHomeOver, 1.0 / pHomeOver),
            DerivedAltOutcome("Team Total", "${homeTeam.take(10)} Un ${fmtHalf(homeLine)}", 1.0 - pHomeOver, 1.0 / (1.0 - pHomeOver)),
            DerivedAltOutcome("Team Total", "${awayTeam.take(10)} Ov ${fmtHalf(awayLine)}", pAwayOver, 1.0 / pAwayOver),
            DerivedAltOutcome("Team Total", "${awayTeam.take(10)} Un ${fmtHalf(awayLine)}", 1.0 - pAwayOver, 1.0 / (1.0 - pAwayOver))
        )

        return DerivedAltLines(
            sport = sport,
            modelLabel = "Gaussian (${sport.shortCode} σ=${fmtHalf(sigmaMargin)})",
            impliedHomeScore = impliedHome,
            impliedAwayScore = impliedAway,
            altSpreads = altSpreads,
            altTotals = altTotals,
            teamTotals = teamTotals
        )
    }

    private fun deriveGaussianSport(card: MatchOddsCard): DerivedAltLines? {
        val h2h = card.markets.firstOrNull { it.marketKey == "h2h" && it.outcomes.size >= 2 }
        val spreads = card.markets.firstOrNull { it.marketKey == "spreads" && it.outcomes.size >= 2 }
        val totals = card.markets.firstOrNull { it.marketKey == "totals" && it.outcomes.size >= 2 }

        val homeSpread = spreads?.outcomes?.firstOrNull { it.name.contains(card.homeTeam, true) }
            ?: spreads?.outcomes?.firstOrNull()
        val homeMl = h2h?.outcomes?.firstOrNull { it.name.contains(card.homeTeam, true) }
            ?: h2h?.outcomes?.firstOrNull()
        val overOut = totals?.outcomes?.firstOrNull { it.name.contains("over", true) }

        return deriveGaussian(
            sport = card.sport,
            homeTeam = card.homeTeam,
            awayTeam = card.awayTeam,
            homeSpreadPoint = homeSpread?.point,
            homeSpreadFairProb = homeSpread?.fairProbability,
            homeMoneylineFairProb = homeMl?.fairProbability,
            totalPoint = overOut?.point,
            overFairProb = overOut?.fairProbability
        )
    }

    /**
     * NHL Skellam/Poisson derived alt pucklines (-1.5, +1.5) and alternate totals (4.5, 5.5, 6.5, 7.5).
     */
    fun deriveNhlPoisson(card: MatchOddsCard): DerivedAltLines? {
        val h2h = card.markets.firstOrNull { it.marketKey == "h2h" && it.outcomes.size >= 2 } ?: return null
        val homeOut = h2h.outcomes.firstOrNull { it.name.contains(card.homeTeam, true) } ?: h2h.outcomes.first()
        val totals = card.markets.firstOrNull { it.marketKey == "totals" && it.outcomes.size >= 2 }
        val overOut = totals?.outcomes?.firstOrNull { it.name.contains("over", true) }

        return deriveNhlFromProbs(
            homeTeam = card.homeTeam,
            awayTeam = card.awayTeam,
            homeWinProb = homeOut.fairProbability,
            totalPoint = overOut?.point ?: 6.0,
            overTotalProb = overOut?.fairProbability ?: 0.50
        )
    }

    fun deriveNhlFromProbs(
        homeTeam: String,
        awayTeam: String,
        homeWinProb: Double,
        totalPoint: Double = 6.0,
        overTotalProb: Double = 0.50
    ): DerivedAltLines {
        val targetHomeWin = homeWinProb.coerceIn(0.15, 0.85)
        // Expected regulation goals total (approx totalPoint adjusted by overProb)
        val totalGoals = (totalPoint + (overTotalProb - 0.5) * 1.4).coerceIn(4.2, 7.8)
        // Solve split lambdaH + lambdaA = totalGoals matching targetHomeWin (with OT coin-flip on ties)
        var low = 0.25
        var high = 0.75
        repeat(40) {
            val mid = (low + high) * 0.5
            val lh = totalGoals * mid
            val la = totalGoals * (1.0 - mid)
            val pWin = nhlWinProbWithOt(lh, la)
            if (pWin < targetHomeWin) low = mid else high = mid
        }
        val share = (low + high) * 0.5
        val lh = totalGoals * share
        val la = totalGoals * (1.0 - share)

        var pHomeMinus15 = 0.0
        var pHomePlus15 = 0.0
        var pOver45 = 0.0
        var pOver55 = 0.0
        var pOver65 = 0.0
        var pHomeOver25 = 0.0
        var pAwayOver25 = 0.0

        for (h in 0..10) {
            val ph = PoissonDerivedOddsEngine.poissonPmf(h, lh)
            if (h >= 3) pHomeOver25 += ph
            for (a in 0..10) {
                val p = ph * PoissonDerivedOddsEngine.poissonPmf(a, la)
                if (h == 0 && a >= 3) pAwayOver25 += PoissonDerivedOddsEngine.poissonPmf(a, la)
                if (h - a >= 2) pHomeMinus15 += p
                if (h - a >= -1) pHomePlus15 += p
                if (h + a >= 5) pOver45 += p
                if (h + a >= 6) pOver55 += p
                if (h + a >= 7) pOver65 += p
            }
        }
        // Recalculate pAwayOver25 cleanly
        pAwayOver25 = (3..10).sumOf { PoissonDerivedOddsEngine.poissonPmf(it, la) }

        val altSpreads = listOf(
            DerivedAltOutcome("Puckline", "${homeTeam.take(12)} -1.5", pHomeMinus15.coerceIn(0.05, 0.95), 1.0 / pHomeMinus15.coerceIn(0.05, 0.95)),
            DerivedAltOutcome("Puckline", "${awayTeam.take(12)} +1.5", (1.0 - pHomeMinus15).coerceIn(0.05, 0.95), 1.0 / (1.0 - pHomeMinus15).coerceIn(0.05, 0.95)),
            DerivedAltOutcome("Puckline", "${homeTeam.take(12)} +1.5", pHomePlus15.coerceIn(0.05, 0.95), 1.0 / pHomePlus15.coerceIn(0.05, 0.95)),
            DerivedAltOutcome("Puckline", "${awayTeam.take(12)} -1.5", (1.0 - pHomePlus15).coerceIn(0.05, 0.95), 1.0 / (1.0 - pHomePlus15).coerceIn(0.05, 0.95))
        )

        val altTotals = listOf(
            DerivedAltOutcome("Alt Total (NHL)", "Over 4.5", pOver45.coerceIn(0.05, 0.95), 1.0 / pOver45.coerceIn(0.05, 0.95)),
            DerivedAltOutcome("Alt Total (NHL)", "Over 5.5", pOver55.coerceIn(0.05, 0.95), 1.0 / pOver55.coerceIn(0.05, 0.95)),
            DerivedAltOutcome("Alt Total (NHL)", "Under 5.5", (1.0 - pOver55).coerceIn(0.05, 0.95), 1.0 / (1.0 - pOver55).coerceIn(0.05, 0.95)),
            DerivedAltOutcome("Alt Total (NHL)", "Over 6.5", pOver65.coerceIn(0.05, 0.95), 1.0 / pOver65.coerceIn(0.05, 0.95))
        )

        val teamTotals = listOf(
            DerivedAltOutcome("Team Total", "${homeTeam.take(10)} Ov 2.5", pHomeOver25.coerceIn(0.05, 0.95), 1.0 / pHomeOver25.coerceIn(0.05, 0.95)),
            DerivedAltOutcome("Team Total", "${awayTeam.take(10)} Ov 2.5", pAwayOver25.coerceIn(0.05, 0.95), 1.0 / pAwayOver25.coerceIn(0.05, 0.95))
        )

        return DerivedAltLines(
            sport = SportType.NHL,
            modelLabel = "Skellam / Poisson (NHL)",
            impliedHomeScore = lh,
            impliedAwayScore = la,
            altSpreads = altSpreads,
            altTotals = altTotals,
            teamTotals = teamTotals
        )
    }

    private fun nhlWinProbWithOt(lh: Double, la: Double): Double {
        var pRegWin = 0.0
        var pDraw = 0.0
        for (h in 0..10) {
            val ph = PoissonDerivedOddsEngine.poissonPmf(h, lh)
            for (a in 0..10) {
                val p = ph * PoissonDerivedOddsEngine.poissonPmf(a, la)
                if (h > a) pRegWin += p else if (h == a) pDraw += p
            }
        }
        return pRegWin + 0.5 * pDraw
    }

    /** Standard normal CDF using Abramowitz & Stegun 7.1.26 approximation (accuracy < 1.5e-7). */
    internal fun normalCdf(z: Double): Double {
        val x = abs(z)
        val t = 1.0 / (1.0 + 0.2316419 * x)
        val d = 0.3989422804014327 * exp(-0.5 * x * x)
        val poly = t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))))
        val tail = (d * poly).coerceIn(1e-9, 0.5)
        return if (z >= 0.0) 1.0 - tail else tail
    }

    /** Rational approximation for inverse standard normal CDF (Acklam's algorithm). */
    internal fun inverseNormalCdf(p: Double): Double {
        val clamped = p.coerceIn(1e-6, 1.0 - 1e-6)
        val a = doubleArrayOf(-3.969683028665376e+01, 2.209460984245205e+02, -2.759285104469687e+02, 1.383577518672690e+02, -3.066479806614716e+01, 2.506628277459239e+00)
        val b = doubleArrayOf(-5.447609879822406e+01, 1.615858368580409e+02, -1.556989798598866e+02, 6.680131188771972e+01, -1.328068155288572e+01)
        val c = doubleArrayOf(-7.784894002430293e-03, -3.223964580411365e-01, -2.400758277161838e+00, -2.549732539343734e+00, 4.374664141464968e+00, 2.938163982698783e+00)
        val d = doubleArrayOf(7.784695709041462e-03, 3.224671290700398e-01, 2.445134137142996e+00, 3.754408661907416e+00)

        val pLow = 0.02425
        val pHigh = 1.0 - pLow
        return when {
            clamped < pLow -> {
                val q = sqrt(-2.0 * ln(clamped))
                (((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
                    ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
            }
            clamped <= pHigh -> {
                val q = clamped - 0.5
                val r = q * q
                (((((a[0] * r + a[1]) * r + a[2]) * r + a[3]) * r + a[4]) * r + a[5]) * q /
                    (((((b[0] * r + b[1]) * r + b[2]) * r + b[3]) * r + b[4]) * r + 1.0)
            }
            else -> {
                val q = sqrt(-2.0 * ln(1.0 - clamped))
                -(((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
                    ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
            }
        }
    }

    private fun roundToHalf(v: Double): Double = round(v * 2.0) / 2.0
    private fun fmtHalf(v: Double): String = String.format(Locale.US, "%.1f", v)
}

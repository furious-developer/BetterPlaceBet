package com.betterplacebet.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class LiveStatItem(
    val label: String,
    val homeValue: String,
    val awayValue: String
)

@Serializable
data class LiveTimelineEvent(
    val clock: String,
    val type: String, // "GOAL", "YELLOW", "RED", "SCORE", "INFO"
    val team: String,
    val detail: String
)

@Serializable
data class LiveMatchInfo(
    val espnEventId: String,
    val espnPath: String,
    val leagueLabel: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeScore: String,
    val awayScore: String,
    val statusClock: String, // e.g., "67'", "HT", "Q3 04:22", "FT", "18:00"
    val isLive: Boolean,
    val isFinished: Boolean,
    val startTimeEpochMs: Long? = null,
    val stats: List<LiveStatItem> = emptyList(),
    val timeline: List<LiveTimelineEvent> = emptyList(),
    val lastUpdatedMs: Long = System.currentTimeMillis()
)

@Serializable
data class LiveTapePoint(
    val id: Long = 0L,
    val eventId: String,
    val timestampMs: Long,
    val clockLabel: String,
    val homeScore: String,
    val awayScore: String,
    val sharpOddsHome: Double,
    val sharpOddsDraw: Double? = null,
    val sharpOddsAway: Double,
    val polymarketHomePrice: Double? = null,
    val eventNote: String = ""
)

@Serializable
data class OutcomeOdds(
    val name: String,
    val point: Double? = null,
    val sharpRawOdds: Double,
    val sharpBookmaker: String,
    val fairProbability: Double,
    val fairDecimalOdds: Double,
    val previousSharpOdds: Double? = null,
    val bestSoftOdds: Double? = null,
    val bestSoftBookmaker: String? = null,
    val bestSoftBookmakerKey: String? = null,
    val polymarketPrice: Double? = null,
    val polymarketDecimalOdds: Double? = null,
    val azuroDecimalOdds: Double? = null,
    val azuroOutcomeId: String? = null,
    val azuroConditionId: String? = null,
    val consensusConfidence: Double = 1.0,
    val consensusDispersionStdDev: Double = 0.0,
    val steamVelocityPctPerHour: Double? = null,
    val sharpContributors: List<String> = emptyList()
) {
    val lineMovementDirection: Int
        get() = when {
            previousSharpOdds == null -> 0
            sharpRawOdds < previousSharpOdds - 0.015 -> -1
            sharpRawOdds > previousSharpOdds + 0.015 -> 1
            else -> 0
        }

    val isSteamMove: Boolean
        get() = previousSharpOdds != null &&
            ((previousSharpOdds - sharpRawOdds) / previousSharpOdds) >= 0.04
}

@Serializable
data class MarketLine(
    val marketKey: String,
    val marketLabel: String,
    val outcomes: List<OutcomeOdds>,
    val overroundPercent: Double,
    val devigMethod: DevigMethod,
    val consensusConfidence: Double = 1.0,
    val consensusDispersionStdDev: Double = 0.0,
    val sharpSourcesLabel: String = ""
)

@Serializable
data class DerivedFootballMarkets(
    val lambdaHome: Double,
    val lambdaAway: Double,
    val bttsYesFairOdds: Double,
    val bttsNoFairOdds: Double,
    val doubleChance1XFairOdds: Double,
    val doubleChanceX2FairOdds: Double,
    val doubleChance12FairOdds: Double,
    val over15FairOdds: Double,
    val under15FairOdds: Double,
    val over25FairOdds: Double,
    val under25FairOdds: Double,
    val over35FairOdds: Double,
    val under35FairOdds: Double,
    val homeOver05FairOdds: Double,
    val homeOver15FairOdds: Double,
    val awayOver05FairOdds: Double,
    val awayOver15FairOdds: Double,
    val topCorrectScores: List<Pair<String, Double>>,
    val calibratedLeagueLabel: String = "Default (2.65)",
    val appliedRho: Double = -0.06
)

@Serializable
data class DerivedAltOutcome(
    val marketLabel: String,
    val selectionLabel: String,
    val fairProbability: Double,
    val fairDecimalOdds: Double
)

@Serializable
data class DerivedAltLines(
    val sport: SportType,
    val modelLabel: String,
    val impliedHomeScore: Double,
    val impliedAwayScore: Double,
    val altSpreads: List<DerivedAltOutcome>,
    val altTotals: List<DerivedAltOutcome>,
    val teamTotals: List<DerivedAltOutcome>
)

@Serializable
data class LiveInPlayProjection(
    val sport: SportType,
    val elapsedLabel: String,
    val remainingFraction: Double,
    val homeWinProb: Double,
    val drawProb: Double?, // Non-null for 3-way Football
    val awayWinProb: Double,
    val homeFairOdds: Double,
    val drawFairOdds: Double?,
    val awayFairOdds: Double,
    val projectedTotalRemaining: Double,
    val overNext05FairOdds: Double? = null,
    val overNext15FairOdds: Double? = null,
    val momentumNoteHr: String = "",
    val redCardNoteHr: String? = null,
    val hedgeOrValueSignalHr: String? = null
)

@Serializable
data class BookmakerMatrixRow(
    val bookmakerName: String,
    val isSharp: Boolean,
    val outcomeOdds: List<Double>,
    val bestEvVsConsensusPercent: Double,
    val hasOutlier: Boolean
)

@Serializable
data class MonteCarloReport(
    val sampleSize: Int,
    val avgClvPercent: Double?,
    val clvZScore: Double?,
    val clvPValue: Double?,
    val skillVerdict: String,
    val simulatedEdgePercent: Double,
    val simulatedAvgOdds: Double,
    val startingBankrollEur: Double,
    val medianEndingBankrollEur: Double,
    val p5BankrollEur: Double,
    val p95BankrollEur: Double,
    val riskOfRuinPercent: Double,
    val expectedMaxDrawdownPercent: Double,
    val p5Curve: List<Double>,
    val medianCurve: List<Double>,
    val p95Curve: List<Double>,
    val brierScore: Double? = null,
    val logLoss: Double? = null,
    val calibrationSampleSize: Int = 0
)

@Serializable
data class NicheEdgeStat(
    val label: String,
    val sampleSize: Int,
    val avgClvPercent: Double,
    val shrunkClvPercent: Double,
    val roiPercent: Double
)

@Serializable
data class PersonalEdgeProfile(
    val totalClvBets: Int = 0,
    val brierScore: Double? = null,
    val logLoss: Double? = null,
    val calibrationSampleSize: Int = 0,
    val bySport: Map<SportType, NicheEdgeStat> = emptyMap(),
    val byVenue: Map<BookmakerVenue, NicheEdgeStat> = emptyMap()
)

@Serializable
data class AzuroOutcome(
    val outcomeId: String,
    val label: String,
    val decimalOdds: Double,
    val conditionId: String = "",
    val marketLabel: String = "Match Result",
    val sharpFairOdds: Double? = null
)

@Serializable
data class AzuroMarketCard(
    val gameId: String,
    val title: String,
    val league: String,
    val sportGuess: SportType?,
    val startsAtEpochMs: Long,
    val outcomes: List<AzuroOutcome>,
    val dappUrl: String,
    val isLiveAzuroFeed: Boolean = true,
    val sourceNote: String = "Azuro V3 · Polygon USDT (0% porez)"
)

@Serializable
data class AzuroSlipLeg(
    val id: String, // "${gameId}_${conditionId}_${outcomeId}"
    val gameId: String,
    val conditionId: String,
    val outcomeId: String,
    val matchTitle: String,
    val sport: SportType,
    val marketLabel: String,
    val selectionLabel: String,
    val decimalOdds: Double,
    val sharpFairOdds: Double? = null,
    val dappUrl: String = ""
)

@Serializable
data class AzuroSlipQuote(
    val combinedOdds: Double,
    val maxBetUsdt: Double? = null,
    val fromLiveRelayer: Boolean = false
)

@Serializable
data class TopRecommendedPick(
    val rank: Int,
    val eventId: String,
    val sport: SportType,
    val leagueName: String,
    val matchTitle: String,
    val marketLabel: String,
    val recommendedSelection: String,
    val badgeLabel: String,
    val badgeType: String, // "ARB", "EV", "STEAM", "WATCHLIST"
    val isActionable: Boolean = true,
    val bestVenue: BookmakerVenue? = null,
    val bestVenueLabel: String = "",
    val fairDecimalOdds: Double,
    val referenceOdds: Double,
    val minEvOddsCrypto: Double,
    val minEvOddsHrNet: Double,
    val evPercentCrypto: Double?,
    val netEvPercent: Double? = null,
    val recommendedStakeEur: Double = 0.0,
    val confidencePercent: Int,
    val dispersionPercent: Double = 0.0,
    val hasExistingExposureWarning: Boolean = false,
    val personalEdgeNoteHr: String? = null,
    val azuroConditionId: String? = null,
    val azuroOutcomeId: String? = null,
    val reasonHr: String,
    val commenceTimeEpochMs: Long,
    val isLive: Boolean = false
)

@Serializable
data class SuggestedCombo(
    val legs: List<TopRecommendedPick>,
    val venue: BookmakerVenue,
    val combinedOdds: Double,
    val combinedFairOdds: Double,
    val comboNetEvPercent: Double,
    val singlesAvgEvPercent: Double,
    val comboBeatsSingles: Boolean,
    val recommendedStakeEur: Double,
    val summaryHr: String
)

@Serializable
data class TopPicksBundle(
    val playNow: List<TopRecommendedPick> = emptyList(),
    val watchlist: List<TopRecommendedPick> = emptyList(),
    val suggestedCombo: SuggestedCombo? = null,
    val simultaneousKellyScaleApplied: Double = 1.0
) {
    val isEmpty: Boolean get() = playNow.isEmpty() && watchlist.isEmpty()
}

@Serializable
data class AutoSettleCandidate(
    val bet: BetRecord,
    val finalScoreText: String,
    val suggestedStatus: BetStatus,
    val reason: String
)

@Serializable
data class MatchOddsCard(
    val eventId: String,
    val sport: SportType,
    val leagueName: String,
    val homeTeam: String,
    val awayTeam: String,
    val commenceTimeEpochMs: Long,
    val fetchedAtEpochMs: Long,
    val isPropOrNiche: Boolean,
    val sharpSourceName: String,
    val markets: List<MarketLine>,
    val matchedPolymarket: PolymarketEventCard? = null,
    val matchedAzuro: AzuroMarketCard? = null,
    val polymarketArbPercent: Double? = null,
    val liveInfo: LiveMatchInfo? = null,
    val isPinned: Boolean = false,
    val bookmakerMatrix: List<BookmakerMatrixRow> = emptyList()
) {
    val matchTitle: String get() = "$homeTeam vs $awayTeam"

    val hasEdgeSignal: Boolean
        get() = (polymarketArbPercent ?: 0.0) > 0.0 ||
            markets.any { m ->
                m.outcomes.any { o ->
                    o.isSteamMove ||
                        (o.azuroDecimalOdds != null && (o.fairProbability * o.azuroDecimalOdds - 1.0) > 0.01) ||
                        (o.polymarketDecimalOdds != null && (o.fairProbability * o.polymarketDecimalOdds - 1.0) > 0.01) ||
                        (o.bestSoftOdds != null && (o.fairProbability * o.bestSoftOdds - 1.0) > 0.01)
                }
            }
}

@Serializable
data class PolymarketOutcome(
    val label: String,
    val tokenId: String,
    val sharePrice: Double,
    val decimalOdds: Double,
    val bestBid: Double? = null,
    val bestAsk: Double? = null,
    val vwapPriceFor100Usd: Double? = null,
    val spreadPercent: Double? = null,
    val liquidityUsd: Double = 0.0
) {
    val effectiveFillPrice: Double
        get() = vwapPriceFor100Usd?.takeIf { it in 0.01..0.99 } ?: sharePrice

    val effectiveFillDecimalOdds: Double
        get() = 1.0 / effectiveFillPrice
}

@Serializable
data class PolymarketEventCard(
    val id: String,
    val slug: String,
    val title: String,
    val question: String,
    val sportGuess: SportType?,
    val endDateEpochMs: Long?,
    val volumeUsd: Double,
    val liquidityUsd: Double,
    val outcomes: List<PolymarketOutcome>,
    val fetchedAtEpochMs: Long
)

@Serializable
data class TaxBreakdown(
    val grossStake: Double,
    val effectiveStake: Double,
    val mtFeeAmount: Double,
    val grossPayout: Double,
    val grossWinnings: Double,
    val taxAmount: Double,
    val netPayout: Double,
    val netProfit: Double,
    val netEffectiveOdds: Double,
    val mtApplied: Boolean,
    val taxApplied: Boolean,
    val slippageAppliedPercent: Double = 0.0
)

@Serializable
data class TicketSplitRecommendation(
    val ticketCount: Int,
    val stakePerTicketEur: Double,
    val singleTicketTaxEur: Double,
    val splitTotalTaxEur: Double,
    val taxSavedEur: Double,
    val singleNetEffectiveOdds: Double,
    val splitNetEffectiveOdds: Double
)

@Serializable
data class TiltGuardStatus(
    val enabled: Boolean = true,
    val dailyLossEur: Double = 0.0,
    val weeklyLossEur: Double = 0.0,
    val dailyLimitEur: Double = 50.0,
    val weeklyLimitEur: Double = 120.0,
    val isDailyTriggered: Boolean = false,
    val isWeeklyTriggered: Boolean = false
) {
    val isCooldownActive: Boolean get() = enabled && (isDailyTriggered || isWeeklyTriggered)
    val kellyScaleFactor: Double get() = if (isCooldownActive) 0.5 else 1.0
}

@Serializable
data class EvEvaluationResult(
    val fairProbability: Double,
    val fairOdds: Double,
    val offeredRawOdds: Double,
    val taxBreakdown: TaxBreakdown,
    val evPercent: Double,
    val fullKellyFraction: Double,
    val fractionalKellyFraction: Double,
    val appliedFraction: Double,
    val rawKellyStake: Double,
    val recommendedStake: Double,
    val isCappedByMaxBet: Boolean,
    val isCappedByPortfolioExposure: Boolean = false,
    val isTiltCooldownHalved: Boolean = false,
    val confidenceScaleApplied: Double = 1.0,
    val maxBetCapStake: Double,
    val remainingPortfolioCapacityEur: Double = Double.MAX_VALUE,
    val expectedProfitEur: Double,
    val minProfitableRawOdds: Double,
    val ticketSplitRecommendation: TicketSplitRecommendation? = null
)

@Serializable
data class LiveHedgeComparison(
    val originalStakeEur: Double,
    val originalNetPayoutIfWinsEur: Double,
    val hedgeStakeEur: Double,
    val hedgeVenue: BookmakerVenue,
    val hedgeNetEffectiveOdds: Double,
    val manualHedgeGuaranteedProfitEur: Double,
    val manualHedgeTotalReturnEur: Double,
    val bookieCashoutOfferEur: Double?,
    val bookieCashoutNetProfitEur: Double?,
    val cashoutShortfallEur: Double?,
    val manualHedgeBeatsCashout: Boolean
)

@Serializable
data class ParlayLegInput(
    val label: String,
    val fairOdds: Double,
    val offeredRawOdds: Double
)

@Serializable
data class ParlayEvaluationResult(
    val legsCount: Int,
    val totalStakeEur: Double,
    val combinedRawOdds: Double,
    val combinedFairProbability: Double,
    val combinedFairOdds: Double,
    val parlayTaxBreakdown: TaxBreakdown,
    val parlayEvPercent: Double,
    val parlayExpectedProfitEur: Double,
    val singlesExpectedProfitEur: Double,
    val singlesAvgEvPercent: Double,
    val parlayIsBetterThanSingles: Boolean,
    val ticketSplitRecommendation: TicketSplitRecommendation?
)

@Serializable
data class ArbLegInput(
    val label: String,
    val rawOdds: Double,
    val venue: BookmakerVenue,
    val applyMt: Boolean,
    val applyTax: Boolean,
    val slippagePercent: Double = 0.0
)

@Serializable
data class ArbLegResult(
    val label: String,
    val venue: BookmakerVenue,
    val rawOdds: Double,
    val netEffectiveOdds: Double,
    val stakeEur: Double,
    val netPayoutEur: Double,
    val netProfitEur: Double,
    val taxAmountEur: Double,
    val mtFeeEur: Double
)

@Serializable
data class ArbitrageResult(
    val totalStakeEur: Double,
    val legs: List<ArbLegResult>,
    val guaranteedMinProfitEur: Double,
    val guaranteedRoiPercent: Double,
    val impliedProbSumPercent: Double,
    val isArbitrage: Boolean
)

@Serializable
enum class BonusMode(val label: String) {
    FREEBET_SNR("Freebet (SNR – Stake Not Returned)"),
    RISK_FREE_SR("Bonus / Risk-Free (SR – Stake Returned)")
}

@Serializable
data class BonusHedgeResult(
    val mode: BonusMode,
    val bonusStakeEur: Double,
    val hedgeStakeEur: Double,
    val backNetPayoutIfWins: Double,
    val hedgeNetPayoutIfWins: Double,
    val guaranteedCashProfitEur: Double,
    val conversionPercent: Double,
    val backEffectiveOdds: Double,
    val hedgeEffectiveOdds: Double
)

@Serializable
data class SlipOcrResult(
    val matchName: String,
    val market: String,
    val selection: String,
    val decimalOdds: Double,
    val detectedBookmaker: String? = null,
    val confidenceNote: String = "",
    val autoMatchedFairOdds: Double? = null,
    val autoMatchedEventTitle: String? = null,
    val autoMatchedSharpSource: String? = null,
    val batchLegs: List<ParlayLegInput> = emptyList()
) {
    val isMultiLegParlay: Boolean get() = batchLegs.size >= 2
}

@Serializable
data class BetRecord(
    val id: Long = 0L,
    val matchName: String,
    val sport: SportType,
    val market: String,
    val selection: String,
    val bookmaker: BookmakerVenue,
    val stakeEur: Double,
    val rawOdds: Double,
    val netEffectiveOdds: Double,
    val hrMtApplied: Boolean,
    val hrTaxApplied: Boolean,
    val sharpFairOddsAtPlacement: Double? = null,
    val closingSharpOdds: Double? = null,
    val evPercentAtPlacement: Double? = null,
    val status: BetStatus = BetStatus.PENDING,
    val notes: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val settledAtMs: Long? = null
) {
    val realizedProfitEur: Double
        get() = when (status) {
            BetStatus.WON -> stakeEur * (netEffectiveOdds - 1.0)
            BetStatus.LOST -> -stakeEur
            BetStatus.VOID, BetStatus.PENDING -> 0.0
        }

    val clvPercent: Double?
        get() = closingSharpOdds?.takeIf { it > 1.0 }?.let { closeFair ->
            ((netEffectiveOdds / closeFair) - 1.0) * 100.0
        }
}

@Serializable
data class BookmakerStats(
    val bookmaker: BookmakerVenue,
    val totalBets: Int,
    val settledBets: Int,
    val pendingBets: Int,
    val wonBets: Int,
    val totalStakedSettled: Double,
    val openExposureEur: Double,
    val netProfitEur: Double,
    val roiPercent: Double,
    val avgClvPercent: Double?
)

@Serializable
data class PortfolioSummary(
    val totalBankrollEur: Double,
    val openExposureEur: Double,
    val openExposurePercent: Double,
    val liquidBankrollEur: Double,
    val totalProfitEur: Double,
    val totalRoiPercent: Double,
    val avgClvPercent: Double?,
    val pendingCount: Int,
    val settledCount: Int,
    val winRatePercent: Double,
    val byBookmaker: List<BookmakerStats>,
    val tiltGuard: TiltGuardStatus = TiltGuardStatus()
)

@Serializable
data class WalletBalances(
    val fiatBankrollEur: Double = 1000.0,
    val polygonAddress: String = "",
    val solanaAddress: String = "",
    val polygonUsdc: Double = 0.0,
    val polygonUsdt: Double = 0.0,
    val polygonPol: Double = 0.0,
    val solanaSol: Double = 0.0,
    val solanaUsdc: Double = 0.0,
    val usdToEurRate: Double = 0.93,
    val usdtToEurRate: Double = 0.93,
    val solToEurRate: Double = 57.0,
    val polToEurRate: Double = 0.06,
    val lastSyncedEpochMs: Long? = null
) {
    val cryptoTotalEur: Double
        get() = (polygonUsdc + solanaUsdc) * usdToEurRate +
            (polygonUsdt * usdtToEurRate) +
            (solanaSol * solToEurRate) +
            (polygonPol * polToEurRate)

    val totalBankrollEur: Double
        get() = fiatBankrollEur + cryptoTotalEur
}

@Serializable
data class QuotaStatus(
    val remaining: Int? = null,
    val used: Int? = null,
    val monthlyLimit: Int = 500,
    val lastUpdatedEpochMs: Long? = null
)

@Serializable
data class AiProviderSettings(
    val providerType: AiProviderType,
    val apiKey: String = "",
    val baseUrl: String = providerType.defaultBaseUrl,
    val chatModel: String = providerType.defaultChatModel,
    val visionModel: String = providerType.defaultVisionModel
)

@Serializable
data class ChatMessage(
    val id: Long = 0L,
    val sessionKey: String,
    val role: String,
    val content: String,
    val providerLabel: String = "",
    val webSearchUsed: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class AppSettings(
    val oddsApiKey: String = "",
    val devigMethod: DevigMethod = DevigMethod.SHIN,
    val kellyMultiplier: Double = 0.25,
    val maxBetCapPercent: Double = 3.0,
    val maxPortfolioExposurePercent: Double = 15.0,
    val tiltGuardEnabled: Boolean = true,
    val dailyStopLossPercent: Double = 5.0,
    val weeklyStopLossPercent: Double = 12.0,
    val superSportMtDefault: Boolean = true,
    val superSportTaxDefault: Boolean = true,
    val favbetMtDefault: Boolean = true,
    val favbetTaxDefault: Boolean = true,
    val polymarketSlippagePercent: Double = 0.5,
    val biometricLockEnabled: Boolean = false,
    val azuroFrontendUrl: String = "https://bookmaker.xyz",
    val azuroApiBaseUrl: String = "https://api.onchainfeed.org/api/v1/public",
    val selectedLeagueKeys: Map<SportType, String> = SportType.entries.associateWith { it.oddsApiKey },
    val activeChatProvider: AiProviderType = AiProviderType.GEMINI,
    val activeVisionProvider: AiProviderType = AiProviderType.GEMINI,
    val useSeparateVisionProvider: Boolean = false,
    val enableWebSearchGrounding: Boolean = true,
    val backgroundScanEnabled: Boolean = false,
    val backgroundScanIntervalMinutes: Int = 60,
    val backgroundScanSport: SportType = SportType.FOOTBALL,
    val backgroundScanMinEvPercent: Double = 3.0,
    val enabledVenues: Set<BookmakerVenue> = setOf(
        BookmakerVenue.AZURO,
        BookmakerVenue.POLYMARKET,
        BookmakerVenue.SUPERSPORT,
        BookmakerVenue.FAVBET
    ),
    val includeEuOddsApiSoftBooks: Boolean = false,
    val providers: Map<AiProviderType, AiProviderSettings> = AiProviderType.entries.associateWith {
        AiProviderSettings(providerType = it)
    }
) {
    fun effectiveVisionProvider(): AiProviderType =
        if (useSeparateVisionProvider) activeVisionProvider else activeChatProvider

    fun activeLeagueKeyFor(sport: SportType): String =
        selectedLeagueKeys[sport]?.takeIf { it.isNotBlank() } ?: sport.oddsApiKey
}

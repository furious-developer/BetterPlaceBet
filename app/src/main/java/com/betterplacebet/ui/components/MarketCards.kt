package com.betterplacebet.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.AzuroMarketCard
import com.betterplacebet.domain.model.AzuroOutcome
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.OutcomeOdds
import com.betterplacebet.domain.model.PolymarketEventCard
import com.betterplacebet.domain.model.TopRecommendedPick
import com.betterplacebet.ui.theme.TerminalColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Luxury Minimalist PLAY NOW Card — 3 clean visual blocks, zero clutter.
 */
@Composable
fun LuxurySignalCard(
    pick: TopRecommendedPick,
    isAzuroPick: Boolean = true,
    isInAzuroSlip: Boolean,
    onOpenDetails: () -> Unit,
    onToggleAzuroSlip: () -> Unit
) {
    val isArb = pick.badgeType == "ARB"
    val accent = when (pick.badgeType) {
        "ARB" -> TerminalColors.ChampagneGold
        "EV" -> TerminalColors.EvGreenBright
        "STEAM" -> TerminalColors.SteamPurple
        else -> TerminalColors.ChampagneGold
    }
    val badgeBg = when (pick.badgeType) {
        "ARB" -> TerminalColors.ChampagneGoldBg
        "EV" -> TerminalColors.EvGreenBg
        "STEAM" -> TerminalColors.SteamPurpleBg
        else -> TerminalColors.ChampagneGoldBg
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (isArb) TerminalColors.HeroGlowGold else TerminalColors.HeroGlowTop,
                        TerminalColors.Surface
                    )
                )
            )
            .border(0.75.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenDetails)
            .padding(16.dp)
    ) {
        // Block 1: Quiet meta + single clear value pill
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${pick.sport.shortCode} · ${pick.marketLabel}" + if (pick.isLive) " · ● UŽIVO" else "",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (pick.isLive) TerminalColors.NegRed else TerminalColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TerminalBadge(pick.badgeLabel, accent, badgeBg)
        }

        Spacer(Modifier.height(8.dp))

        // Block 2: Match & Clear Recommendation + Big Odds
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = pick.matchTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TerminalColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = pick.recommendedSelection,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                TabularText(
                    text = formatOdds(pick.referenceOdds),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = TerminalColors.TextPrimary
                )
                Text(
                    text = "Fair ${formatOdds(pick.fairDecimalOdds)}",
                    fontSize = 10.sp,
                    color = TerminalColors.TextMuted
                )
            }
        }

        // Subtle warning only if actually triggered
        if (pick.hasExistingExposureWarning) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Već imaš otvorenu okladu na ovaj meč · ulog prepolovljen",
                fontSize = 11.sp,
                color = TerminalColors.MarginalAmber
            )
        } else if (!pick.personalEdgeNoteHr.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = pick.personalEdgeNoteHr,
                fontSize = 11.sp,
                color = TerminalColors.ChampagneGold
            )
        }

        Spacer(Modifier.height(12.dp))

        // Block 3: Clean Action Bar (Venue + Kelly Stake + 1 Primary Button)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = pick.bestVenueLabel.ifBlank { "Azuro (0%)" },
                    fontSize = 11.sp,
                    color = TerminalColors.TextSecondary
                )
                Text(
                    text = if (pick.recommendedStakeEur >= 1.0) "Preporučeni ulog: ${formatEur(pick.recommendedStakeEur)}" else "Otvori Kelly kalkulator",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TerminalColors.TextPrimary
                )
            }
            Button(
                onClick = if (isAzuroPick) onToggleAzuroSlip else onOpenDetails,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isAzuroPick && isInAzuroSlip) TerminalColors.ChampagneGold else TerminalColors.EvGreen,
                    contentColor = Color(0xFF04170E)
                )
            ) {
                if (isAzuroPick) {
                    Icon(if (isInAzuroSlip) Icons.Default.Check else Icons.Default.Add, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isInAzuroSlip) "Na listiću" else "Azuro listić", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text("Otvori listić", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Compact WATCHLIST row — calm & quiet, shows target odds to wait for.
 */
@Composable
fun WatchlistTargetRow(
    pick: TopRecommendedPick,
    onOpenTradeTicket: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(TerminalColors.Surface)
            .border(0.6.dp, TerminalColors.BorderSubtle, RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenTradeTicket)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = pick.matchTitle,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TerminalColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${pick.recommendedSelection} · Fair ${formatOdds(pick.fairDecimalOdds)}",
                fontSize = 11.sp,
                color = TerminalColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            TabularText("Azuro ≥ ${formatOdds(pick.minEvOddsCrypto)}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.EvGreen)
            TabularText("HR ≥ ${formatOdds(pick.minEvOddsHrNet)}", fontSize = 10.sp, color = TerminalColors.TextMuted)
        }
    }
}

/**
 * Minimalist Progressive-Disclosure Match Card:
 * Shows ONLY League · Time/Live · Teams · 1 clean row of primary odds.
 * Tapping anywhere opens the rich MatchDetailSheet (Kvote · Modeli · Uživo · AI)!
 */
@Composable
fun MinimalMatchCard(
    card: MatchOddsCard,
    settings: AppSettings,
    onTogglePin: () -> Unit,
    onOpenDetail: () -> Unit,
    onQuickTapOutcome: (marketLabel: String, outcomeName: String, fairOdds: Double, suggestedOdds: Double?, confidence: Double) -> Unit
) {
    val kickoffStr = remember(card.commenceTimeEpochMs) {
        SimpleDateFormat("dd.MM · HH:mm", Locale.US).format(Date(card.commenceTimeEpochMs))
    }
    val liveInfo = card.liveInfo
    val isLive = liveInfo?.isLive == true
    val primaryMarket = card.markets.firstOrNull { it.marketKey == "h2h" } ?: card.markets.firstOrNull()

    // Compute single cleanest edge badge strictly respecting user's enabled venues & Polymarket slippage
    val bestEdgeBadge = remember(card, settings) {
        val arb = card.polymarketArbPercent?.takeIf {
            it > 0.3 && (BookmakerVenue.AZURO in settings.enabledVenues || BookmakerVenue.POLYMARKET in settings.enabledVenues)
        }
        if (arb != null) {
            "ARB +${String.format(Locale.US, "%.1f", arb)}%" to TerminalColors.ChampagneGold
        } else {
            val maxEv = card.markets.flatMap { it.outcomes }.mapNotNull { out ->
                val quote = bestEnabledQuoteForOutcome(out, settings) ?: return@mapNotNull null
                (out.fairProbability * quote - 1.0) * 100.0
            }.maxOrNull()
            when {
                maxEv != null && maxEv >= 1.5 -> "+${String.format(Locale.US, "%.1f", maxEv)}% EV" to TerminalColors.EvGreenBright
                card.markets.any { m -> m.outcomes.any { it.isSteamMove } } -> "STEAM" to TerminalColors.SteamPurple
                else -> null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(TerminalColors.Surface)
            .border(
                width = 0.65.dp,
                color = if (isLive) TerminalColors.NegRed.copy(alpha = 0.45f) else TerminalColors.BorderSubtle,
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onOpenDetail)
            .padding(16.dp)
    ) {
        // Row 1: Quiet meta (League · Time/Live) + single edge pill + Star
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isLive) {
                    Text("● ${liveInfo?.statusClock}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.NegRed)
                } else {
                    Text(kickoffStr, fontSize = 11.sp, color = TerminalColors.TextMuted)
                }
                Text("·", color = TerminalColors.TextMuted)
                Text(
                    text = card.leagueName,
                    fontSize = 11.sp,
                    color = TerminalColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                bestEdgeBadge?.let { (lbl, col) ->
                    TerminalBadge(lbl, col, col.copy(alpha = 0.14f))
                }
                IconButton(onClick = onTogglePin, modifier = Modifier.size(24.dp)) {
                    Icon(
                        imageVector = if (card.isPinned) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Prati",
                        tint = if (card.isPinned) TerminalColors.ChampagneGold else TerminalColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Row 2: Match Title + Live Score
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = card.matchTitle,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = TerminalColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (liveInfo != null && (liveInfo.isLive || liveInfo.isFinished)) {
                Spacer(Modifier.width(10.dp))
                TabularText(
                    text = "${liveInfo.homeScore} : ${liveInfo.awayScore}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isLive) TerminalColors.EvGreenBright else TerminalColors.TextPrimary
                )
            }
        }

        // Row 3: 1 clean row of primary odds (no jargon!)
        if (primaryMarket != null && primaryMarket.outcomes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                primaryMarket.outcomes.take(3).forEach { out ->
                    val bestQuote = bestEnabledQuoteForOutcome(out, settings)
                    val evPct = bestQuote?.let { (out.fairProbability * it - 1.0) * 100.0 }
                    val hasRealEv = (evPct ?: 0.0) >= 1.5
                    val displayOdd = bestQuote ?: out.fairDecimalOdds

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (hasRealEv) TerminalColors.EvGreenBg else TerminalColors.SurfaceElevated)
                            .border(
                                width = if (hasRealEv) 0.9.dp else 0.5.dp,
                                color = if (hasRealEv) TerminalColors.EvGreen.copy(alpha = 0.6f) else TerminalColors.BorderSubtle,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                onQuickTapOutcome(
                                    primaryMarket.marketLabel,
                                    out.name,
                                    out.fairDecimalOdds,
                                    bestQuote ?: out.bestSoftOdds,
                                    out.consensusConfidence
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = out.name,
                            fontSize = 10.sp,
                            color = TerminalColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        TabularText(
                            text = formatOdds(displayOdd),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasRealEv) TerminalColors.EvGreenBright else TerminalColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

internal fun bestEnabledQuoteForOutcome(out: OutcomeOdds, settings: AppSettings): Double? {
    val enabled = settings.enabledVenues
    val candidates = mutableListOf<Double>()
    if (BookmakerVenue.AZURO in enabled && out.azuroDecimalOdds != null) {
        candidates.add(out.azuroDecimalOdds)
    }
    if (BookmakerVenue.POLYMARKET in enabled && out.polymarketDecimalOdds != null) {
        val slip = settings.polymarketSlippagePercent.coerceAtLeast(0.0)
        candidates.add(out.polymarketDecimalOdds / (1.0 + slip / 100.0))
    }
    if (out.bestSoftOdds != null) {
        val isCloudbet = out.bestSoftBookmakerKey.equals("cloudbet", true) ||
            out.bestSoftBookmaker.orEmpty().contains("cloudbet", true)
        if ((isCloudbet && BookmakerVenue.CLOUDBET in enabled) || settings.includeEuOddsApiSoftBooks) {
            candidates.add(out.bestSoftOdds)
        }
    }
    return candidates.maxOrNull()
}

@Composable
fun AzuroOfferCard(
    game: AzuroMarketCard,
    selectedLegIds: Set<String>,
    onToggleOutcome: (AzuroOutcome) -> Unit
) {
    val kickoffStr = remember(game.startsAtEpochMs) {
        SimpleDateFormat("dd.MM · HH:mm", Locale.US).format(Date(game.startsAtEpochMs))
    }

    TerminalCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${game.league} · ${if (game.isLiveAzuroFeed) "Azuro Live" else "Bookmaker.xyz"}",
                fontSize = 11.sp,
                color = TerminalColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(kickoffStr, fontSize = 11.sp, color = TerminalColors.TextMuted)
        }
        Spacer(Modifier.height(6.dp))
        Text(game.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.TextPrimary)
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            game.outcomes.take(3).forEach { out ->
                val legId = "${game.gameId}_${out.conditionId}_${out.outcomeId}"
                val isSelected = legId in selectedLegIds
                val evPct = out.sharpFairOdds?.takeIf { it > 1.01 }?.let { fair ->
                    ((1.0 / fair) * out.decimalOdds - 1.0) * 100.0
                }
                val isEv = (evPct ?: 0.0) >= 1.5
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) TerminalColors.EvGreenBg else TerminalColors.SurfaceElevated)
                        .border(
                            if (isSelected || isEv) 1.dp else 0.5.dp,
                            when {
                                isSelected -> TerminalColors.EvGreenBright
                                isEv -> TerminalColors.EvGreen.copy(alpha = 0.6f)
                                else -> TerminalColors.BorderSubtle
                            },
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onToggleOutcome(out) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(out.label, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    TabularText(
                        text = formatOdds(out.decimalOdds),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected || isEv) TerminalColors.EvGreenBright else TerminalColors.TextPrimary
                    )
                    if (isSelected) {
                        Text("Na listiću", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreenBright)
                    } else if (isEv && evPct != null) {
                        Text("+${String.format(Locale.US, "%.1f", evPct)}% EV", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreenBright)
                    }
                }
            }
        }
    }
}

@Composable
fun PolymarketOrderbookCard(
    event: PolymarketEventCard,
    onTapOutcome: (label: String, decimalOdds: Double) -> Unit
) {
    TerminalCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Polymarket · 0% poreza", fontSize = 11.sp, color = TerminalColors.ChampagneGold)
            TabularText(
                text = "Likv. $${String.format(Locale.US, "%,.0f", event.liquidityUsd)}",
                fontSize = 11.sp,
                color = TerminalColors.TextMuted
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(event.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.TextPrimary)
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            event.outcomes.take(3).forEach { out ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TerminalColors.SurfaceElevated)
                        .border(0.5.dp, TerminalColors.BorderSubtle, RoundedCornerShape(12.dp))
                        .clickable { onTapOutcome(out.label, out.effectiveFillDecimalOdds) }
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(out.label, fontSize = 10.sp, color = TerminalColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    TabularText(formatOdds(out.effectiveFillDecimalOdds), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
                    Text("$${String.format(Locale.US, "%.2f", out.effectiveFillPrice)}", fontSize = 10.sp, color = TerminalColors.TextMuted)
                }
            }
        }
    }
}

@Composable
fun EmptyTerminalFeedCard(
    leagueName: String,
    timeHorizonLabel: String,
    hasOddsApiKey: Boolean,
    onRefresh: () -> Unit,
    onOpenTradeTicket: () -> Unit
) {
    TerminalCard {
        Text("$leagueName · $timeHorizonLabel", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasOddsApiKey) {
                "Dodirni Osvježi za dohvat svježih kvota, besplatnih ESPN rezultata uživo, Azura i Polymarketa."
            } else {
                "Dodirni Osvježi za besplatni ESPN Live, Azuro i Polymarket — ili dodaj Odds API ključ u Profilu."
            },
            fontSize = 12.sp,
            color = TerminalColors.TextSecondary
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onRefresh,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF04170E))
            ) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Osvježi", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = onOpenTradeTicket,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Provjeri listić", fontSize = 13.sp, color = TerminalColors.TextPrimary)
            }
        }
    }
}

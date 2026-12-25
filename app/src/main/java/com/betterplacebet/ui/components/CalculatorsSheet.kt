package com.betterplacebet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.betterplacebet.domain.math.ArbitrageAndBonusEngine
import com.betterplacebet.domain.math.LiveHedgeAndParlayEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.ArbLegInput
import com.betterplacebet.domain.model.BonusMode
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.ParlayLegInput
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

private fun defaultMtFor(venue: BookmakerVenue, settings: AppSettings): Boolean = when (venue) {
    BookmakerVenue.SUPERSPORT -> settings.superSportMtDefault
    BookmakerVenue.FAVBET -> settings.favbetMtDefault
    else -> false
}

private fun defaultTaxFor(venue: BookmakerVenue, settings: AppSettings): Boolean = when (venue) {
    BookmakerVenue.SUPERSPORT -> settings.superSportTaxDefault
    BookmakerVenue.FAVBET -> settings.favbetTaxDefault
    else -> false
}

@Composable
fun CalculatorsDialog(
    settings: AppSettings,
    initialTab: Int = 0,
    initialParlayLegs: List<ParlayLegInput>? = null,
    onDismiss: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(16.dp),
            color = TerminalColors.Surface,
            border = BorderStroke(1.dp, TerminalColors.Border)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("QUANT KALKULATORI", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Zatvori", tint = TerminalColors.TextSecondary)
                    }
                }

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = TerminalColors.SurfaceElevated
                ) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Arbitrage", fontSize = 11.sp) })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Freebet", fontSize = 11.sp) })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Parlay / Komb.", fontSize = 11.sp) })
                }

                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (selectedTab) {
                        0 -> ArbitrageCalculatorSection(settings)
                        1 -> BonusHedgeCalculatorSection(settings)
                        else -> ParlaySimulatorSection(settings, initialParlayLegs)
                    }
                }
            }
        }
    }
}

private data class EditableParlayLeg(
    val label: String,
    val fairOdds: String,
    val offeredOdds: String
)

@Composable
private fun ParlaySimulatorSection(
    settings: AppSettings,
    initialParlayLegs: List<ParlayLegInput>? = null
) {
    var venue by remember { mutableStateOf(BookmakerVenue.SUPERSPORT) }
    var applyMt by remember { mutableStateOf(defaultMtFor(BookmakerVenue.SUPERSPORT, settings)) }
    var applyTax by remember { mutableStateOf(defaultTaxFor(BookmakerVenue.SUPERSPORT, settings)) }
    var totalStakeText by remember { mutableStateOf("50") }

    val legs = remember(initialParlayLegs) {
        mutableStateListOf<EditableParlayLeg>().apply {
            if (!initialParlayLegs.isNullOrEmpty() && initialParlayLegs.size >= 2) {
                initialParlayLegs.take(6).forEach { l ->
                    add(
                        EditableParlayLeg(
                            label = l.label,
                            fairOdds = String.format(Locale.US, "%.2f", l.fairOdds),
                            offeredOdds = String.format(Locale.US, "%.2f", l.offeredRawOdds)
                        )
                    )
                }
            } else {
                add(EditableParlayLeg("Leg 1", "1.95", "2.15"))
                add(EditableParlayLeg("Leg 2", "2.05", "2.25"))
            }
        }
    }

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BookmakerVenue.entries.forEach { v ->
            VenueChip(
                venue = v,
                selected = venue == v,
                onClick = {
                    venue = v
                    applyMt = defaultMtFor(v, settings)
                    applyTax = defaultTaxFor(v, settings)
                }
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = totalStakeText,
            onValueChange = { totalStakeText = it },
            label = { Text("Total Stake €") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        if (venue.isCroatianDomestic) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("5% MT", fontSize = 10.sp, color = TerminalColors.MarginalAmber)
                Switch(checked = applyMt, onCheckedChange = { applyMt = it })
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("HR Tax", fontSize = 10.sp, color = TerminalColors.MarginalAmber)
                Switch(checked = applyTax, onCheckedChange = { applyTax = it })
            }
        }
    }

    legs.forEachIndexed { idx, leg ->
        TerminalCard(containerColor = TerminalColors.Bg) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("LEG ${idx + 1}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                if (legs.size > 2) {
                    IconButton(onClick = { legs.removeAt(idx) }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove leg", tint = TerminalColors.TextMuted)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = leg.fairOdds,
                    onValueChange = { legs[idx] = leg.copy(fairOdds = it) },
                    label = { Text("Fair Odds") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = leg.offeredOdds,
                    onValueChange = { legs[idx] = leg.copy(offeredOdds = it) },
                    label = { Text("${venue.shortCode} Offered") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (legs.size < 6) {
        OutlinedButton(
            onClick = { legs.add(EditableParlayLeg("Leg ${legs.size + 1}", "2.00", "2.15")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, null)
            Text("Add Parlay Leg (${legs.size}/6)", fontSize = 12.sp)
        }
    }

    val stakeVal = totalStakeText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 0.0 } ?: 50.0
    val parsedLegs = legs.mapNotNull { l ->
        val f = l.fairOdds.replace(",", ".").toDoubleOrNull()?.takeIf { it > 1.0 } ?: return@mapNotNull null
        val o = l.offeredOdds.replace(",", ".").toDoubleOrNull()?.takeIf { it > 1.0 } ?: return@mapNotNull null
        ParlayLegInput(l.label, f, o)
    }

    if (parsedLegs.size >= 2) {
        val res = LiveHedgeAndParlayEngine.evaluateParlayVsSingles(
            legs = parsedLegs,
            totalStakeEur = stakeVal,
            venue = venue,
            applyMt = applyMt,
            applyTax = applyTax,
            polymarketSlippagePercent = if (venue == BookmakerVenue.POLYMARKET) settings.polymarketSlippagePercent else 0.0
        )

        TerminalCard(
            containerColor = TerminalColors.SurfaceElevated,
            borderColor = if (res.parlayEvPercent > 0) TerminalColors.EvGreen.copy(alpha = 0.65f) else TerminalColors.NegRed.copy(alpha = 0.55f)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EvPercentBadge(res.parlayEvPercent)
                TabularText("Raw ${formatOdds(res.combinedRawOdds)} → Net ${formatOdds(res.parlayTaxBreakdown.netEffectiveOdds)}", fontSize = 11.sp, color = TerminalColors.SharpCyan)
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("PARLAY EXP. PROFIT", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                    TabularText(formatSignedEur(res.parlayExpectedProfitEur), fontSize = 15.sp, color = if (res.parlayExpectedProfitEur >= 0) TerminalColors.EvGreen else TerminalColors.NegRed)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("EQUAL SINGLES EXP. PROFIT", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                    TabularText(formatSignedEur(res.singlesExpectedProfitEur), fontSize = 15.sp, color = if (res.singlesExpectedProfitEur >= 0) TerminalColors.EvGreen else TerminalColors.NegRed)
                }
            }
            Spacer(Modifier.height(6.dp))
            val verdictColor = if (res.parlayIsBetterThanSingles) TerminalColors.EvGreen else TerminalColors.MarginalAmber
            val verdictBg = if (res.parlayIsBetterThanSingles) TerminalColors.EvGreenBg else TerminalColors.MarginalAmberBg
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(verdictBg)
                    .border(0.6.dp, verdictColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                Text(
                    text = if (res.parlayIsBetterThanSingles) {
                        "✓ PARLAY WINS ON EV (+${formatEur(res.parlayExpectedProfitEur - res.singlesExpectedProfitEur)} more expected value than singles, assuming uncorrelated legs)."
                    } else {
                        "⚠ PLAY SINGLES INSTEAD (lower variance + ${formatEur(res.singlesExpectedProfitEur - res.parlayExpectedProfitEur)} better EV after HR tax/MT)."
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = verdictColor
                )
            }
            res.ticketSplitRecommendation?.let { split ->
                Spacer(Modifier.height(5.dp))
                Text(
                    "⚡ HR Tax Tip: Split parlay into ${split.ticketCount}× ${formatEur(split.stakePerTicketEur)} to save ${formatEur(split.taxSavedEur)} in progressive tax!",
                    fontSize = 11.sp,
                    color = TerminalColors.EvGreen
                )
            }
        }
    }
}

@Composable
private fun ArbitrageCalculatorSection(settings: AppSettings) {
    var isThreeWay by remember { mutableStateOf(false) }
    var totalStakeText by remember { mutableStateOf("200") }

    var leg1Odds by remember { mutableStateOf("2.25") }
    var leg1Venue by remember { mutableStateOf(BookmakerVenue.SUPERSPORT) }
    var leg1Mt by remember { mutableStateOf(defaultMtFor(BookmakerVenue.SUPERSPORT, settings)) }
    var leg1Tax by remember { mutableStateOf(defaultTaxFor(BookmakerVenue.SUPERSPORT, settings)) }

    var leg2Odds by remember { mutableStateOf("2.15") }
    var leg2Venue by remember { mutableStateOf(BookmakerVenue.CLOUDBET) }
    var leg2Mt by remember { mutableStateOf(false) }
    var leg2Tax by remember { mutableStateOf(false) }

    var leg3Odds by remember { mutableStateOf("3.60") }
    var leg3Venue by remember { mutableStateOf(BookmakerVenue.POLYMARKET) }
    var leg3Mt by remember { mutableStateOf(false) }
    var leg3Tax by remember { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = !isThreeWay, onClick = { isThreeWay = false }, label = { Text("2-Way") })
        FilterChip(selected = isThreeWay, onClick = { isThreeWay = true }, label = { Text("3-Way") })
        OutlinedTextField(
            value = totalStakeText,
            onValueChange = { totalStakeText = it },
            label = { Text("Total €") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
    }

    ArbLegEditor(
        title = "Leg 1 (Home / Outcome A)",
        oddsText = leg1Odds,
        onOddsChange = { leg1Odds = it },
        venue = leg1Venue,
        onVenueChange = { leg1Venue = it; leg1Mt = defaultMtFor(it, settings); leg1Tax = defaultTaxFor(it, settings) },
        mt = leg1Mt,
        onMtChange = { leg1Mt = it },
        tax = leg1Tax,
        onTaxChange = { leg1Tax = it }
    )

    ArbLegEditor(
        title = if (isThreeWay) "Leg 2 (Draw / X)" else "Leg 2 (Away / Outcome B)",
        oddsText = leg2Odds,
        onOddsChange = { leg2Odds = it },
        venue = leg2Venue,
        onVenueChange = { leg2Venue = it; leg2Mt = defaultMtFor(it, settings); leg2Tax = defaultTaxFor(it, settings) },
        mt = leg2Mt,
        onMtChange = { leg2Mt = it },
        tax = leg2Tax,
        onTaxChange = { leg2Tax = it }
    )

    if (isThreeWay) {
        ArbLegEditor(
            title = "Leg 3 (Away / 2)",
            oddsText = leg3Odds,
            onOddsChange = { leg3Odds = it },
            venue = leg3Venue,
            onVenueChange = { leg3Venue = it; leg3Mt = defaultMtFor(it, settings); leg3Tax = defaultTaxFor(it, settings) },
            mt = leg3Mt,
            onMtChange = { leg3Mt = it },
            tax = leg3Tax,
            onTaxChange = { leg3Tax = it }
        )
    }

    val stakeVal = totalStakeText.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(1.0) ?: 100.0
    val o1 = leg1Odds.replace(",", ".").toDoubleOrNull()
    val o2 = leg2Odds.replace(",", ".").toDoubleOrNull()
    val o3 = leg3Odds.replace(",", ".").toDoubleOrNull()

    if (o1 != null && o2 != null && (!isThreeWay || o3 != null)) {
        val inputs = buildList {
            add(ArbLegInput("Leg 1", o1, leg1Venue, leg1Mt, leg1Tax, if (leg1Venue == BookmakerVenue.POLYMARKET) settings.polymarketSlippagePercent else 0.0))
            add(ArbLegInput(if (isThreeWay) "Draw" else "Leg 2", o2, leg2Venue, leg2Mt, leg2Tax, if (leg2Venue == BookmakerVenue.POLYMARKET) settings.polymarketSlippagePercent else 0.0))
            if (isThreeWay && o3 != null) {
                add(ArbLegInput("Leg 3", o3, leg3Venue, leg3Mt, leg3Tax, if (leg3Venue == BookmakerVenue.POLYMARKET) settings.polymarketSlippagePercent else 0.0))
            }
        }
        val result = ArbitrageAndBonusEngine.calculateArbitrage(inputs, stakeVal)

        TerminalCard(
            containerColor = TerminalColors.SurfaceElevated,
            borderColor = if (result.isArbitrage) TerminalColors.EvGreen else TerminalColors.NegRed.copy(alpha = 0.6f)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TerminalBadge(
                    text = if (result.isArbitrage) "TRUE NET ARB +${String.format(Locale.US, "%.2f", result.guaranteedRoiPercent)}%" else "NO ARB (${String.format(Locale.US, "%.2f", result.guaranteedRoiPercent)}%)",
                    textColor = if (result.isArbitrage) TerminalColors.EvGreen else TerminalColors.NegRed,
                    backgroundColor = if (result.isArbitrage) TerminalColors.EvGreenBg else TerminalColors.NegRedBg
                )
                TabularText("Net Profit: ${formatSignedEur(result.guaranteedMinProfitEur)}", color = if (result.isArbitrage) TerminalColors.EvGreen else TerminalColors.NegRed)
            }
            Spacer(Modifier.height(6.dp))
            Text("Net Implied Sum: ${String.format(Locale.US, "%.2f", result.impliedProbSumPercent)}% (must be < 100%)", fontSize = 11.sp, color = TerminalColors.TextSecondary)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = TerminalColors.Divider)

            result.legs.forEach { leg ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("${leg.label} · ${leg.venue.displayName}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Raw ${formatOdds(leg.rawOdds)} → Net ${formatOdds3(leg.netEffectiveOdds)}", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        TabularText("Stake ${formatEur(leg.stakeEur)}", color = TerminalColors.SharpCyan)
                        Text("Net Payout ${formatEur(leg.netPayoutEur)}", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArbLegEditor(
    title: String,
    oddsText: String,
    onOddsChange: (String) -> Unit,
    venue: BookmakerVenue,
    onVenueChange: (BookmakerVenue) -> Unit,
    mt: Boolean,
    onMtChange: (Boolean) -> Unit,
    tax: Boolean,
    onTaxChange: (Boolean) -> Unit
) {
    TerminalCard(containerColor = TerminalColors.Bg) {
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BookmakerVenue.entries.forEach { v -> VenueChip(venue = v, selected = venue == v, onClick = { onVenueChange(v) }) }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = oddsText,
                onValueChange = onOddsChange,
                label = { Text("Raw Odds") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            if (venue.isCroatianDomestic) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("5% MT", fontSize = 10.sp, color = TerminalColors.MarginalAmber)
                    Switch(checked = mt, onCheckedChange = onMtChange)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("HR Tax", fontSize = 10.sp, color = TerminalColors.MarginalAmber)
                    Switch(checked = tax, onCheckedChange = onTaxChange)
                }
            }
        }
    }
}

@Composable
private fun BonusHedgeCalculatorSection(settings: AppSettings) {
    var mode by remember { mutableStateOf(BonusMode.FREEBET_SNR) }
    var bonusStakeText by remember { mutableStateOf("50") }
    var backVenue by remember { mutableStateOf(BookmakerVenue.SUPERSPORT) }
    var backOddsText by remember { mutableStateOf("5.00") }
    var backMt by remember { mutableStateOf(false) }
    var backTax by remember { mutableStateOf(defaultTaxFor(BookmakerVenue.SUPERSPORT, settings)) }

    var hedgeVenue by remember { mutableStateOf(BookmakerVenue.AZURO) }
    var hedgeOddsText by remember { mutableStateOf("1.24") }
    var hedgeSlippageText by remember { mutableStateOf("0.0") }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = mode == BonusMode.FREEBET_SNR, onClick = { mode = BonusMode.FREEBET_SNR }, label = { Text("Freebet (SNR)", fontSize = 11.sp) })
        FilterChip(selected = mode == BonusMode.RISK_FREE_SR, onClick = { mode = BonusMode.RISK_FREE_SR }, label = { Text("Risk-Free (SR)", fontSize = 11.sp) })
    }

    TerminalCard(containerColor = TerminalColors.Bg) {
        Text("BONUS LEG (SuperSport / Favbet / Roobet)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BookmakerVenue.entries.forEach { v ->
                VenueChip(venue = v, selected = backVenue == v, onClick = { backVenue = v; backTax = defaultTaxFor(v, settings); backMt = false })
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = bonusStakeText, onValueChange = { bonusStakeText = it }, label = { Text("Bonus €") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = backOddsText, onValueChange = { backOddsText = it }, label = { Text("Back Odds") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
        }
        if (backVenue.isCroatianDomestic) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("5% MT", fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                    Switch(checked = backMt, onCheckedChange = { backMt = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("HR Tax", fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                    Switch(checked = backTax, onCheckedChange = { backTax = it })
                }
            }
        }
    }

    TerminalCard(containerColor = TerminalColors.Bg) {
        Text("HEDGE LEG (Azuro / Cloudbet / Polymarket)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(BookmakerVenue.AZURO, BookmakerVenue.CLOUDBET, BookmakerVenue.POLYMARKET, BookmakerVenue.ROOBET, BookmakerVenue.SUPERSPORT, BookmakerVenue.FAVBET).forEach { v ->
                VenueChip(
                    venue = v,
                    selected = hedgeVenue == v,
                    onClick = {
                        hedgeVenue = v
                        hedgeSlippageText = if (v == BookmakerVenue.POLYMARKET) {
                            String.format(Locale.US, "%.1f", settings.polymarketSlippagePercent)
                        } else {
                            "0.0"
                        }
                    }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = hedgeOddsText, onValueChange = { hedgeOddsText = it }, label = { Text("Hedge Odds") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            if (!hedgeVenue.isCroatianDomestic) {
                OutlinedTextField(value = hedgeSlippageText, onValueChange = { hedgeSlippageText = it }, label = { Text("Slippage / Fee %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            }
        }
    }

    val bonusAmt = bonusStakeText.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(1.0) ?: 50.0
    val bOdds = backOddsText.replace(",", ".").toDoubleOrNull()
    val hOdds = hedgeOddsText.replace(",", ".").toDoubleOrNull()
    val slip = hedgeSlippageText.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    if (bOdds != null && hOdds != null && bOdds > 1.0 && hOdds > 1.0) {
        val result = ArbitrageAndBonusEngine.calculateBonusHedge(
            mode = mode,
            bonusStakeEur = bonusAmt,
            backRawOdds = bOdds,
            backVenue = backVenue,
            backApplyMt = backMt,
            backApplyTax = backTax,
            hedgeRawOdds = hOdds,
            hedgeVenue = hedgeVenue,
            hedgeApplyMt = defaultMtFor(hedgeVenue, settings),
            hedgeApplyTax = defaultTaxFor(hedgeVenue, settings),
            hedgeSlippageOrCommissionPercent = if (!hedgeVenue.isCroatianDomestic) slip else 0.0
        )

        TerminalCard(containerColor = TerminalColors.SurfaceElevated, borderColor = TerminalColors.EvGreen.copy(alpha = 0.7f)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("EXACT HEDGE ON ${hedgeVenue.shortCode}", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    TabularText(formatEur(result.hedgeStakeEur), fontSize = 18.sp, color = TerminalColors.SharpCyan)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("GUARANTEED CASH", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    TabularText(formatSignedEur(result.guaranteedCashProfitEur), fontSize = 18.sp, color = TerminalColors.EvGreen)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TerminalBadge("CONVERSION ${String.format(Locale.US, "%.1f", result.conversionPercent)}%", TerminalColors.EvGreen, TerminalColors.EvGreenBg)
                Text("Back Net: ${formatEur(result.backNetPayoutIfWins)} · Hedge: ${formatEur(result.hedgeNetPayoutIfWins)}", fontSize = 10.sp, color = TerminalColors.TextSecondary)
            }
        }
    }
}

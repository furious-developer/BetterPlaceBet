package com.betterplacebet.ui.components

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.betterplacebet.domain.math.LiveHedgeAndParlayEngine
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveHedgeCashoutSheet(
    bet: BetRecord,
    polymarketSlippageDefault: Double,
    onDismiss: () -> Unit
) {
    var hedgeVenue by remember { mutableStateOf(BookmakerVenue.CLOUDBET) }
    var liveCounterOddsText by remember { mutableStateOf("3.50") }
    var bookieCashoutOfferText by remember { mutableStateOf("") }
    var hedgeMt by remember { mutableStateOf(false) }
    var hedgeTax by remember { mutableStateOf(false) }

    val counterOdds = liveCounterOddsText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 1.0 }
    val cashoutOffer = bookieCashoutOfferText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 0.0 }

    val comparison = remember(bet, hedgeVenue, counterOdds, cashoutOffer, hedgeMt, hedgeTax, polymarketSlippageDefault) {
        counterOdds?.let { odds ->
            LiveHedgeAndParlayEngine.calculateLiveHedgeVsCashout(
                originalStakeEur = bet.stakeEur,
                originalNetEffectiveOdds = bet.netEffectiveOdds,
                liveCounterRawOdds = odds,
                hedgeVenue = hedgeVenue,
                hedgeApplyMt = hedgeMt,
                hedgeApplyTax = hedgeTax,
                hedgeSlippagePercent = if (hedgeVenue == BookmakerVenue.POLYMARKET) polymarketSlippageDefault else 0.0,
                bookieCashoutOfferEur = cashoutOffer
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = TerminalColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeader(
                "LIVE HEDGE vs. CASHOUT OPTIMIZER",
                "${bet.matchName} · ${bet.selection} (${bet.bookmaker.displayName})"
            )

            TerminalCard(containerColor = TerminalColors.Bg) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("OPEN STAKE", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                        TabularText(formatEur(bet.stakeEur), fontSize = 14.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("NET EFFECTIVE ODDS", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                        TabularText(formatOdds3(bet.netEffectiveOdds), fontSize = 14.sp, color = TerminalColors.SharpCyan)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("NET PAYOUT IF WINS", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                        TabularText(formatEur(bet.stakeEur * bet.netEffectiveOdds), fontSize = 14.sp, color = TerminalColors.EvGreen)
                    }
                }
            }

            Text("HEDGE VENUE (0% Tax Crypto Recommended)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(BookmakerVenue.AZURO, BookmakerVenue.CLOUDBET, BookmakerVenue.POLYMARKET, BookmakerVenue.ROOBET, BookmakerVenue.SUPERSPORT, BookmakerVenue.FAVBET).forEach { v ->
                    VenueChip(
                        venue = v,
                        selected = hedgeVenue == v,
                        onClick = {
                            hedgeVenue = v
                            hedgeMt = v.defaultMtEnabled
                            hedgeTax = v.defaultTaxEnabled
                        }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = liveCounterOddsText,
                    onValueChange = { liveCounterOddsText = it },
                    label = { Text("Live Counter Odds") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = bookieCashoutOfferText,
                    onValueChange = { bookieCashoutOfferText = it },
                    label = { Text("${bet.bookmaker.shortCode} Cashout € (opt)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            if (hedgeVenue.isCroatianDomestic) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Hedge 5% MT", fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                        Switch(checked = hedgeMt, onCheckedChange = { hedgeMt = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Hedge HR Tax", fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                        Switch(checked = hedgeTax, onCheckedChange = { hedgeTax = it })
                    }
                }
            }

            if (comparison != null) {
                val profitColor = if (comparison.manualHedgeGuaranteedProfitEur >= 0) TerminalColors.EvGreen else TerminalColors.NegRed
                TerminalCard(
                    containerColor = TerminalColors.SurfaceElevated,
                    borderColor = profitColor.copy(alpha = 0.65f)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("EXACT HEDGE ON ${comparison.hedgeVenue.shortCode}", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                            TabularText(formatEur(comparison.hedgeStakeEur), fontSize = 20.sp, color = TerminalColors.SharpCyan)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("GUARANTEED NET PROFIT", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                            TabularText(formatSignedEur(comparison.manualHedgeGuaranteedProfitEur), fontSize = 20.sp, color = profitColor)
                        }
                    }

                    comparison.cashoutShortfallEur?.let { shortfall ->
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = TerminalColors.Divider)
                        val verdictBg = if (shortfall > 0.01) TerminalColors.EvGreenBg else TerminalColors.MarginalAmberBg
                        val verdictColor = if (shortfall > 0.01) TerminalColors.EvGreen else TerminalColors.MarginalAmber
                        val verdictText = if (shortfall > 0.01) {
                            "⚡ ${bet.bookmaker.displayName} Cashout shortchanges you by ${formatEur(shortfall)}! Hedge ${formatEur(comparison.hedgeStakeEur)} on ${comparison.hedgeVenue.displayName} instead."
                        } else {
                            "✓ ${bet.bookmaker.displayName} Cashout (${formatEur(comparison.bookieCashoutOfferEur ?: 0.0)}) beats manual hedging by ${formatEur(-shortfall)}."
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(verdictBg)
                                .border(0.8.dp, verdictColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .padding(10.dp)
                        ) {
                            Text(verdictText, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = verdictColor)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "Manual Hedge Profit: ${formatSignedEur(comparison.manualHedgeGuaranteedProfitEur)} vs. Cashout Profit: ${formatSignedEur(comparison.bookieCashoutNetProfitEur ?: 0.0)}",
                                fontSize = 10.sp,
                                color = TerminalColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

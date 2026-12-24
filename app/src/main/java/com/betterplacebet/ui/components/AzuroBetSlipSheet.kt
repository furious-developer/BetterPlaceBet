package com.betterplacebet.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.data.remote.AzuroService
import com.betterplacebet.data.remote.WalletConnectionState
import com.betterplacebet.domain.model.AzuroSlipLeg
import com.betterplacebet.domain.model.AzuroSlipQuote
import com.betterplacebet.domain.model.WalletBalances
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AzuroBetSlipBottomSheet(
    legs: List<AzuroSlipLeg>,
    quote: AzuroSlipQuote?,
    isQuoting: Boolean,
    walletConnection: WalletConnectionState,
    walletBalances: WalletBalances,
    azuroFrontendUrl: String,
    onRemoveLeg: (String) -> Unit,
    onClearSlip: () -> Unit,
    onOpenWalletConnect: () -> Unit,
    onLogSlipToTracker: (stakeUsdt: Double) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var stakeInput by remember { mutableStateOf("10") }
    var autoLogToTracker by remember { mutableStateOf(true) }

    val stakeUsdt = stakeInput.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val combinedOdds = quote?.combinedOdds ?: legs.fold(1.0) { acc, l -> acc * l.decimalOdds }
    val payoutUsdt = stakeUsdt * combinedOdds
    val profitUsdt = (payoutUsdt - stakeUsdt).coerceAtLeast(0.0)
    val stakeEur = stakeUsdt * walletBalances.usdtToEurRate
    val payoutEur = payoutUsdt * walletBalances.usdtToEurRate

    val combinedFair = if (legs.isNotEmpty() && legs.all { it.sharpFairOdds != null && it.sharpFairOdds > 1.0 }) {
        legs.fold(1.0) { acc, l -> acc * (l.sharpFairOdds ?: 1.0) }
    } else null
    val evPercent = combinedFair?.let { ((1.0 / it) * combinedOdds - 1.0) * 100.0 }

    val primaryLeg = legs.firstOrNull()
    val directUrl = if (legs.size == 1 && !primaryLeg?.dappUrl.isNullOrBlank()) primaryLeg?.dappUrl else null
    val searchFallback = primaryLeg?.matchTitle?.substringBefore(" vs")?.trim()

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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(
                        text = if (legs.size <= 1) "AZURO SINGLE LISTIĆ (0% POREZ)" else "AZURO COMBO LISTIĆ (${legs.size} PARA)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TerminalColors.EvGreen
                    )
                    Text("Polygon USDT · Non-custodial potpis u MetaMasku/Phantomu", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                }
                if (legs.isNotEmpty()) {
                    IconButton(onClick = onClearSlip, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Slip", tint = TerminalColors.NegRed, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Wallet Connection Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(TerminalColors.SurfaceElevated)
                    .border(
                        0.8.dp,
                        if (walletConnection.metaMaskConnected || walletConnection.phantomConnected) TerminalColors.EvGreen.copy(alpha = 0.5f) else TerminalColors.MarginalAmber.copy(alpha = 0.6f),
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onOpenWalletConnect() }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        Icons.Default.AccountBalanceWallet,
                        null,
                        tint = if (walletConnection.metaMaskConnected) TerminalColors.EvGreen else TerminalColors.MarginalAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        val walletLabel = when {
                            walletConnection.metaMaskConnected -> "MetaMask spojen (${walletConnection.metaMaskAddress.take(6)}...${walletConnection.metaMaskAddress.takeLast(4)})"
                            walletConnection.phantomConnected -> "Phantom spojen (${walletConnection.phantomAddress.take(5)}...${walletConnection.phantomAddress.takeLast(4)})"
                            else -> "Novčanik nije spojen — klikni za MetaMask / Phantom"
                        }
                        Text(walletLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
                        TabularText(
                            text = "Polygon USDT: $${String.format(Locale.US, "%.2f", walletBalances.polygonUsdt)} · POL: ${String.format(Locale.US, "%.2f", walletBalances.polygonPol)}",
                            fontSize = 10.sp,
                            color = TerminalColors.SharpCyan
                        )
                    }
                }
                Text("Wallet →", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
            }

            if (legs.isEmpty()) {
                TerminalCard(containerColor = TerminalColors.SurfaceElevated) {
                    Text("Azuro listić je prazan.", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Klikni na bilo koju kvotu u Azuro ponudi (ili na '+ Azuro' u Top 4 preporukama) za dodavanje parova na listić.",
                        fontSize = 11.sp,
                        color = TerminalColors.TextSecondary
                    )
                }
            } else {
                // Slip Legs
                legs.forEach { leg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(TerminalColors.SurfaceElevated)
                            .border(0.75.dp, TerminalColors.Border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(leg.matchTitle, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${leg.marketLabel} · ${leg.selectionLabel}", fontSize = 11.sp, color = TerminalColors.EvGreen)
                            leg.sharpFairOdds?.let { fair ->
                                Text("Sharp Fair: ${formatOdds(fair)}", fontSize = 10.sp, color = TerminalColors.TextMuted)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TabularText(formatOdds(leg.decimalOdds), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.SharpCyan)
                            IconButton(onClick = { onRemoveLeg(leg.id) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remove", tint = TerminalColors.TextMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }

                // Stake in USDT + Quick Chips
                OutlinedTextField(
                    value = stakeInput,
                    onValueChange = { stakeInput = it },
                    label = { Text("Ulog u USDT (Polygon)") },
                    suffix = { Text("USDT", fontSize = 11.sp, color = TerminalColors.EvGreen) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("5", "10", "25", "50").forEach { preset ->
                        OutlinedButton(
                            onClick = { stakeInput = preset },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text("$$preset", fontSize = 11.sp, color = TerminalColors.TextPrimary)
                        }
                    }
                    if (walletBalances.polygonUsdt >= 1.0) {
                        OutlinedButton(
                            onClick = { stakeInput = String.format(Locale.US, "%.2f", walletBalances.polygonUsdt) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text("MAX", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen)
                        }
                    }
                }

                // Combined Payout Summary
                HeroTerminalCard(glowColor = TerminalColors.HeroGlowTop, borderColor = TerminalColors.EvGreen.copy(alpha = 0.5f)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("UKUPNA KVOTA", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TabularText(formatOdds(combinedOdds), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.SharpCyan)
                                if (isQuoting) {
                                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp, color = TerminalColors.EvGreen)
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("POTENCIJALNA ISPLATA (0% POREZ)", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                            TabularText(
                                text = "$${String.format(Locale.US, "%.2f", payoutUsdt)} USDT",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TerminalColors.EvGreenBright
                            )
                            Text(
                                text = "≈ ${formatEur(payoutEur)} (Čisti profit +$${String.format(Locale.US, "%.2f", profitUsdt)})",
                                fontSize = 10.sp,
                                color = TerminalColors.TextSecondary
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 7.dp), color = TerminalColors.Divider)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Ulog: ≈ ${formatEur(stakeEur)} · 0% MT · 0% HR porez", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                        if (evPercent != null) {
                            EvPercentBadge(evPercent)
                        } else if (quote?.maxBetUsdt != null) {
                            Text("Max: $${String.format(Locale.US, "%.0f", quote.maxBetUsdt)}", fontSize = 10.sp, color = TerminalColors.SharpCyan)
                        }
                    }
                }

                // Auto-log switch
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Spremi listić u Bet Tracker prilikom uplate", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                    Switch(checked = autoLogToTracker, onCheckedChange = { autoLogToTracker = it })
                }

                // Execute buttons: MetaMask & Phantom
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        copySlipSummaryToClipboard(context, legs, stakeUsdt, combinedOdds)
                        if (autoLogToTracker && stakeUsdt > 0.0) {
                            onLogSlipToTracker(stakeUsdt)
                        }
                        val url = AzuroService.buildMetaMaskAzuroUrl(azuroFrontendUrl, searchFallback, directUrl)
                        openWalletBrowser(context, url, directUrl ?: "$azuroFrontendUrl/polygon/events/sports")
                        onDismiss()
                    },
                    enabled = stakeUsdt > 0.0,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF031910))
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Uplati preko MetaMaska (Polygon USDT)", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            copySlipSummaryToClipboard(context, legs, stakeUsdt, combinedOdds)
                            if (autoLogToTracker && stakeUsdt > 0.0) {
                                onLogSlipToTracker(stakeUsdt)
                            }
                            val url = AzuroService.buildPhantomAzuroUrl(azuroFrontendUrl, searchFallback, directUrl)
                            openWalletBrowser(context, url, directUrl ?: "$azuroFrontendUrl/polygon/events/sports")
                            onDismiss()
                        },
                        enabled = stakeUsdt > 0.0,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(14.dp), tint = TerminalColors.SteamPurple)
                        Spacer(Modifier.width(4.dp))
                        Text("Uplati · Phantom", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SteamPurple)
                    }
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (stakeUsdt > 0.0) {
                                onLogSlipToTracker(stakeUsdt)
                                onDismiss()
                            }
                        },
                        enabled = stakeUsdt > 0.0,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Save, null, modifier = Modifier.size(14.dp), tint = TerminalColors.SharpCyan)
                        Spacer(Modifier.width(4.dp))
                        Text("Samo u Tracker", fontSize = 11.sp, color = TerminalColors.SharpCyan)
                    }
                }
            }
        }
    }
}

private fun copySlipSummaryToClipboard(context: Context, legs: List<AzuroSlipLeg>, stakeUsdt: Double, odds: Double) {
    val summary = buildString {
        appendLine("BetterPlaceBet Azuro Slip ($${String.format(Locale.US, "%.2f", stakeUsdt)} USDT @ ${String.format(Locale.US, "%.2f", odds)})")
        legs.forEach { appendLine("• ${it.matchTitle} → ${it.selectionLabel} @ ${String.format(Locale.US, "%.2f", it.decimalOdds)}") }
    }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("Azuro Slip", summary))
    Toast.makeText(context, "Listić kopiran — potpiši okladu u MetaMask/Phantom pregledniku!", Toast.LENGTH_SHORT).show()
}

private fun openWalletBrowser(context: Context, primaryUrl: String, fallbackUrl: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(primaryUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Nije moguće otvoriti Web3 preglednik.", Toast.LENGTH_SHORT).show()
        }
    }
}

package com.betterplacebet.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.betterplacebet.data.remote.AzuroService
import com.betterplacebet.domain.model.ParlayLegInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.betterplacebet.domain.math.EvKellyEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.SlipOcrResult
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.TiltGuardStatus
import com.betterplacebet.domain.model.VenuePreset
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

data class TradeTicketPrefill(
    val matchName: String = "",
    val sport: SportType = SportType.FOOTBALL,
    val market: String = "1X2 / Moneyline",
    val selection: String = "",
    val sharpFairOdds: Double = 2.00,
    val suggestedOfferedOdds: Double? = null,
    val defaultVenue: BookmakerVenue = BookmakerVenue.SUPERSPORT,
    val consensusConfidence: Double = 1.0,
    val initialImageUri: Uri? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TradeTicketBottomSheet(
    prefill: TradeTicketPrefill,
    settings: AppSettings,
    totalBankrollEur: Double,
    currentOpenExposureEur: Double,
    tiltGuardStatus: TiltGuardStatus = TiltGuardStatus(),
    isScanningOcr: Boolean,
    ocrResult: SlipOcrResult?,
    ocrError: String?,
    onScanImageUri: (Uri) -> Unit,
    onClearOcr: () -> Unit,
    onOpenBatchParlay: (List<ParlayLegInput>) -> Unit = {},
    onLogBet: (
        matchName: String,
        sport: SportType,
        market: String,
        selection: String,
        venue: BookmakerVenue,
        stakeEur: Double,
        rawOdds: Double,
        applyMt: Boolean,
        applyTax: Boolean,
        sharpFairOdds: Double,
        evPercent: Double,
        ticketSplitCount: Int
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var matchName by remember { mutableStateOf(prefill.matchName) }
    var market by remember { mutableStateOf(prefill.market) }
    var selection by remember { mutableStateOf(prefill.selection) }
    var fairOddsText by remember { mutableStateOf(String.format(Locale.US, "%.3f", prefill.sharpFairOdds)) }
    var offeredOddsText by remember {
        mutableStateOf(prefill.suggestedOfferedOdds?.let { String.format(Locale.US, "%.2f", it) } ?: "")
    }
    var selectedVenue by remember { mutableStateOf(prefill.defaultVenue) }
    var applyMt by remember {
        mutableStateOf(
            when (prefill.defaultVenue) {
                BookmakerVenue.SUPERSPORT -> settings.superSportMtDefault
                BookmakerVenue.FAVBET -> settings.favbetMtDefault
                else -> false
            }
        )
    }
    var applyTax by remember {
        mutableStateOf(
            when (prefill.defaultVenue) {
                BookmakerVenue.SUPERSPORT -> settings.superSportTaxDefault
                BookmakerVenue.FAVBET -> settings.favbetTaxDefault
                else -> false
            }
        )
    }
    var customStakeText by remember { mutableStateOf("") }
    var applyTicketSplit by remember { mutableStateOf(true) }
    var selectedImageUri by remember { mutableStateOf(prefill.initialImageUri) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            onScanImageUri(uri)
        }
    }

    LaunchedEffect(ocrResult) {
        ocrResult?.let { res ->
            if (res.matchName.isNotBlank() && res.matchName != "Unknown Match") matchName = res.matchName
            if (res.market.isNotBlank()) market = res.market
            if (res.selection.isNotBlank()) selection = res.selection
            offeredOddsText = String.format(Locale.US, "%.2f", res.decimalOdds)
            res.autoMatchedFairOdds?.let { matchedFair ->
                fairOddsText = String.format(Locale.US, "%.3f", matchedFair)
            }
            res.detectedBookmaker?.let { detected ->
                BookmakerVenue.entries.firstOrNull {
                    detected.contains(it.displayName, ignoreCase = true)
                }?.let { venue ->
                    selectedVenue = venue
                    applyMt = venue.isCroatianDomestic && (if (venue == BookmakerVenue.SUPERSPORT) settings.superSportMtDefault else settings.favbetMtDefault)
                    applyTax = venue.isCroatianDomestic && (if (venue == BookmakerVenue.SUPERSPORT) settings.superSportTaxDefault else settings.favbetTaxDefault)
                }
            }
        }
    }

    val fairOdds = fairOddsText.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(1.01) ?: 2.0
    val offeredOdds = offeredOddsText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 1.0 }
    val customStake = customStakeText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 0.0 }

    val evaluation = remember(
        fairOdds, offeredOdds, selectedVenue, applyMt, applyTax, customStake,
        totalBankrollEur, currentOpenExposureEur, prefill.consensusConfidence, settings, tiltGuardStatus
    ) {
        offeredOdds?.let { raw ->
            EvKellyEngine.evaluate(
                fairProbability = 1.0 / fairOdds,
                offeredRawOdds = raw,
                venue = selectedVenue,
                bankrollEur = totalBankrollEur,
                kellyMultiplier = settings.kellyMultiplier,
                maxBetCapPercent = settings.maxBetCapPercent,
                applyMt = applyMt,
                applyTax = applyTax,
                polymarketSlippagePercent = if (selectedVenue == BookmakerVenue.POLYMARKET) settings.polymarketSlippagePercent else 0.0,
                customStakeOverrideEur = customStake,
                marketConfidenceScore = prefill.consensusConfidence,
                currentOpenExposureEur = currentOpenExposureEur,
                maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                tiltCooldownActive = tiltGuardStatus.isCooldownActive
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            onClearOcr()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = TerminalColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("LISTIĆ · +EV I KELLY", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.EvGreen)
                    Text(
                        "Vision: ${settings.effectiveVisionProvider().displayName} · Pouzdanost ${String.format(Locale.US, "%.0f", prefill.consensusConfidence * 100)}%",
                        fontSize = 11.sp,
                        color = TerminalColors.TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = { imagePicker.launch("image/*") },
                    enabled = !isScanningOcr,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    if (isScanningOcr) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = TerminalColors.SharpCyan)
                        Spacer(Modifier.width(6.dp))
                        Text("OCR...", fontSize = 11.sp, color = TerminalColors.SharpCyan)
                    } else {
                        Icon(Icons.Default.CameraAlt, null, modifier = Modifier.size(15.dp), tint = TerminalColors.SharpCyan)
                        Spacer(Modifier.width(5.dp))
                        Text("Skeniraj listić", fontSize = 11.sp, color = TerminalColors.SharpCyan)
                    }
                }
            }

            selectedImageUri?.let { uri ->
                AsyncImage(
                    model = uri,
                    contentDescription = "Betting slip screenshot",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, TerminalColors.Border, RoundedCornerShape(10.dp))
                )
            }

            ocrResult?.let { res ->
                val matchBadge = if (res.autoMatchedFairOdds != null) {
                    "✓ OCR + Auto-Matched Fair ${formatOdds(res.autoMatchedFairOdds)} (${res.autoMatchedSharpSource ?: "Sharp"})"
                } else {
                    "✓ OCR: ${res.selection} @ ${formatOdds(res.decimalOdds)} — enter Fair Odds below"
                }
                TerminalBadge(matchBadge, TerminalColors.EvGreen, TerminalColors.EvGreenBg)
                if (res.isMultiLegParlay) {
                    OutlinedButton(
                        onClick = {
                            onOpenBatchParlay(res.batchLegs)
                            onClearOcr()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "⚡ Kombinator Detected (${res.batchLegs.size} legs) → Open Parlay EV Simulator",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TerminalColors.SteamPurple
                        )
                    }
                }
            }
            ocrError?.let {
                Text(it, color = TerminalColors.NegRed, fontSize = 11.sp)
            }

            if (tiltGuardStatus.isCooldownActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(TerminalColors.NegRedBg)
                        .border(0.8.dp, TerminalColors.NegRed.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🛡️ TILT GUARD COOL-DOWN: Stop-loss hit (24h -${formatEur(tiltGuardStatus.dailyLossEur)} / 7d -${formatEur(tiltGuardStatus.weeklyLossEur)}). Kelly stake automatically halved (0.5×).",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TerminalColors.NegRed
                    )
                }
            }

            // 1-Tap Venue Presets Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VenuePreset.entries.forEach { preset ->
                    val active = selectedVenue == preset.venue && applyMt == preset.applyMt && applyTax == preset.applyTax
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) TerminalColors.EvGreenBg else TerminalColors.SurfaceElevated)
                            .border(1.dp, if (active) TerminalColors.EvGreen else TerminalColors.Border, RoundedCornerShape(8.dp))
                            .clickable {
                                selectedVenue = preset.venue
                                applyMt = preset.applyMt
                                applyTax = preset.applyTax
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = preset.label,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) TerminalColors.EvGreen else TerminalColors.TextSecondary
                        )
                    }
                }
            }

            // Primary Numeric Inputs: Sharp Fair vs Offered Odds
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = fairOddsText,
                    onValueChange = { fairOddsText = it },
                    label = { Text("Sharp Fair Odds") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = offeredOddsText,
                    onValueChange = { offeredOddsText = it },
                    label = { Text("${selectedVenue.shortCode} Offered") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            // Live Quantitative Evaluation Panel
            if (evaluation != null) {
                TerminalCard(
                    containerColor = TerminalColors.SurfaceElevated,
                    borderColor = if (evaluation.evPercent > 0) TerminalColors.EvGreen.copy(alpha = 0.65f) else TerminalColors.NegRed.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EvPercentBadge(evaluation.evPercent)
                        TabularText(
                            text = "Min +EV: ${formatOdds(evaluation.minProfitableRawOdds)}",
                            color = TerminalColors.SharpCyan,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("RAW → NET EFFECTIVE", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            TabularText(
                                "${formatOdds(evaluation.offeredRawOdds)} → ${formatOdds3(evaluation.taxBreakdown.netEffectiveOdds)}",
                                fontSize = 14.sp,
                                color = if (evaluation.taxBreakdown.netEffectiveOdds < evaluation.offeredRawOdds) TerminalColors.MarginalAmber else TerminalColors.TextPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("EXPECTED PROFIT", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            TabularText(
                                formatSignedEur(evaluation.expectedProfitEur),
                                fontSize = 14.sp,
                                color = if (evaluation.expectedProfitEur >= 0) TerminalColors.EvGreen else TerminalColors.NegRed
                            )
                        }
                    }

                    if (selectedVenue.isCroatianDomestic && (applyMt || applyTax)) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "HR Deductions: MT -${formatEur(evaluation.taxBreakdown.mtFeeAmount)} · Tax -${formatEur(evaluation.taxBreakdown.taxAmount)}",
                            fontSize = 11.sp,
                            color = TerminalColors.MarginalAmber
                        )
                    }

                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = TerminalColors.Divider)

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "RECOMMENDED (${String.format(Locale.US, "%.2f", settings.kellyMultiplier)}x KELLY)",
                                fontSize = 9.sp,
                                color = TerminalColors.TextSecondary
                            )
                            TabularText(
                                text = formatEur(evaluation.recommendedStake),
                                fontSize = 20.sp,
                                color = if (evaluation.recommendedStake > 0) TerminalColors.EvGreen else TerminalColors.NegRed
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (evaluation.isCappedByPortfolioExposure) {
                                TerminalBadge(
                                    "PORTFOLIO CAP (${formatEur(evaluation.remainingPortfolioCapacityEur)} left)",
                                    TerminalColors.NegRed,
                                    TerminalColors.NegRedBg
                                )
                            } else if (evaluation.isCappedByMaxBet) {
                                TerminalBadge(
                                    "CAPPED AT ${String.format(Locale.US, "%.1f", settings.maxBetCapPercent)}% MAX",
                                    TerminalColors.MarginalAmber,
                                    TerminalColors.MarginalAmberBg
                                )
                            }
                            if (evaluation.confidenceScaleApplied < 0.98) {
                                TerminalBadge(
                                    "CONF SCALE ${String.format(Locale.US, "%.0f", evaluation.confidenceScaleApplied * 100)}%",
                                    TerminalColors.SteamPurple,
                                    TerminalColors.SteamPurpleBg
                                )
                            }
                        }
                    }

                    // HR Ticket-Split Optimizer Alert (when single slip crosses €1,500 winnings bracket)
                    evaluation.ticketSplitRecommendation?.let { split ->
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(TerminalColors.EvGreenBg)
                                .border(0.8.dp, TerminalColors.EvGreen.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Bolt, null, tint = TerminalColors.EvGreen, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(
                                        "HR TAX SPLIT: ${split.ticketCount}× ${formatEur(split.stakePerTicketEur)} saves ${formatEur(split.taxSavedEur)}!",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TerminalColors.EvGreen
                                    )
                                    Text(
                                        "Net Odds ${formatOdds3(split.singleNetEffectiveOdds)} → ${formatOdds3(split.splitNetEffectiveOdds)} (stays in 10% bracket)",
                                        fontSize = 10.sp,
                                        color = TerminalColors.TextPrimary
                                    )
                                }
                            }
                            Switch(checked = applyTicketSplit, onCheckedChange = { applyTicketSplit = it })
                        }
                    }
                }
            }

            // Secondary Metadata & Custom Stake
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = matchName,
                    onValueChange = { matchName = it },
                    label = { Text("Match") },
                    singleLine = true,
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedTextField(
                    value = selection,
                    onValueChange = { selection = it },
                    label = { Text("Pick") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = market,
                    onValueChange = { market = it },
                    label = { Text("Market") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = customStakeText,
                    onValueChange = { customStakeText = it },
                    label = { Text("Override Stake €") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            if (selectedVenue == BookmakerVenue.AZURO) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val url = AzuroService.buildMetaMaskAzuroUrl(settings.azuroFrontendUrl, matchName.takeIf { it.isNotBlank() })
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(settings.azuroFrontendUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    Toast.makeText(context, "Nije moguće otvoriti MetaMask ili preglednik.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Azuro u MetaMasku", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.MarginalAmber)
                    }
                    OutlinedButton(
                        onClick = {
                            val url = AzuroService.buildPhantomAzuroUrl(settings.azuroFrontendUrl, matchName.takeIf { it.isNotBlank() })
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(settings.azuroFrontendUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    Toast.makeText(context, "Nije moguće otvoriti Phantom ili preglednik.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Azuro u Phantomu", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SteamPurple)
                    }
                }
            }

            if (evaluation != null) {
                val stakeToLog = customStake ?: evaluation.recommendedStake.takeIf { it > 0.0 } ?: 10.0
                val splitCount = if (applyTicketSplit) evaluation.ticketSplitRecommendation?.ticketCount ?: 1 else 1
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLogBet(
                            matchName.ifBlank { "Ručni listić" },
                            prefill.sport,
                            market.ifBlank { "Glavno tržište" },
                            selection.ifBlank { "Odabir" },
                            selectedVenue,
                            stakeToLog,
                            evaluation.offeredRawOdds,
                            applyMt,
                            applyTax,
                            fairOdds,
                            evaluation.evPercent,
                            splitCount
                        )
                        onClearOcr()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen)
                ) {
                    Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    val splitTxt = if (splitCount > 1) " ($splitCount split listića)" else ""
                    Text("SPREMI ${formatEur(stakeToLog)}$splitTxt U OKLADE", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
            }
        }
    }
}

package com.betterplacebet.ui.screens.tracker

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.ui.components.ClvPercentBadge
import com.betterplacebet.ui.components.EquityAndClvChart
import com.betterplacebet.ui.components.EvPercentBadge
import com.betterplacebet.ui.components.ExposureSegmentedBar
import com.betterplacebet.ui.components.HeroTerminalCard
import com.betterplacebet.ui.components.LiveHedgeCashoutSheet
import com.betterplacebet.ui.components.MonteCarloStatsSheet
import com.betterplacebet.ui.components.TabularText
import com.betterplacebet.ui.components.TerminalBadge
import com.betterplacebet.ui.components.TerminalBanner
import com.betterplacebet.ui.components.TerminalCard
import com.betterplacebet.ui.components.VenueChip
import com.betterplacebet.ui.components.formatEur
import com.betterplacebet.ui.components.formatOdds
import com.betterplacebet.ui.components.formatOdds3
import com.betterplacebet.ui.components.formatSignedEur
import com.betterplacebet.ui.theme.TerminalColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BetTrackerScreen(viewModel: BetTrackerViewModel) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val bets by viewModel.bets.collectAsState()
    val liveScores by viewModel.liveScores.collectAsState()
    val summary by viewModel.portfolioSummary.collectAsState()

    var showManualBetDialog by remember { mutableStateOf(false) }
    var closingOddsTargetBet by remember { mutableStateOf<BetRecord?>(null) }
    var liveHedgeTargetBet by remember { mutableStateOf<BetRecord?>(null) }

    val visibleBets = remember(bets, uiState.filter) {
        when (uiState.filter) {
            TrackerFilter.ALL -> bets
            TrackerFilter.PENDING -> bets.filter { it.status == BetStatus.PENDING }
            TrackerFilter.SETTLED -> bets.filter { it.status != BetStatus.PENDING }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalColors.Bg)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TerminalColors.Surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("PORTFOLIO & CLV TRACKER", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.EvGreen)
                Text("Swipe Pending Bets: Right = WON · Left = LOST", fontSize = 10.sp, color = TerminalColors.TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = {
                    viewModel.exportCsv { uri ->
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, "BetterPlaceBet Ledger CSV")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Export Bets CSV"))
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Export CSV", tint = TerminalColors.SharpCyan)
                }
                IconButton(onClick = { showManualBetDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Manual Bet", tint = TerminalColors.EvGreen)
                }
            }
        }
        HorizontalDivider(color = TerminalColors.Divider)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            uiState.errorMessage?.let { err ->
                item { TerminalBanner(err, isError = true, onDismiss = viewModel::dismissMessages) }
            }
            uiState.statusMessage?.let { msg ->
                item { TerminalBanner(msg, isError = false, onDismiss = viewModel::dismissMessages) }
            }

            if (summary.tiltGuard.isCooldownActive) {
                item {
                    TerminalCard(
                        containerColor = TerminalColors.NegRedBg,
                        borderColor = TerminalColors.NegRed.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = "🛡️ TILT GUARD COOL-DOWN ACTIVE (0.5× KELLY)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TerminalColors.NegRed
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "24h Loss: ${formatEur(summary.tiltGuard.dailyLossEur)} / ${formatEur(summary.tiltGuard.dailyLimitEur)} · " +
                                "7d Loss: ${formatEur(summary.tiltGuard.weeklyLossEur)} / ${formatEur(summary.tiltGuard.weeklyLimitEur)}. Trade Ticket automatically halves Kelly sizing.",
                            fontSize = 11.sp,
                            color = TerminalColors.TextPrimary
                        )
                    }
                }
            }

            // Portfolio Exposure & Equity/CLV Curve Hero Dashboard
            item {
                HeroTerminalCard(glowColor = TerminalColors.HeroGlowCyan) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("OPEN EXPOSURE", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = TerminalColors.TextSecondary)
                            TabularText(
                                text = formatEur(summary.openExposureEur),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (summary.openExposurePercent >= settings.maxPortfolioExposurePercent) TerminalColors.MarginalAmber else TerminalColors.TextPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("LIQUID BANKROLL", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                            TabularText(formatEur(summary.liquidBankrollEur), fontSize = 16.sp, color = TerminalColors.SharpCyan)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    ExposureSegmentedBar(
                        openExposureEur = summary.openExposureEur,
                        totalBankrollEur = summary.totalBankrollEur,
                        maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent
                    )

                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = TerminalColors.Divider)

                    // Realized P/L vs Expected CLV Curve Chart
                    EquityAndClvChart(bets = bets)

                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = TerminalColors.Divider)

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("NET P/L", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            TabularText(
                                formatSignedEur(summary.totalProfitEur),
                                fontSize = 14.sp,
                                color = if (summary.totalProfitEur >= 0) TerminalColors.EvGreen else TerminalColors.NegRed
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("ROI %", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            TabularText(
                                "${if (summary.totalRoiPercent >= 0) "+" else ""}${String.format(Locale.US, "%.2f", summary.totalRoiPercent)}%",
                                fontSize = 14.sp,
                                color = if (summary.totalRoiPercent >= 0) TerminalColors.EvGreen else TerminalColors.NegRed
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("AVG CLV %", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            val clv = summary.avgClvPercent
                            TabularText(
                                text = clv?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.2f", it)}%" } ?: "—",
                                fontSize = 14.sp,
                                color = when {
                                    clv == null -> TerminalColors.TextMuted
                                    clv >= 0 -> TerminalColors.EvGreen
                                    else -> TerminalColors.NegRed
                                }
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("WIN RATE", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            TabularText("${String.format(Locale.US, "%.0f", summary.winRatePercent)}% (${summary.settledCount})", fontSize = 13.sp)
                        }
                    }
                }
            }

            // Action Row: AI Audit, Monte Carlo, Auto-Settle & Azuro Sync
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = viewModel::runAiPerformanceAudit,
                            enabled = !uiState.isAuditing,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.SurfaceHighlight)
                        ) {
                            if (uiState.isAuditing) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = TerminalColors.SteamPurple)
                                Spacer(Modifier.width(6.dp))
                                Text("Auditing...", color = TerminalColors.SteamPurple, fontSize = 11.sp)
                            } else {
                                Icon(Icons.Default.Analytics, null, modifier = Modifier.size(15.dp), tint = TerminalColors.SteamPurple)
                                Spacer(Modifier.width(5.dp))
                                Text("AI Audit", color = TerminalColors.SteamPurple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(onClick = viewModel::openMonteCarloReport, modifier = Modifier.weight(1f)) {
                            Text("Skill & Monte Carlo", color = TerminalColors.SharpCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = viewModel::checkAutoSettle,
                            enabled = !uiState.isCheckingAutoSettle,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.isCheckingAutoSettle) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Auto-Settle (ESPN)", color = TerminalColors.EvGreen, fontSize = 11.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = viewModel::syncAzuroOnChainBets,
                            enabled = !uiState.isSyncingAzuro,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.isSyncingAzuro) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Sync Azuro Bets", color = TerminalColors.MarginalAmber, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Per-Bookmaker Breakdown Strip
            if (summary.byBookmaker.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        summary.byBookmaker.forEach { stat ->
                            TerminalCard(modifier = Modifier.width(152.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(stat.bookmaker.displayName, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("${stat.totalBets}", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                                }
                                Spacer(Modifier.height(3.dp))
                                TabularText(
                                    formatSignedEur(stat.netProfitEur),
                                    fontSize = 14.sp,
                                    color = if (stat.netProfitEur >= 0) TerminalColors.EvGreen else TerminalColors.NegRed
                                )
                                Text(
                                    "ROI ${String.format(Locale.US, "%.1f", stat.roiPercent)}% · CLV ${stat.avgClvPercent?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "—"}",
                                    fontSize = 10.sp,
                                    color = TerminalColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Filter Chips
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrackerFilter.entries.forEach { f ->
                        FilterChip(
                            selected = uiState.filter == f,
                            onClick = { viewModel.setFilter(f) },
                            label = { Text(f.label, fontSize = 11.sp) }
                        )
                    }
                }
            }

            // Bet Ledger List (with Swipe-to-Settle on PENDING bets!)
            if (visibleBets.isEmpty()) {
                item {
                    TerminalCard(containerColor = TerminalColors.SurfaceElevated) {
                        Text("No bets logged yet.", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap any price tile on the Scanner or share a betting slip screenshot to BetterPlaceBet to log +EV bets in 1 tap. Auto-CLV automatically updates closing odds when you refresh before kickoff.",
                            fontSize = 12.sp,
                            color = TerminalColors.TextSecondary
                        )
                    }
                }
            } else {
                items(visibleBets, key = { it.id }) { bet ->
                    val matchedLive = remember(bet.matchName, liveScores) {
                        val bm = bet.matchName.lowercase()
                        liveScores.firstOrNull { g ->
                            val ht = g.homeTeam.lowercase().split(" ").filter { it.length >= 4 }
                            val at = g.awayTeam.lowercase().split(" ").filter { it.length >= 4 }
                            ht.any { bm.contains(it) } && at.any { bm.contains(it) }
                        }
                    }
                    val liveScoreLabel = matchedLive?.let {
                        val prefix = if (it.isLive) "● " else ""
                        "$prefix${it.statusClock} · ${it.homeScore}-${it.awayScore}"
                    }
                    if (bet.status == BetStatus.PENDING) {
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                when (value) {
                                    SwipeToDismissBoxValue.StartToEnd -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.settleBet(bet.id, BetStatus.WON)
                                        false
                                    }
                                    SwipeToDismissBoxValue.EndToStart -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.settleBet(bet.id, BetStatus.LOST)
                                        false
                                    }
                                    SwipeToDismissBoxValue.Settled -> false
                                }
                            }
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {
                                val dir = dismissState.dismissDirection
                                val bg = when (dir) {
                                    SwipeToDismissBoxValue.StartToEnd -> TerminalColors.EvGreenBg
                                    SwipeToDismissBoxValue.EndToStart -> TerminalColors.NegRedBg
                                    else -> TerminalColors.Bg
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(bg)
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = if (dir == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
                                ) {
                                    if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Check, null, tint = TerminalColors.EvGreen)
                                            Spacer(Modifier.width(6.dp))
                                            Text("SETTLE WON", fontWeight = FontWeight.ExtraBold, color = TerminalColors.EvGreen, fontSize = 12.sp)
                                        }
                                    } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("SETTLE LOST", fontWeight = FontWeight.ExtraBold, color = TerminalColors.NegRed, fontSize = 12.sp)
                                            Spacer(Modifier.width(6.dp))
                                            Icon(Icons.Default.Close, null, tint = TerminalColors.NegRed)
                                        }
                                    }
                                }
                            }
                        ) {
                            BetLedgerCard(
                                bet = bet,
                                liveScoreBadge = liveScoreLabel,
                                onSettle = { status -> viewModel.settleBet(bet.id, status) },
                                onEditClosingOdds = { closingOddsTargetBet = bet },
                                onOpenLiveHedge = { liveHedgeTargetBet = bet },
                                onDelete = { viewModel.deleteBet(bet.id) }
                            )
                        }
                    } else {
                        BetLedgerCard(
                            bet = bet,
                            liveScoreBadge = liveScoreLabel,
                            onSettle = { status -> viewModel.settleBet(bet.id, status) },
                            onEditClosingOdds = { closingOddsTargetBet = bet },
                            onOpenLiveHedge = { liveHedgeTargetBet = bet },
                            onDelete = { viewModel.deleteBet(bet.id) }
                        )
                    }
                }
            }
        }
    }

    if (showManualBetDialog) {
        ManualBetDialog(
            onSave = { match, sport, market, sel, venue, stake, rawOdds, mt, tax, fair, close, notes ->
                viewModel.addManualBet(match, sport, market, sel, venue, stake, rawOdds, mt, tax, fair, close, notes)
                showManualBetDialog = false
            },
            onDismiss = { showManualBetDialog = false }
        )
    }

    closingOddsTargetBet?.let { bet ->
        var closeText by remember(bet.id) {
            mutableStateOf(bet.closingSharpOdds?.let { formatOdds3(it) } ?: bet.sharpFairOddsAtPlacement?.let { formatOdds3(it) } ?: "")
        }
        AlertDialog(
            onDismissRequest = { closingOddsTargetBet = null },
            containerColor = TerminalColors.Surface,
            title = { Text("Update Closing Sharp Fair Odds", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${bet.matchName} · ${bet.selection}", fontSize = 12.sp, color = TerminalColors.TextSecondary)
                    Text("Your Net Effective Odds: ${formatOdds3(bet.netEffectiveOdds)}", fontSize = 12.sp, color = TerminalColors.SharpCyan)
                    OutlinedTextField(
                        value = closeText,
                        onValueChange = { closeText = it },
                        label = { Text("Closing No-Vig Sharp Odds") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    closeText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 1.0 }?.let {
                        viewModel.updateClosingSharpOdds(bet.id, it)
                    }
                    closingOddsTargetBet = null
                }) { Text("Save CLV", color = TerminalColors.EvGreen) }
            },
            dismissButton = {
                TextButton(onClick = { closingOddsTargetBet = null }) { Text("Cancel") }
            }
        )
    }

    uiState.auditReport?.let { report ->
        AlertDialog(
            onDismissRequest = viewModel::dismissAuditDialog,
            containerColor = TerminalColors.Surface,
            title = {
                Column {
                    Text("AI PERFORMANCE & CLV AUDIT", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SteamPurple)
                    uiState.auditProviderLabel?.let { Text(it, fontSize = 10.sp, color = TerminalColors.TextSecondary) }
                }
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(report, fontSize = 12.sp, lineHeight = 18.sp, color = TerminalColors.TextPrimary)
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissAuditDialog) { Text("Close") }
            }
        )
    }

    liveHedgeTargetBet?.let { bet ->
        LiveHedgeCashoutSheet(
            bet = bet,
            polymarketSlippageDefault = settings.polymarketSlippagePercent,
            onDismiss = { liveHedgeTargetBet = null }
        )
    }

    uiState.monteCarloReport?.let { mc ->
        MonteCarloStatsSheet(
            report = mc,
            onDismiss = viewModel::dismissMonteCarloReport
        )
    }

    if (uiState.autoSettleCandidates.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = viewModel::dismissAutoSettle,
            containerColor = TerminalColors.Surface,
            title = { Text("Auto-Settle Finished Bets (${uiState.autoSettleCandidates.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.autoSettleCandidates.forEach { c ->
                        TerminalCard(containerColor = TerminalColors.Bg) {
                            Text(c.finalScoreText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("Pick: ${c.bet.selection} → ${c.suggestedStatus.label} (${c.reason})", fontSize = 11.sp, color = if (c.suggestedStatus == BetStatus.WON) TerminalColors.EvGreen else TerminalColors.NegRed)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmAutoSettle(uiState.autoSettleCandidates) }) {
                    Text("Confirm All", color = TerminalColors.EvGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAutoSettle) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BetLedgerCard(
    bet: BetRecord,
    liveScoreBadge: String?,
    onSettle: (BetStatus) -> Unit,
    onEditClosingOdds: () -> Unit,
    onOpenLiveHedge: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = remember(bet.createdAtMs) {
        SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date(bet.createdAtMs))
    }
    val statusColor = when (bet.status) {
        BetStatus.PENDING -> TerminalColors.MarginalAmber
        BetStatus.WON -> TerminalColors.EvGreen
        BetStatus.LOST -> TerminalColors.NegRed
        BetStatus.VOID -> TerminalColors.TextSecondary
    }

    TerminalCard(borderColor = statusColor.copy(alpha = 0.45f)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                TerminalBadge(bet.bookmaker.displayName, TerminalColors.SharpCyan, TerminalColors.SharpCyanBg)
                TerminalBadge(bet.sport.shortCode, TerminalColors.TextSecondary, TerminalColors.SurfaceElevated)
                if (bet.hrMtApplied || bet.hrTaxApplied) {
                    TerminalBadge("HR TAX/MT", TerminalColors.MarginalAmber, TerminalColors.MarginalAmberBg)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(dateStr, fontSize = 10.sp, color = TerminalColors.TextMuted)
                IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = TerminalColors.TextMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(bet.matchName, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (!liveScoreBadge.isNullOrBlank()) {
                TerminalBadge(liveScoreBadge, TerminalColors.NegRed, TerminalColors.NegRedBg)
            }
        }
        Text("${bet.market} · ${bet.selection}", fontSize = 12.sp, color = TerminalColors.SharpCyan)
        if (bet.notes.isNotBlank()) {
            Text(bet.notes, fontSize = 10.sp, color = TerminalColors.SteamPurple)
        }

        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("STAKE", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                TabularText(formatEur(bet.stakeEur), fontSize = 13.sp)
            }
            Column {
                Text("RAW → NET ODDS", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                TabularText("${formatOdds(bet.rawOdds)} → ${formatOdds3(bet.netEffectiveOdds)}", fontSize = 13.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("STATUS / P&L", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                val txt = if (bet.status == BetStatus.PENDING) "OPEN" else "${bet.status.label} (${formatSignedEur(bet.realizedProfitEur)})"
                TabularText(txt, fontSize = 12.sp, color = statusColor)
            }
        }

        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                bet.evPercentAtPlacement?.let { EvPercentBadge(it) }
                bet.clvPercent?.let { ClvPercentBadge(it) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (bet.status == BetStatus.PENDING) {
                    TextButton(onClick = onOpenLiveHedge, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                        Text("Hedge / Cashout", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen)
                    }
                }
                TextButton(onClick = onEditClosingOdds, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                    Icon(Icons.Default.Edit, null, modifier = Modifier.size(13.dp), tint = TerminalColors.SharpCyan)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (bet.closingSharpOdds != null) "Close: ${formatOdds(bet.closingSharpOdds)}" else "Set Close",
                        fontSize = 11.sp,
                        color = TerminalColors.SharpCyan
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            BetStatus.entries.forEach { st ->
                FilterChip(
                    selected = bet.status == st,
                    onClick = { onSettle(st) },
                    label = { Text(st.label, fontSize = 10.sp) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ManualBetDialog(
    onSave: (
        matchName: String,
        sport: SportType,
        market: String,
        selection: String,
        venue: BookmakerVenue,
        stakeEur: Double,
        rawOdds: Double,
        applyMt: Boolean,
        applyTax: Boolean,
        sharpFairOdds: Double?,
        closingSharpOdds: Double?,
        notes: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var matchName by remember { mutableStateOf("") }
    var sport by remember { mutableStateOf(SportType.FOOTBALL) }
    var market by remember { mutableStateOf("1X2 / Moneyline") }
    var selection by remember { mutableStateOf("") }
    var venue by remember { mutableStateOf(BookmakerVenue.SUPERSPORT) }
    var stakeText by remember { mutableStateOf("25") }
    var rawOddsText by remember { mutableStateOf("2.25") }
    var applyMt by remember { mutableStateOf(true) }
    var applyTax by remember { mutableStateOf(true) }
    var fairOddsText by remember { mutableStateOf("") }
    var closeOddsText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TerminalColors.Surface,
        title = { Text("Log Manual Bet", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BookmakerVenue.entries.forEach { v ->
                        VenueChip(venue = v, selected = venue == v, onClick = {
                            venue = v
                            applyMt = v.defaultMtEnabled
                            applyTax = v.defaultTaxEnabled
                        })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SportType.entries.forEach { s ->
                        FilterChip(selected = sport == s, onClick = { sport = s }, label = { Text(s.shortCode, fontSize = 10.sp) })
                    }
                }
                OutlinedTextField(value = matchName, onValueChange = { matchName = it }, label = { Text("Match Name") }, singleLine = true)
                OutlinedTextField(value = selection, onValueChange = { selection = it }, label = { Text("Selection") }, singleLine = true)
                OutlinedTextField(value = market, onValueChange = { market = it }, label = { Text("Market") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stakeText,
                        onValueChange = { stakeText = it },
                        label = { Text("Stake €") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rawOddsText,
                        onValueChange = { rawOddsText = it },
                        label = { Text("Raw Odds") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (venue.isCroatianDomestic) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("5% MT", fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                            Switch(checked = applyMt, onCheckedChange = { applyMt = it })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("HR Tax", fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                            Switch(checked = applyTax, onCheckedChange = { applyTax = it })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fairOddsText,
                        onValueChange = { fairOddsText = it },
                        label = { Text("Fair Odds (opt)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = closeOddsText,
                        onValueChange = { closeOddsText = it },
                        label = { Text("Closing Odds (opt)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val stake = stakeText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 0 } ?: 10.0
                val odds = rawOddsText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 1.0 } ?: 2.0
                onSave(
                    matchName.ifBlank { "Manual Bet" },
                    sport,
                    market,
                    selection.ifBlank { "Pick" },
                    venue,
                    stake,
                    odds,
                    applyMt,
                    applyTax,
                    fairOddsText.replace(",", ".").toDoubleOrNull(),
                    closeOddsText.replace(",", ".").toDoubleOrNull(),
                    notes
                )
            }) { Text("Save Bet", color = TerminalColors.EvGreen, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

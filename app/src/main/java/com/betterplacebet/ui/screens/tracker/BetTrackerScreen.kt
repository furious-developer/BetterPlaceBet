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
import androidx.compose.material.icons.filled.AutoAwesome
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.betterplacebet.domain.math.EdgeProfileEngine
import com.betterplacebet.domain.model.AppSettings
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
import com.betterplacebet.ui.components.SectionHeader
import com.betterplacebet.ui.components.SegmentedPillBar
import com.betterplacebet.ui.components.TabularText
import com.betterplacebet.ui.components.TerminalBadge
import com.betterplacebet.ui.components.TerminalBanner
import com.betterplacebet.ui.components.TerminalCard
import com.betterplacebet.ui.components.TerminalTopBar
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
fun BetTrackerScreen(
    viewModel: BetTrackerViewModel,
    onOpenAiStandalone: () -> Unit = {}
) {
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
    var subTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Aktivne, 1 = Povijest, 2 = Analitika

    val pendingBets = remember(bets) { bets.filter { it.status == BetStatus.PENDING } }
    val settledBets = remember(bets) { bets.filter { it.status != BetStatus.PENDING } }
    val edgeProfile = remember(bets) { EdgeProfileEngine.buildProfile(bets) }
    val visibleBets = if (subTab == 0) pendingBets else settledBets

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalColors.Bg)
    ) {
        TerminalTopBar(
            title = "Oklade",
            titleColor = TerminalColors.TextPrimary,
            actions = {
                IconButton(onClick = onOpenAiStandalone, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "AI Analitičar", tint = TerminalColors.ChampagneGold, modifier = Modifier.size(19.dp))
                }
                IconButton(
                    onClick = {
                        viewModel.exportCsv { uri ->
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, "BetterPlaceBet Evidencija CSV")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Izvezi oklade (CSV)"))
                        }
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Izvezi CSV", tint = TerminalColors.TextSecondary, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { showManualBetDialog = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "Dodaj ručno", tint = TerminalColors.EvGreen, modifier = Modifier.size(21.dp))
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            SegmentedPillBar(
                options = listOf(
                    "Aktivne (${pendingBets.size})",
                    "Povijest (${settledBets.size})",
                    "Analitika"
                ),
                selectedIndex = subTab,
                accentColor = TerminalColors.ChampagneGold,
                onSelect = { subTab = it }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            text = "🛡️ TILT GUARD AKTIVAN (0.5× KELLY)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TerminalColors.NegRed
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "Gubitak 24h: ${formatEur(summary.tiltGuard.dailyLossEur)} / ${formatEur(summary.tiltGuard.dailyLimitEur)} · " +
                                "7d: ${formatEur(summary.tiltGuard.weeklyLossEur)} / ${formatEur(summary.tiltGuard.weeklyLimitEur)}. Kelly ulog je automatski prepolovljen.",
                            fontSize = 11.sp,
                            color = TerminalColors.TextPrimary
                        )
                    }
                }
            }

            // Compact Hero Summary on Aktivne / Povijest, Full Equity + Analytics on Analitika
            item {
                HeroTerminalCard(glowColor = TerminalColors.HeroGlowCyan) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("OTVORENA IZLOŽENOST", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = TerminalColors.TextSecondary)
                            TabularText(
                                text = formatEur(summary.openExposureEur),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (summary.openExposurePercent >= settings.maxPortfolioExposurePercent) TerminalColors.MarginalAmber else TerminalColors.TextPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("SLOBODNI BANKROLL", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                            TabularText(formatEur(summary.liquidBankrollEur), fontSize = 16.sp, color = TerminalColors.SharpCyan)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    ExposureSegmentedBar(
                        openExposureEur = summary.openExposureEur,
                        totalBankrollEur = summary.totalBankrollEur,
                        maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent
                    )

                    if (subTab == 2) {
                        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = TerminalColors.Divider)
                        EquityAndClvChart(bets = bets)
                    }

                    HorizontalDivider(Modifier.padding(vertical = 9.dp), color = TerminalColors.Divider)

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("NETO P/L", fontSize = 9.sp, color = TerminalColors.TextSecondary)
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
                            Text("PROSJ. CLV", fontSize = 9.sp, color = TerminalColors.TextSecondary)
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
                            Text("USPJEŠNOST", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            TabularText("${String.format(Locale.US, "%.0f", summary.winRatePercent)}% (${summary.settledCount})", fontSize = 13.sp)
                        }
                    }
                }
            }

            if (subTab == 2) {
                // ANALITIKA POD-TAB: AI Audit, Monte Carlo + Brier, Osobni Edge Profile po sportu & kladionici
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = viewModel::runAiPerformanceAudit,
                            enabled = !uiState.isAuditing,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.SurfaceHighlight)
                        ) {
                            if (uiState.isAuditing) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = TerminalColors.SteamPurple)
                                Spacer(Modifier.width(6.dp))
                                Text("Analiziram...", color = TerminalColors.SteamPurple, fontSize = 11.sp)
                            } else {
                                Icon(Icons.Default.Analytics, null, modifier = Modifier.size(15.dp), tint = TerminalColors.SteamPurple)
                                Spacer(Modifier.width(5.dp))
                                Text("AI Audit portfelja", color = TerminalColors.SteamPurple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(onClick = viewModel::openMonteCarloReport, modifier = Modifier.weight(1f)) {
                            Text("Monte Carlo & Brier", color = TerminalColors.SharpCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Osobni Edge Profile po sportu (Phase 3 Closed-Loop Feedback)
                item {
                    TerminalCard {
                        SectionHeader("OSOBNI EDGE PROFILE (PO SPORTU)", "Empirijski CLV profil koji automatski vodi tvoje PLAY NOW preporuke")
                        Spacer(Modifier.height(8.dp))
                        if (edgeProfile.bySport.isEmpty()) {
                            Text(
                                "Zabilježi barem 3 oklade sa closing CLV kvotom u istom sportu kako bi algoritam izgradio tvoj osobni profil uspješnosti.",
                                fontSize = 11.sp,
                                color = TerminalColors.TextSecondary
                            )
                        } else {
                            edgeProfile.bySport.values.sortedByDescending { it.avgClvPercent }.forEachIndexed { idx, st ->
                                if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = TerminalColors.Divider)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(st.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text("${st.sampleSize} CLV oklada · ROI ${String.format(Locale.US, "%.1f", st.roiPercent)}%", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                                    }
                                    ClvPercentBadge(st.avgClvPercent)
                                }
                            }
                        }
                    }
                }

                // Učinak po kladionici
                if (summary.byBookmaker.any { it.totalBets > 0 }) {
                    item {
                        TerminalCard {
                            SectionHeader("UČINAK PO KLADIONICI", "Neto profit nakon HR poreza vs 0% kripto")
                            Spacer(Modifier.height(8.dp))
                            summary.byBookmaker.filter { it.totalBets > 0 }.forEachIndexed { idx, stat ->
                                if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = TerminalColors.Divider)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("${stat.bookmaker.displayName} (${stat.totalBets})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            "ROI ${String.format(Locale.US, "%.1f", stat.roiPercent)}% · CLV ${stat.avgClvPercent?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "—"}",
                                            fontSize = 10.sp,
                                            color = TerminalColors.TextSecondary
                                        )
                                    }
                                    TabularText(
                                        formatSignedEur(stat.netProfitEur),
                                        fontSize = 14.sp,
                                        color = if (stat.netProfitEur >= 0) TerminalColors.EvGreen else TerminalColors.NegRed
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // AKTIVNE / POVIJEST AKCIJE (Auto-Settle + Sync Azuro)
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = viewModel::checkAutoSettle,
                            enabled = !uiState.isCheckingAutoSettle,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.isCheckingAutoSettle) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Auto-Zaključi (ESPN)", color = TerminalColors.EvGreen, fontSize = 11.sp)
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
                                Text("Uvezi Azuro oklade", color = TerminalColors.MarginalAmber, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Lista oklada
                if (visibleBets.isEmpty()) {
                    item {
                        TerminalCard(containerColor = TerminalColors.SurfaceElevated) {
                            Text(
                                if (subTab == 0) "Trenutno nemaš otvorenih oklada." else "Nema zaključenih oklada u povijesti.",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Dodirni bilo koju kvotu na Ponudi/Signalima ili skeniraj HR listić za unos oklade. Auto-CLV će automatski uhvatiti završnu kvotu 15 min prije početka.",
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
                                                Text("DOBITNA", fontWeight = FontWeight.ExtraBold, color = TerminalColors.EvGreen, fontSize = 12.sp)
                                            }
                                        } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text("GUBITNA", fontWeight = FontWeight.ExtraBold, color = TerminalColors.NegRed, fontSize = 12.sp)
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
    }

    if (showManualBetDialog) {
        ManualBetDialog(
            settings = settings,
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
    settings: AppSettings,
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
    var applyMt by remember { mutableStateOf(settings.superSportMtDefault) }
    var applyTax by remember { mutableStateOf(settings.superSportTaxDefault) }
    var fairOddsText by remember { mutableStateOf("") }
    var closeOddsText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TerminalColors.Surface,
        title = { Text("Dodaj ručnu okladu", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BookmakerVenue.entries.forEach { v ->
                        VenueChip(venue = v, selected = venue == v, onClick = {
                            venue = v
                            applyMt = when (v) {
                                BookmakerVenue.SUPERSPORT -> settings.superSportMtDefault
                                BookmakerVenue.FAVBET -> settings.favbetMtDefault
                                else -> false
                            }
                            applyTax = when (v) {
                                BookmakerVenue.SUPERSPORT -> settings.superSportTaxDefault
                                BookmakerVenue.FAVBET -> settings.favbetTaxDefault
                                else -> false
                            }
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

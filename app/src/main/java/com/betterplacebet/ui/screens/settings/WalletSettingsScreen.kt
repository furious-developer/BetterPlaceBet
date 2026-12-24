package com.betterplacebet.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.data.remote.AzuroService
import com.betterplacebet.domain.model.AiProviderSettings
import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.ui.components.ExposureSegmentedBar
import com.betterplacebet.ui.components.HeroTerminalCard
import com.betterplacebet.ui.components.QuotaPill
import com.betterplacebet.ui.components.SectionHeader
import com.betterplacebet.ui.components.TabularText
import com.betterplacebet.ui.components.TerminalBadge
import com.betterplacebet.ui.components.TerminalBanner
import com.betterplacebet.ui.components.TerminalCard
import com.betterplacebet.ui.components.WalletConnectBottomSheet
import com.betterplacebet.ui.components.formatEur
import com.betterplacebet.ui.theme.TerminalColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SettingsSheetType {
    NONE, API_AND_AI, RISK_AND_TAX, BACKGROUND_ALERTS, BACKUP_RESTORE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletSettingsScreen(viewModel: WalletSettingsViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val wallet by viewModel.walletBalances.collectAsState()
    val walletConn by viewModel.walletConnection.collectAsState()
    val summary by viewModel.portfolioSummary.collectAsState()
    val quota by viewModel.quotaStatus.collectAsState()

    var activeSheet by remember { mutableStateOf(SettingsSheetType.NONE) }
    var showWalletConnectSheet by remember { mutableStateOf(false) }

    var fiatInput by remember(wallet.fiatBankrollEur) { mutableStateOf(String.format(Locale.US, "%.2f", wallet.fiatBankrollEur)) }
    var polygonInput by remember(wallet.polygonAddress) { mutableStateOf(wallet.polygonAddress) }
    var solanaInput by remember(wallet.solanaAddress) { mutableStateOf(wallet.solanaAddress) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportBackup(uri) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importBackup(uri) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalColors.Bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TerminalColors.Surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("WALLET & CONTROL HUB", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.EvGreen)
                Text("Read-Only Web3 · Encrypted BYOK · Risk Engine", fontSize = 11.sp, color = TerminalColors.TextSecondary)
            }
            QuotaPill(quota)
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

            // 1. TOTAL BANKROLL & EXPOSURE AMBIENT GLOW HERO CARD
            item {
                HeroTerminalCard(glowColor = TerminalColors.HeroGlowTop, borderColor = TerminalColors.EvGreen.copy(alpha = 0.4f)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("TOTAL BANKROLL (FIAT + CRYPTO)", fontSize = 10.sp, letterSpacing = 0.6.sp, color = TerminalColors.TextSecondary)
                            TabularText(formatEur(wallet.totalBankrollEur), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.EvGreenBright)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("LIQUID AVAILABLE", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                            TabularText(formatEur(summary.liquidBankrollEur), fontSize = 16.sp, color = TerminalColors.SharpCyan)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    ExposureSegmentedBar(
                        openExposureEur = summary.openExposureEur,
                        totalBankrollEur = wallet.totalBankrollEur,
                        maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent
                    )

                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = TerminalColors.Divider)

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Fiat HR/EUR: ${formatEur(wallet.fiatBankrollEur)}", fontSize = 11.sp, color = TerminalColors.TextPrimary)
                        Text("Crypto Eq: ${formatEur(wallet.cryptoTotalEur)}", fontSize = 11.sp, color = TerminalColors.PolyBlue)
                    }
                    Text(
                        "Polygon: $${String.format(Locale.US, "%.2f", wallet.polygonUsdc)} USDC · $${String.format(Locale.US, "%.2f", wallet.polygonUsdt)} USDT (Azuro) · ${String.format(Locale.US, "%.2f", wallet.polygonPol)} POL",
                        fontSize = 10.sp,
                        color = TerminalColors.TextSecondary
                    )
                    Text(
                        "Solana: ${String.format(Locale.US, "%.3f", wallet.solanaSol)} SOL · $${String.format(Locale.US, "%.2f", wallet.solanaUsdc)} USDC  |  Live FX: 1 SOL=€${String.format(Locale.US, "%.1f", wallet.solToEurRate)} · 1 USDT=€${String.format(Locale.US, "%.2f", wallet.usdtToEurRate)}",
                        fontSize = 10.sp,
                        color = TerminalColors.TextMuted
                    )

                    Spacer(Modifier.height(10.dp))
                    // 1-Tap MetaMask & Phantom Connect Bar
                    Button(
                        onClick = { showWalletConnectSheet = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF031910))
                    ) {
                        val connSummary = when {
                            walletConn.metaMaskConnected && walletConn.phantomConnected -> "MetaMask & Phantom Connected ✓"
                            walletConn.metaMaskConnected -> "MetaMask Connected · Connect Phantom"
                            walletConn.phantomConnected -> "Phantom Connected · Connect MetaMask"
                            else -> "Connect MetaMask / Phantom Wallet"
                        }
                        Text(connSummary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    // Web3 Deep Link Launcher Row 1: Polymarket / MetaMask / Phantom
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { launchExternalDeepLink(context, "https://polymarket.com/sports", "https://polymarket.com/sports") },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(13.dp), tint = TerminalColors.PolyBlue)
                            Spacer(Modifier.width(4.dp))
                            Text("Polymarket", fontSize = 11.sp, color = TerminalColors.PolyBlue)
                        }
                        OutlinedButton(
                            onClick = { launchExternalDeepLink(context, "metamask://", "https://metamask.app.link/dapp/polymarket.com") },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(13.dp), tint = TerminalColors.MarginalAmber)
                            Spacer(Modifier.width(4.dp))
                            Text("MetaMask", fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                        }
                        OutlinedButton(
                            onClick = { launchExternalDeepLink(context, "phantom://", "https://phantom.app/") },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(13.dp), tint = TerminalColors.SteamPurple)
                            Spacer(Modifier.width(4.dp))
                            Text("Phantom", fontSize = 11.sp, color = TerminalColors.SteamPurple)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    // Web3 Deep Link Launcher Row 2: Azuro Non-Custodial Betting (MetaMask & Phantom -> Bookmaker.xyz Polygon)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                val mmUrl = AzuroService.buildMetaMaskAzuroUrl(settings.azuroFrontendUrl)
                                launchExternalDeepLink(context, mmUrl, settings.azuroFrontendUrl)
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(13.dp), tint = TerminalColors.EvGreen)
                            Spacer(Modifier.width(4.dp))
                            Text("Azuro · MetaMask", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen)
                        }
                        OutlinedButton(
                            onClick = {
                                val phUrl = AzuroService.buildPhantomAzuroUrl(settings.azuroFrontendUrl)
                                launchExternalDeepLink(context, phUrl, settings.azuroFrontendUrl)
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(13.dp), tint = TerminalColors.SharpCyan)
                            Spacer(Modifier.width(4.dp))
                            Text("Azuro · Phantom", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                        }
                    }
                }
            }

            // 2. FIAT & READ-ONLY PUBLIC ADDRESSES CARD
            item {
                TerminalCard {
                    SectionHeader("BANKROLL & READ-ONLY RPC WALLETS", "Public addresses only — signing stays in MetaMask/Phantom")
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(TerminalColors.NegRedBg)
                            .border(0.8.dp, TerminalColors.NegRed.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Security, null, tint = TerminalColors.NegRed, modifier = Modifier.size(15.dp))
                        Text("SECURITY LOCK: Private keys & seed phrases are automatically blocked.", fontSize = 11.sp, color = TerminalColors.TextPrimary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = fiatInput,
                            onValueChange = { fiatInput = it },
                            label = { Text("Fiat Bankroll €") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { fiatInput.replace(",", ".").toDoubleOrNull()?.let(viewModel::saveFiatBankroll) }) {
                            Text("Save")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = polygonInput,
                        onValueChange = { polygonInput = it },
                        label = { Text("Polygon Public Address (0x...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = solanaInput,
                        onValueChange = { solanaInput = it },
                        label = { Text("Solana Public Address (Base58)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.savePublicAddresses(polygonInput, solanaInput) }, modifier = Modifier.weight(1f)) {
                            Text("Save Addresses", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                viewModel.savePublicAddresses(polygonInput, solanaInput)
                                viewModel.syncOnChainWallets()
                            },
                            enabled = !uiState.isSyncingWallets,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.SharpCyan)
                        ) {
                            if (uiState.isSyncingWallets) {
                                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sync RPC", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 3. CLEAN CONTROL HUB ROWS (Focused Modal Sheets)
            item {
                Text("CONFIGURATION HUB", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = TerminalColors.SharpCyan)
            }

            item {
                HubMenuRow(
                    icon = Icons.Default.Key,
                    accent = TerminalColors.SharpCyan,
                    title = "API Keys & Multi-AI Engine (BYOK)",
                    subtitle = "Odds API: ${if (settings.oddsApiKey.isNotBlank()) "Set" else "Missing"} · Chat: ${settings.activeChatProvider.displayName} · Vision: ${settings.effectiveVisionProvider().displayName}",
                    onClick = { activeSheet = SettingsSheetType.API_AND_AI }
                )
            }
            item {
                HubMenuRow(
                    icon = Icons.Default.Tune,
                    accent = TerminalColors.EvGreen,
                    title = "Quant Risk, Devig & HR Tax Engine",
                    subtitle = "${settings.devigMethod.label} · ${String.format(Locale.US, "%.2f", settings.kellyMultiplier)}x Kelly · Max Bet ${String.format(Locale.US, "%.1f", settings.maxBetCapPercent)}% · Portfolio Cap ${String.format(Locale.US, "%.0f", settings.maxPortfolioExposurePercent)}%",
                    onClick = { activeSheet = SettingsSheetType.RISK_AND_TAX }
                )
            }
            item {
                HubMenuRow(
                    icon = Icons.Default.NotificationsActive,
                    accent = TerminalColors.MarginalAmber,
                    title = "Background WorkManager Alerts",
                    subtitle = if (settings.backgroundScanEnabled) {
                        "Active: ${settings.backgroundScanSport.displayName} every ${settings.backgroundScanIntervalMinutes}m"
                    } else {
                        "Disabled (0 background API calls)"
                    },
                    onClick = { activeSheet = SettingsSheetType.BACKGROUND_ALERTS }
                )
            }
            item {
                TerminalCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Samsung Biometric Fingerprint Lock", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen)
                            Text("Require fingerprint / device PIN on launch to protect keys & bankroll", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                        }
                        Switch(
                            checked = settings.biometricLockEnabled,
                            onCheckedChange = viewModel::toggleBiometricLock
                        )
                    }
                }
            }

            item {
                HubMenuRow(
                    icon = Icons.Default.Save,
                    accent = TerminalColors.SteamPurple,
                    title = "Local JSON Backup & Restore (SAF)",
                    subtitle = "Export/Import Room bets, CLV logs, odds snapshots & settings",
                    onClick = { activeSheet = SettingsSheetType.BACKUP_RESTORE }
                )
            }
        }
    }

    if (showWalletConnectSheet) {
        WalletConnectBottomSheet(
            connectionState = walletConn,
            walletBalances = wallet,
            azuroFrontendUrl = settings.azuroFrontendUrl,
            onBuildPhantomConnectUrl = viewModel::buildPhantomConnectUrl,
            onConnectMetaMaskAddress = viewModel::connectMetaMaskAddress,
            onConnectPhantomManual = viewModel::connectPhantomAddressManual,
            onDisconnectMetaMask = viewModel::disconnectMetaMask,
            onDisconnectPhantom = viewModel::disconnectPhantom,
            onDismiss = { showWalletConnectSheet = false }
        )
    }

    // Focused Modal Sheets for each Hub Section
    when (activeSheet) {
        SettingsSheetType.API_AND_AI -> ApiAndAiSettingsSheet(
            viewModel = viewModel,
            onDismiss = { activeSheet = SettingsSheetType.NONE }
        )
        SettingsSheetType.RISK_AND_TAX -> RiskAndTaxSettingsSheet(
            viewModel = viewModel,
            onDismiss = { activeSheet = SettingsSheetType.NONE }
        )
        SettingsSheetType.BACKGROUND_ALERTS -> BackgroundAlertsSheet(
            viewModel = viewModel,
            onDismiss = { activeSheet = SettingsSheetType.NONE }
        )
        SettingsSheetType.BACKUP_RESTORE -> ModalBottomSheet(
            onDismissRequest = { activeSheet = SettingsSheetType.NONE },
            containerColor = TerminalColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionHeader("LOCAL JSON BACKUP & RESTORE", "Storage Access Framework — 100% offline local file")
                Text(
                    "Saves all Room bet history, CLV records, sharp line-movement snapshots, chat sessions, and non-secret preferences to a portable .json file. Encrypted API keys stay safely on device.",
                    fontSize = 12.sp,
                    color = TerminalColors.TextSecondary
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                            exportBackupLauncher.launch("BetterPlaceBet_Backup_$stamp.json")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen)
                    ) {
                        Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export .JSON", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(16.dp), tint = TerminalColors.SharpCyan)
                        Spacer(Modifier.width(6.dp))
                        Text("Restore .JSON", color = TerminalColors.SharpCyan, fontSize = 12.sp)
                    }
                }
            }
        }
        SettingsSheetType.NONE -> Unit
    }
}

@Composable
private fun HubMenuRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TerminalColors.Surface)
            .border(0.8.dp, TerminalColors.Border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
            Column {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
                Text(subtitle, fontSize = 11.sp, color = TerminalColors.TextSecondary)
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TerminalColors.TextMuted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApiAndAiSettingsSheet(
    viewModel: WalletSettingsViewModel,
    onDismiss: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val uiState by viewModel.uiState.collectAsState()

    var oddsKeyInput by remember(settings.oddsApiKey) { mutableStateOf(settings.oddsApiKey) }
    var selectedAiEditor by remember { mutableStateOf(settings.activeChatProvider) }
    val currentProviderCfg = settings.providers[selectedAiEditor] ?: AiProviderSettings(selectedAiEditor)

    var aiKeyInput by remember(selectedAiEditor, currentProviderCfg.apiKey) { mutableStateOf(currentProviderCfg.apiKey) }
    var aiBaseUrlInput by remember(selectedAiEditor, currentProviderCfg.baseUrl) { mutableStateOf(currentProviderCfg.baseUrl) }
    var aiChatModelInput by remember(selectedAiEditor, currentProviderCfg.chatModel) { mutableStateOf(currentProviderCfg.chatModel) }
    var aiVisionModelInput by remember(selectedAiEditor, currentProviderCfg.visionModel) { mutableStateOf(currentProviderCfg.visionModel) }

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
            SectionHeader("THE ODDS API KEY", "AES-256 Encrypted · Free Tier 500 req/month")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = oddsKeyInput,
                    onValueChange = { oddsKeyInput = it },
                    label = { Text("The Odds API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { viewModel.updateOddsApiKey(oddsKeyInput) }) { Text("Save") }
            }

            HorizontalDivider(color = TerminalColors.Divider)
            SectionHeader("MULTI-PROVIDER AI ENGINE (BYOK)", "Switch Chat & Vision/OCR models seamlessly")

            Text("Active Chat Provider:", fontSize = 11.sp, color = TerminalColors.TextSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiProviderType.entries.forEach { p ->
                    FilterChip(
                        selected = settings.activeChatProvider == p,
                        onClick = {
                            selectedAiEditor = p
                            viewModel.updateActiveAiSelection(p, settings.activeVisionProvider, settings.useSeparateVisionProvider, settings.enableWebSearchGrounding)
                        },
                        label = { Text(p.displayName, fontSize = 11.sp) }
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Separate Vision / OCR Provider", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Use Gemini/GPT-4o for OCR even if chatting on DeepSeek/Groq", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                }
                Switch(
                    checked = settings.useSeparateVisionProvider,
                    onCheckedChange = {
                        viewModel.updateActiveAiSelection(settings.activeChatProvider, settings.activeVisionProvider, it, settings.enableWebSearchGrounding)
                    }
                )
            }

            if (settings.useSeparateVisionProvider) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProviderType.entries.filter { it.supportsVision }.forEach { p ->
                        FilterChip(
                            selected = settings.activeVisionProvider == p,
                            onClick = {
                                viewModel.updateActiveAiSelection(settings.activeChatProvider, p, true, settings.enableWebSearchGrounding)
                            },
                            label = { Text(p.displayName, fontSize = 11.sp) }
                        )
                    }
                }
            }

            HorizontalDivider(color = TerminalColors.Divider)
            Text("Edit Credentials for Provider:", fontSize = 11.sp, color = TerminalColors.SharpCyan, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiProviderType.entries.forEach { p ->
                    FilterChip(
                        selected = selectedAiEditor == p,
                        onClick = { selectedAiEditor = p },
                        label = { Text(p.displayName.substringBefore(" "), fontSize = 11.sp) }
                    )
                }
            }

            OutlinedTextField(
                value = aiKeyInput,
                onValueChange = { aiKeyInput = it },
                label = { Text("${selectedAiEditor.displayName} API Key") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = aiBaseUrlInput,
                onValueChange = { aiBaseUrlInput = it },
                label = { Text("Base URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = aiChatModelInput,
                    onValueChange = { aiChatModelInput = it },
                    label = { Text("Chat Model ID") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = aiVisionModelInput,
                    onValueChange = { aiVisionModelInput = it },
                    label = { Text("Vision/OCR Model") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            if (selectedAiEditor.suggestedModels.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    selectedAiEditor.suggestedModels.forEach { m ->
                        FilterChip(selected = aiChatModelInput == m, onClick = { aiChatModelInput = m }, label = { Text(m, fontSize = 10.sp) })
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.updateAiProviderConfig(
                            AiProviderSettings(selectedAiEditor, aiKeyInput, aiBaseUrlInput, aiChatModelInput, aiVisionModelInput)
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Lock, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Config", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        viewModel.updateAiProviderConfig(
                            AiProviderSettings(selectedAiEditor, aiKeyInput, aiBaseUrlInput, aiChatModelInput, aiVisionModelInput)
                        )
                        viewModel.testAiProvider(selectedAiEditor)
                    },
                    enabled = uiState.testingProvider == null,
                    modifier = Modifier.weight(1f)
                ) {
                    if (uiState.testingProvider == selectedAiEditor) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Test Connection", fontSize = 12.sp, color = TerminalColors.SharpCyan)
                    }
                }
            }

            uiState.providerTestResults[selectedAiEditor]?.let { res ->
                val ok = res.isSuccess
                TerminalBadge(
                    text = if (ok) "✓ ${res.getOrNull()}" else "✗ ${res.exceptionOrNull()?.message}",
                    textColor = if (ok) TerminalColors.EvGreen else TerminalColors.NegRed,
                    backgroundColor = if (ok) TerminalColors.EvGreenBg else TerminalColors.NegRedBg
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RiskAndTaxSettingsSheet(
    viewModel: WalletSettingsViewModel,
    onDismiss: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    var kellyInput by remember(settings.kellyMultiplier) { mutableStateOf(String.format(Locale.US, "%.2f", settings.kellyMultiplier)) }
    var maxCapInput by remember(settings.maxBetCapPercent) { mutableStateOf(String.format(Locale.US, "%.1f", settings.maxBetCapPercent)) }
    var portfolioCapInput by remember(settings.maxPortfolioExposurePercent) { mutableStateOf(String.format(Locale.US, "%.1f", settings.maxPortfolioExposurePercent)) }
    var dailyStopInput by remember(settings.dailyStopLossPercent) { mutableStateOf(String.format(Locale.US, "%.1f", settings.dailyStopLossPercent)) }
    var weeklyStopInput by remember(settings.weeklyStopLossPercent) { mutableStateOf(String.format(Locale.US, "%.1f", settings.weeklyStopLossPercent)) }
    var tiltEnabled by remember(settings.tiltGuardEnabled) { mutableStateOf(settings.tiltGuardEnabled) }
    var polySlippageInput by remember(settings.polymarketSlippagePercent) { mutableStateOf(String.format(Locale.US, "%.1f", settings.polymarketSlippagePercent)) }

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
            SectionHeader("QUANT RISK, DEVIG & HR TAX ENGINE", "Controls Fair Odds, Kelly Caps & Portfolio Exposure")

            Text("Default Devigging Method", fontSize = 11.sp, color = TerminalColors.TextSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DevigMethod.entries.forEach { method ->
                    FilterChip(
                        selected = settings.devigMethod == method,
                        onClick = {
                            viewModel.updateRiskAndMath(
                                devigMethod = method,
                                kellyMultiplier = settings.kellyMultiplier,
                                maxBetCapPercent = settings.maxBetCapPercent,
                                maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                                superSportMt = settings.superSportMtDefault,
                                superSportTax = settings.superSportTaxDefault,
                                favbetMt = settings.favbetMtDefault,
                                favbetTax = settings.favbetTaxDefault,
                                polymarketSlippage = settings.polymarketSlippagePercent
                            )
                        },
                        label = { Text(method.label, fontSize = 11.sp) }
                    )
                }
            }
            Text(settings.devigMethod.shortDescription, fontSize = 11.sp, color = TerminalColors.TextMuted)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = kellyInput,
                    onValueChange = { kellyInput = it },
                    label = { Text("Kelly Mult (0.25)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = maxCapInput,
                    onValueChange = { maxCapInput = it },
                    label = { Text("Max Bet Cap %") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = portfolioCapInput,
                    onValueChange = { portfolioCapInput = it },
                    label = { Text("Portfolio Exposure Cap %") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = polySlippageInput,
                    onValueChange = { polySlippageInput = it },
                    label = { Text("Polymarket Slippage %") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tilt Guard & Stop-Loss (0.5× Kelly Cool-Down)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.NegRed)
                    Text("Auto-halves Kelly stake if daily or weekly loss limit is breached", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                }
                Switch(checked = tiltEnabled, onCheckedChange = { tiltEnabled = it })
            }
            if (tiltEnabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dailyStopInput,
                        onValueChange = { dailyStopInput = it },
                        label = { Text("Daily Stop-Loss %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = weeklyStopInput,
                        onValueChange = { weeklyStopInput = it },
                        label = { Text("Weekly Stop-Loss %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("SuperSport Default: 5% MT / HR Tax", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = settings.superSportMtDefault, onCheckedChange = {
                        viewModel.updateRiskAndMath(
                            devigMethod = settings.devigMethod, kellyMultiplier = settings.kellyMultiplier,
                            maxBetCapPercent = settings.maxBetCapPercent, maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                            superSportMt = it, superSportTax = settings.superSportTaxDefault,
                            favbetMt = settings.favbetMtDefault, favbetTax = settings.favbetTaxDefault,
                            polymarketSlippage = settings.polymarketSlippagePercent
                        )
                    })
                    Switch(checked = settings.superSportTaxDefault, onCheckedChange = {
                        viewModel.updateRiskAndMath(
                            devigMethod = settings.devigMethod, kellyMultiplier = settings.kellyMultiplier,
                            maxBetCapPercent = settings.maxBetCapPercent, maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                            superSportMt = settings.superSportMtDefault, superSportTax = it,
                            favbetMt = settings.favbetMtDefault, favbetTax = settings.favbetTaxDefault,
                            polymarketSlippage = settings.polymarketSlippagePercent
                        )
                    })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Favbet Default: 5% MT / HR Tax", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = settings.favbetMtDefault, onCheckedChange = {
                        viewModel.updateRiskAndMath(
                            devigMethod = settings.devigMethod, kellyMultiplier = settings.kellyMultiplier,
                            maxBetCapPercent = settings.maxBetCapPercent, maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                            superSportMt = settings.superSportMtDefault, superSportTax = settings.superSportTaxDefault,
                            favbetMt = it, favbetTax = settings.favbetTaxDefault,
                            polymarketSlippage = settings.polymarketSlippagePercent
                        )
                    })
                    Switch(checked = settings.favbetTaxDefault, onCheckedChange = {
                        viewModel.updateRiskAndMath(
                            devigMethod = settings.devigMethod, kellyMultiplier = settings.kellyMultiplier,
                            maxBetCapPercent = settings.maxBetCapPercent, maxPortfolioExposurePercent = settings.maxPortfolioExposurePercent,
                            superSportMt = settings.superSportMtDefault, superSportTax = settings.superSportTaxDefault,
                            favbetMt = settings.favbetMtDefault, favbetTax = it,
                            polymarketSlippage = settings.polymarketSlippagePercent
                        )
                    })
                }
            }

            Button(
                onClick = {
                    val km = kellyInput.replace(",", ".").toDoubleOrNull() ?: settings.kellyMultiplier
                    val cap = maxCapInput.replace(",", ".").toDoubleOrNull() ?: settings.maxBetCapPercent
                    val pCap = portfolioCapInput.replace(",", ".").toDoubleOrNull() ?: settings.maxPortfolioExposurePercent
                    val dStop = dailyStopInput.replace(",", ".").toDoubleOrNull() ?: settings.dailyStopLossPercent
                    val wStop = weeklyStopInput.replace(",", ".").toDoubleOrNull() ?: settings.weeklyStopLossPercent
                    val slip = polySlippageInput.replace(",", ".").toDoubleOrNull() ?: settings.polymarketSlippagePercent
                    viewModel.updateRiskAndMath(
                        devigMethod = settings.devigMethod,
                        kellyMultiplier = km,
                        maxBetCapPercent = cap,
                        maxPortfolioExposurePercent = pCap,
                        tiltGuardEnabled = tiltEnabled,
                        dailyStopLossPercent = dStop,
                        weeklyStopLossPercent = wStop,
                        superSportMt = settings.superSportMtDefault,
                        superSportTax = settings.superSportTaxDefault,
                        favbetMt = settings.favbetMtDefault,
                        favbetTax = settings.favbetTaxDefault,
                        polymarketSlippage = slip
                    )
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen)
            ) { Text("Save Risk & Math Parameters", fontWeight = FontWeight.Bold) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackgroundAlertsSheet(
    viewModel: WalletSettingsViewModel,
    onDismiss: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = TerminalColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeader("WORKMANAGER +EV & ARB ALERTS", "Quota-guarded — polls 1 pinned sport only, pauses if quota < 15")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Enable Background Scanner", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Switch(
                    checked = settings.backgroundScanEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateBackgroundScanner(enabled, settings.backgroundScanIntervalMinutes, settings.backgroundScanSport, settings.backgroundScanMinEvPercent)
                    }
                )
            }
            Text("Pinned Sport:", fontSize = 11.sp, color = TerminalColors.TextSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SportType.entries.forEach { sp ->
                    FilterChip(
                        selected = settings.backgroundScanSport == sp,
                        onClick = { viewModel.updateBackgroundScanner(settings.backgroundScanEnabled, settings.backgroundScanIntervalMinutes, sp, settings.backgroundScanMinEvPercent) },
                        label = { Text(sp.displayName, fontSize = 11.sp) }
                    )
                }
            }
            Text("Check Interval:", fontSize = 11.sp, color = TerminalColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30, 60, 120, 240).forEach { mins ->
                    FilterChip(
                        selected = settings.backgroundScanIntervalMinutes == mins,
                        onClick = { viewModel.updateBackgroundScanner(settings.backgroundScanEnabled, mins, settings.backgroundScanSport, settings.backgroundScanMinEvPercent) },
                        label = { Text("${mins}m", fontSize = 11.sp) }
                    )
                }
            }
        }
    }
}

private fun launchExternalDeepLink(context: Context, primaryUri: String, fallbackUrl: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(primaryUri)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        runCatching {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }.onFailure {
            Toast.makeText(context, "Unable to open wallet/browser app.", Toast.LENGTH_SHORT).show()
        }
    }
}

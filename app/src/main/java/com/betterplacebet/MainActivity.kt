package com.betterplacebet

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.Web3WalletConnector
import com.betterplacebet.domain.math.TopPicksEngine
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.MarketFilter
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.ParlayLegInput
import com.betterplacebet.domain.model.SourceFilter
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.TimeHorizonFilter
import com.betterplacebet.ui.components.AzuroBetSlipBottomSheet
import com.betterplacebet.ui.components.AzuroFloatingDock
import com.betterplacebet.ui.components.CalculatorsDialog
import com.betterplacebet.ui.components.LiveMatchCenterSheet
import com.betterplacebet.ui.components.MatchDetailSheet
import com.betterplacebet.ui.components.SectionHeader
import com.betterplacebet.ui.components.TradeTicketBottomSheet
import com.betterplacebet.ui.components.TradeTicketPrefill
import com.betterplacebet.ui.components.VenueChip
import com.betterplacebet.ui.components.WalletConnectBottomSheet
import com.betterplacebet.ui.screens.assistant.AiAssistantScreen
import com.betterplacebet.ui.screens.assistant.AiAssistantViewModel
import com.betterplacebet.ui.screens.markets.MarketsScreen
import com.betterplacebet.ui.screens.scanner.ScannerViewModel
import com.betterplacebet.ui.screens.settings.WalletSettingsScreen
import com.betterplacebet.ui.screens.settings.WalletSettingsViewModel
import com.betterplacebet.ui.screens.signals.SignalsHomeScreen
import com.betterplacebet.ui.screens.tracker.BetTrackerScreen
import com.betterplacebet.ui.screens.tracker.BetTrackerViewModel
import com.betterplacebet.ui.theme.BetterPlaceBetTheme
import com.betterplacebet.ui.theme.TerminalColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.compose.koinViewModel
import java.util.Locale

class MainActivity : FragmentActivity() {

    private val prefs: SecurePreferencesManager by inject()
    private val walletConnector: Web3WalletConnector by inject()
    private val sharedSlipImageFlow = MutableStateFlow<Uri?>(null)
    private val isUnlockedState = mutableStateOf(true)
    private val biometricErrorState = mutableStateOf<String?>(null)

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        handleIncomingShareIntent(intent)

        val lockEnabled = prefs.settings.value.biometricLockEnabled
        val canAuth = BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS

        if (lockEnabled && canAuth) {
            isUnlockedState.value = false
            triggerBiometricPrompt()
        } else {
            isUnlockedState.value = true
        }

        setContent {
            BetterPlaceBetTheme {
                if (isUnlockedState.value) {
                    BetterPlaceBetRoot(
                        sharedSlipImageFlow = sharedSlipImageFlow,
                        onConsumedSharedSlip = { sharedSlipImageFlow.value = null }
                    )
                } else {
                    BiometricLockGate(
                        errorText = biometricErrorState.value,
                        onUnlockTap = { triggerBiometricPrompt() }
                    )
                }
            }
        }
    }

    private fun triggerBiometricPrompt() {
        biometricErrorState.value = null
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    isUnlockedState.value = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    biometricErrorState.value = errString.toString()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Otključaj BetterPlaceBet")
            .setSubtitle("Potvrdi otisak prsta ili PIN za pristup terminalu i ključevima")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_VIEW && intent.data?.scheme == "betterplacebet") {
            val callbackUri = intent.data ?: return
            lifecycleScope.launch {
                walletConnector.handleDeepLinkCallback(callbackUri)
            }
            return
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) {
                sharedSlipImageFlow.value = uri
            }
        }
    }
}

@Composable
private fun BiometricLockGate(
    errorText: String?,
    onUnlockTap: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalColors.Bg)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Fingerprint,
            contentDescription = "Biometrijska zaštita",
            tint = TerminalColors.EvGreen,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text("BetterPlaceBet je zaključan", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text("Biometrijska zaštita je aktivna za API ključeve, oklade i bankroll.", fontSize = 12.sp, color = TerminalColors.TextSecondary)
        if (!errorText.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(errorText, fontSize = 12.sp, color = TerminalColors.NegRed)
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onUnlockTap,
            colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF031910))
        ) {
            Text("Otključaj otiskom prsta", fontWeight = FontWeight.Bold)
        }
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BetterPlaceBetRoot(
    sharedSlipImageFlow: MutableStateFlow<Uri?>,
    onConsumedSharedSlip: () -> Unit
) {
    val scannerVm: ScannerViewModel = koinViewModel()
    val assistantVm: AiAssistantViewModel = koinViewModel()
    val trackerVm: BetTrackerViewModel = koinViewModel()
    val settingsVm: WalletSettingsViewModel = koinViewModel()

    val uiState by scannerVm.uiState.collectAsState()
    val settings by scannerVm.settings.collectAsState()
    val quota by scannerVm.quotaStatus.collectAsState()
    val wallet by scannerVm.walletBalances.collectAsState()
    val walletConn by scannerVm.walletConnection.collectAsState()
    val openExposureEur by scannerVm.openExposureEur.collectAsState()
    val tiltGuard by scannerVm.tiltGuardStatus.collectAsState()
    val allBets by scannerVm.allBets.collectAsState()
    val pendingBets by scannerVm.pendingBets.collectAsState()
    val dynamicLeagues by scannerVm.dynamicLeagues.collectAsState()
    val matches by scannerVm.cachedMatches.collectAsState()
    val liveScoreboard by scannerVm.liveScoreboard.collectAsState()
    val activeLiveTape by scannerVm.activeLiveTape.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showAiOverlay by rememberSaveable { mutableStateOf(false) }

    // Global shared modal sheets
    var activeTicket by remember { mutableStateOf<TradeTicketPrefill?>(null) }
    var showCalculators by remember { mutableStateOf(false) }
    var calcInitialTab by remember { mutableIntStateOf(0) }
    var calcInitialParlayLegs by remember { mutableStateOf<List<ParlayLegInput>?>(null) }
    var activeDetailCard by remember { mutableStateOf<Pair<MatchOddsCard, Int>?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showLeaguePickerSheet by remember { mutableStateOf(false) }
    var showWalletConnectSheet by remember { mutableStateOf(false) }
    var showAzuroSlipSheet by remember { mutableStateOf(false) }

    val sharedUri by sharedSlipImageFlow.collectAsState()
    LaunchedEffect(sharedUri) {
        sharedUri?.let { uri ->
            selectedTab = 0
            scannerVm.handleSharedSlipUri(uri)
            onConsumedSharedSlip()
        }
    }

    LaunchedEffect(uiState.pendingSharedImageUri) {
        uiState.pendingSharedImageUri?.let { uri ->
            activeTicket = TradeTicketPrefill(
                sport = uiState.selectedSport ?: SportType.FOOTBALL,
                defaultVenue = uiState.previewVenue,
                initialImageUri = uri
            )
            scannerVm.consumeSharedSlipUri()
        }
    }

    val nowMs = System.currentTimeMillis()
    val filteredMatches = remember(matches, uiState.timeHorizon, uiState.searchQuery, uiState.onlyEdgeSignals, uiState.onlyWatchlist) {
        val q = uiState.searchQuery.trim().lowercase()
        matches.filter { card ->
            val timeOk = when (uiState.timeHorizon) {
                TimeHorizonFilter.LIVE -> card.liveInfo?.isLive == true ||
                    (card.commenceTimeEpochMs <= nowMs && card.commenceTimeEpochMs >= nowMs - 3L * 3600 * 1000)
                TimeHorizonFilter.HOURS_24 -> card.commenceTimeEpochMs <= nowMs + 24L * 3600 * 1000
                TimeHorizonFilter.DAYS_3 -> card.commenceTimeEpochMs <= nowMs + 72L * 3600 * 1000
                TimeHorizonFilter.DAYS_7 -> card.commenceTimeEpochMs <= nowMs + 168L * 3600 * 1000
                TimeHorizonFilter.ALL -> true
            }
            val searchOk = q.isBlank() ||
                card.matchTitle.lowercase().contains(q) ||
                card.leagueName.lowercase().contains(q) ||
                card.sport.displayName.lowercase().contains(q) ||
                card.markets.any { m -> m.outcomes.any { it.name.lowercase().contains(q) } }
            val edgeOk = !uiState.onlyEdgeSignals || card.hasEdgeSignal
            val watchOk = !uiState.onlyWatchlist || card.isPinned
            timeOk && searchOk && edgeOk && watchOk
        }
    }

    val topPicksBundle = remember(
        filteredMatches,
        settings,
        wallet.totalBankrollEur,
        openExposureEur,
        tiltGuard.isCooldownActive,
        pendingBets,
        allBets
    ) {
        TopPicksEngine.buildRecommendations(
            matches = filteredMatches,
            settings = settings,
            bankrollEur = wallet.totalBankrollEur,
            openExposureEur = openExposureEur,
            tiltCooldownActive = tiltGuard.isCooldownActive,
            pendingBets = pendingBets,
            historicalBets = allBets,
            maxPlayNow = 4,
            maxWatchlist = 4
        )
    }

    val playNowCount = topPicksBundle.playNow.size
    val liveCount = remember(liveScoreboard) { liveScoreboard.count { it.isLive } }
    val slipCombinedOdds = uiState.azuroSlipQuote?.combinedOdds
        ?: uiState.azuroSlipLegs.fold(1.0) { acc, l -> acc * l.decimalOdds }

    val openAiForMatch: (String, String, String) -> Unit = { eventId, matchTitle, contextBlock ->
        assistantVm.openMatchContext(eventId, matchTitle, contextBlock)
        showAiOverlay = true
    }

    val tabs = listOf(
        NavTab("Početna", Icons.Default.Home),
        NavTab("Utakmice", Icons.AutoMirrored.Filled.ShowChart),
        NavTab("Oklade", Icons.AutoMirrored.Filled.ReceiptLong),
        NavTab("Profil", Icons.Default.AccountBalanceWallet)
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = TerminalColors.Bg,
            bottomBar = {
                Column(modifier = Modifier.background(TerminalColors.Bg)) {
                    // Globalni kompaktni Azuro Listić Dock — vidljiv samo kad je dodan ≥1 par
                    AnimatedVisibility(visible = uiState.azuroSlipLegs.isNotEmpty() && !showAiOverlay) {
                        AzuroFloatingDock(
                            legCount = uiState.azuroSlipLegs.size,
                            combinedOdds = slipCombinedOdds,
                            onOpenSlip = { showAzuroSlipSheet = true },
                            onClearSlip = scannerVm::clearAzuroSlip
                        )
                    }
                    HorizontalDivider(thickness = 0.6.dp, color = TerminalColors.Divider)
                    NavigationBar(
                        containerColor = TerminalColors.Surface,
                        contentColor = TerminalColors.TextPrimary,
                        tonalElevation = 0.dp
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val isSelected = selectedTab == index
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { selectedTab = index },
                                icon = {
                                    when {
                                        index == 0 && playNowCount > 0 -> {
                                            BadgedBox(
                                                badge = {
                                                    Badge(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF03170F)) {
                                                        Text("$playNowCount", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            ) {
                                                Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(22.dp))
                                            }
                                        }
                                        index == 1 && liveCount > 0 -> {
                                            BadgedBox(
                                                badge = {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .clip(CircleShape)
                                                            .background(TerminalColors.NegRed)
                                                    )
                                                }
                                            ) {
                                                Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(22.dp))
                                            }
                                        }
                                        else -> Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(22.dp))
                                    }
                                },
                                label = {
                                    Text(
                                        tab.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = TerminalColors.ChampagneGold,
                                    selectedTextColor = TerminalColors.ChampagneGold,
                                    indicatorColor = TerminalColors.ChampagneGoldBg,
                                    unselectedIconColor = TerminalColors.TextMuted,
                                    unselectedTextColor = TerminalColors.TextMuted
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Crossfade(targetState = selectedTab.coerceIn(0, 3), animationSpec = tween(160), label = "tabTransition") { tabIdx ->
                    when (tabIdx) {
                        0 -> SignalsHomeScreen(
                            viewModel = scannerVm,
                            topPicksBundle = topPicksBundle,
                            hasCachedMatches = matches.isNotEmpty(),
                            onOpenTradeTicket = { activeTicket = it },
                            onOpenCalculators = { tab, legs ->
                                calcInitialTab = tab
                                calcInitialParlayLegs = legs
                                showCalculators = true
                            },
                            onOpenAiStandalone = { showAiOverlay = true },
                            onOpenAzuroSlip = { showAzuroSlipSheet = true },
                            onOpenMatchDetail = { card, initialTab -> activeDetailCard = card to initialTab },
                            onNavigateToMarkets = { selectedTab = 1 }
                        )
                        1 -> MarketsScreen(
                            viewModel = scannerVm,
                            filteredMatches = filteredMatches,
                            onOpenLeaguePicker = { showLeaguePickerSheet = true },
                            onOpenFilters = { showFilterSheet = true },
                            onOpenTradeTicket = { activeTicket = it },
                            onOpenMatchDetail = { card, initialTab -> activeDetailCard = card to initialTab },
                            onOpenWalletConnect = { showWalletConnectSheet = true }
                        )
                        2 -> BetTrackerScreen(
                            viewModel = trackerVm,
                            onOpenAiStandalone = { showAiOverlay = true }
                        )
                        3 -> WalletSettingsScreen(
                            viewModel = settingsVm,
                            onOpenCalculators = {
                                calcInitialTab = 0
                                calcInitialParlayLegs = null
                                showCalculators = true
                            }
                        )
                    }
                }
            }
        }

        // Globalni AI Analitičar Full-Screen Overlay (čuva scroll poziciju na svim tabovima!)
        AnimatedVisibility(
            visible = showAiOverlay,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(tween(180)),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(tween(150))
        ) {
            BackHandler(enabled = showAiOverlay) {
                showAiOverlay = false
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(TerminalColors.Bg)
            ) {
                AiAssistantScreen(
                    viewModel = assistantVm,
                    onBack = { showAiOverlay = false }
                )
            }
        }
    }

    // === GLOBALNI DIJALOZI I MODAL SHEETOVI ===

    if (uiState.showAllSportsQuotaConfirm) {
        AlertDialog(
            onDismissRequest = scannerVm::dismissAllSportsQuotaDialog,
            containerColor = TerminalColors.Surface,
            title = { Text("Svi sportovi · Quota Guard", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Odabrao si 'Svi sportovi'. Osvježavanje svih 5 sportova na The Odds API troši 5 zahtjeva iz mjesečne kvote (preostalo: ${quota.remaining ?: "?"}/500). Besplatni izvori (ESPN Live, Polymarket i Azuro) troše 0 zahtjeva.",
                    fontSize = 12.sp,
                    color = TerminalColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { scannerVm.refreshCurrentView(allSportsMode = "ALL_5") },
                    colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF031910))
                ) {
                    Text("Osvježi svih 5 (5 req)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { scannerVm.refreshCurrentView(allSportsMode = "FREE_ONLY") }) {
                        Text("Samo besplatno (0 req)", fontSize = 11.sp, color = TerminalColors.SharpCyan)
                    }
                    TextButton(onClick = scannerVm::dismissAllSportsQuotaDialog) {
                        Text("Odustani", fontSize = 11.sp, color = TerminalColors.TextMuted)
                    }
                }
            }
        )
    }

    if (showLeaguePickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLeaguePickerSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = TerminalColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeader("ODABERI SPORT I LIGU", "Odaberi 'Svi sportovi' za kombinirani pregled ili jednu ligu radi štednje kvote")

                FilterChip(
                    selected = uiState.selectedSport == null,
                    onClick = {
                        scannerVm.selectSport(null)
                        showLeaguePickerSheet = false
                    },
                    label = {
                        Text("🌐 Svi sportovi (Nogomet · NBA · NHL · NFL · Tenis)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                )

                SportType.entries.forEach { sport ->
                    val sportLeagues = dynamicLeagues[sport] ?: sport.leagues
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(sport.displayName.uppercase(Locale.US), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            sportLeagues.forEach { lg ->
                                val isSel = uiState.selectedSport == sport &&
                                    settings.activeLeagueKeyFor(sport) == lg.apiKey &&
                                    uiState.sourceFilter != SourceFilter.POLYMARKET
                                FilterChip(
                                    selected = isSel,
                                    onClick = {
                                        if (uiState.sourceFilter == SourceFilter.POLYMARKET) scannerVm.selectSourceFilter(SourceFilter.ALL)
                                        scannerVm.selectSport(sport)
                                        scannerVm.selectLeagueForSport(sport, lg.apiKey)
                                        showLeaguePickerSheet = false
                                    },
                                    label = { Text(lg.displayName, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = TerminalColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeader("FILTERI, DEVIG I KLADIONICE", "Trenutni preračun iz lokalne baze (0 API poziva)")

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Samo +EV / Steam / ARB signali", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Sakrij efikasna tržišta bez detektirane vrijednosti", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    }
                    Switch(checked = uiState.onlyEdgeSignals, onCheckedChange = { scannerVm.toggleOnlyEdgeSignals() })
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Samo praćene utakmice (Watchlist ★)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Prikaži isključivo utakmice označene zvjezdicom", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    }
                    Switch(checked = uiState.onlyWatchlist, onCheckedChange = { scannerVm.toggleOnlyWatchlist() })
                }

                Text("Vremenski raspon (Time Horizon)", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TimeHorizonFilter.entries.forEach { th ->
                        FilterChip(
                            selected = uiState.timeHorizon == th,
                            onClick = { scannerVm.selectTimeHorizon(th) },
                            label = { Text(th.label, fontSize = 11.sp) }
                        )
                    }
                }

                Text("Vrsta tržišta", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MarketFilter.entries.forEach { mf ->
                        FilterChip(selected = uiState.marketFilter == mf, onClick = { scannerVm.selectMarketFilter(mf) }, label = { Text(mf.label, fontSize = 11.sp) })
                    }
                }

                Text("Devig metoda (No-Vig)", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DevigMethod.entries.forEach { m ->
                        FilterChip(selected = settings.devigMethod == m, onClick = { scannerVm.setDevigMethod(m) }, label = { Text(m.label, fontSize = 11.sp) })
                    }
                }

                Text("Prag isplativosti za prikaz na karticama", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BookmakerVenue.entries.forEach { venue ->
                        VenueChip(venue = venue, selected = uiState.previewVenue == venue, onClick = { scannerVm.selectPreviewVenue(venue) })
                    }
                }

                Text("Moje kladionice (za PLAY NOW preporuke)", fontSize = 11.sp, color = TerminalColors.TextSecondary)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BookmakerVenue.entries.forEach { venue ->
                        FilterChip(
                            selected = venue in settings.enabledVenues,
                            onClick = { scannerVm.toggleEnabledVenue(venue) },
                            label = { Text(venue.displayName, fontSize = 11.sp) }
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Uključi EU Soft kladionice (Odds API)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Prikazuje +EV s EU knjiga (Bet365, Unibet, Marathon...)", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    }
                    Switch(checked = settings.includeEuOddsApiSoftBooks, onCheckedChange = scannerVm::toggleEuOddsApiSoftBooks)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Polymarket sve kategorije", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Uključi politiku, kripto i futures uz sport", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                    }
                    Switch(checked = uiState.includeAllPolymarketCategories, onCheckedChange = scannerVm::toggleAllPolymarketCategories)
                }
            }
        }
    }

    if (showWalletConnectSheet) {
        WalletConnectBottomSheet(
            connectionState = walletConn,
            walletBalances = wallet,
            azuroFrontendUrl = settings.azuroFrontendUrl,
            onBuildPhantomConnectUrl = scannerVm::buildPhantomConnectUrl,
            onConnectMetaMaskAddress = scannerVm::connectMetaMaskAddress,
            onConnectPhantomManual = scannerVm::connectPhantomAddressManual,
            onDisconnectMetaMask = scannerVm::disconnectMetaMask,
            onDisconnectPhantom = scannerVm::disconnectPhantom,
            onDismiss = { showWalletConnectSheet = false }
        )
    }

    if (showAzuroSlipSheet) {
        AzuroBetSlipBottomSheet(
            legs = uiState.azuroSlipLegs,
            quote = uiState.azuroSlipQuote,
            isQuoting = uiState.isQuotingAzuroSlip,
            walletConnection = walletConn,
            walletBalances = wallet,
            azuroFrontendUrl = settings.azuroFrontendUrl,
            onRemoveLeg = scannerVm::removeAzuroSlipLeg,
            onClearSlip = scannerVm::clearAzuroSlip,
            onOpenWalletConnect = {
                showAzuroSlipSheet = false
                showWalletConnectSheet = true
            },
            onLogSlipToTracker = scannerVm::logAzuroSlipToTracker,
            onDismiss = { showAzuroSlipSheet = false }
        )
    }

    activeTicket?.let { prefill ->
        TradeTicketBottomSheet(
            prefill = prefill,
            settings = settings,
            totalBankrollEur = wallet.totalBankrollEur,
            currentOpenExposureEur = openExposureEur,
            tiltGuardStatus = tiltGuard,
            isScanningOcr = uiState.isScanningOcr,
            ocrResult = uiState.ocrResult,
            ocrError = uiState.ocrError,
            onScanImageUri = scannerVm::scanBetSlipUri,
            onClearOcr = scannerVm::clearOcrState,
            onOpenBatchParlay = { legs ->
                calcInitialTab = 2
                calcInitialParlayLegs = legs
                showCalculators = true
            },
            onLogBet = { matchName, sport, market, sel, venue, stake, rawOdds, mt, tax, fairOdds, ev, splitCount ->
                scannerVm.logBetFromScanner(matchName, sport, market, sel, venue, stake, rawOdds, mt, tax, fairOdds, ev, splitCount)
            },
            onDismiss = { activeTicket = null }
        )
    }

    uiState.activeLiveCenterCard?.let { card ->
        LiveMatchCenterSheet(
            card = card,
            liveInfo = uiState.activeLiveCenterDetail ?: card.liveInfo,
            tapePoints = activeLiveTape,
            isLoading = uiState.isLoadingLiveCenter,
            onRefreshLive = scannerVm::refreshOpenLiveCenter,
            onDismiss = scannerVm::closeLiveMatchCenter
        )
    }

    activeDetailCard?.let { (card, initialTab) ->
        MatchDetailSheet(
            card = card,
            liveInfo = card.liveInfo,
            previewVenue = uiState.previewVenue,
            settings = settings,
            initialTab = initialTab,
            onTogglePin = { scannerVm.toggleWatchlistPin(card) },
            onSelectOutcome = { marketLabel, sel, fairOdds, suggestedOdds, conf ->
                activeDetailCard = null
                activeTicket = TradeTicketPrefill(
                    matchName = card.matchTitle,
                    sport = card.sport,
                    market = marketLabel,
                    selection = sel,
                    sharpFairOdds = fairOdds,
                    suggestedOfferedOdds = suggestedOdds,
                    defaultVenue = uiState.previewVenue,
                    consensusConfidence = conf
                )
            },
            onLoadProps = {
                activeDetailCard = null
                scannerVm.fetchPlayerPropsForMatch(card)
            },
            onOpenFullLiveCenter = {
                activeDetailCard = null
                scannerVm.openLiveMatchCenter(card)
            },
            onOpenAi = {
                activeDetailCard = null
                openAiForMatch(card.eventId, card.matchTitle, scannerVm.buildMatchContextForAi(card))
            },
            onDismiss = { activeDetailCard = null }
        )
    }

    if (showCalculators) {
        CalculatorsDialog(
            settings = settings,
            initialTab = calcInitialTab,
            initialParlayLegs = calcInitialParlayLegs,
            onDismiss = { showCalculators = false }
        )
    }
}

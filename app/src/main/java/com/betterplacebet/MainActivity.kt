package com.betterplacebet

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.Web3WalletConnector
import kotlinx.coroutines.launch
import com.betterplacebet.ui.screens.assistant.AiAssistantScreen
import com.betterplacebet.ui.screens.assistant.AiAssistantViewModel
import com.betterplacebet.ui.screens.scanner.ScannerScreen
import com.betterplacebet.ui.screens.scanner.ScannerViewModel
import com.betterplacebet.ui.screens.settings.WalletSettingsScreen
import com.betterplacebet.ui.screens.settings.WalletSettingsViewModel
import com.betterplacebet.ui.screens.tracker.BetTrackerScreen
import com.betterplacebet.ui.screens.tracker.BetTrackerViewModel
import com.betterplacebet.ui.theme.BetterPlaceBetTheme
import com.betterplacebet.ui.theme.TerminalColors
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.android.ext.android.inject
import org.koin.androidx.compose.koinViewModel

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
            .setTitle("Unlock BetterPlaceBet")
            .setSubtitle("Verify fingerprint or device credential to access your terminal & keys")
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
        // Handle Phantom mobile deep-link connect callback (betterplacebet://phantom-connect?...)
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
            contentDescription = "Biometric Lock",
            tint = TerminalColors.EvGreen,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text("BetterPlaceBet Locked", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text("Biometric protection active for API keys, bets & bankroll.", fontSize = 12.sp, color = TerminalColors.TextSecondary)
        if (!errorText.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(errorText, fontSize = 12.sp, color = TerminalColors.NegRed)
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onUnlockTap,
            colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen)
        ) {
            Text("Unlock with Fingerprint", fontWeight = FontWeight.Bold)
        }
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
private fun BetterPlaceBetRoot(
    sharedSlipImageFlow: MutableStateFlow<Uri?>,
    onConsumedSharedSlip: () -> Unit
) {
    val scannerVm: ScannerViewModel = koinViewModel()
    val assistantVm: AiAssistantViewModel = koinViewModel()
    val trackerVm: BetTrackerViewModel = koinViewModel()
    val settingsVm: WalletSettingsViewModel = koinViewModel()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val sharedUri by sharedSlipImageFlow.collectAsState()

    LaunchedEffect(sharedUri) {
        sharedUri?.let { uri ->
            selectedTab = 0
            scannerVm.handleSharedSlipUri(uri)
            onConsumedSharedSlip()
        }
    }

    val tabs = listOf(
        NavTab("Scanner", Icons.AutoMirrored.Filled.ShowChart),
        NavTab("AI Analyst", Icons.Default.AutoAwesome),
        NavTab("Tracker", Icons.AutoMirrored.Filled.ReceiptLong),
        NavTab("Wallet", Icons.Default.AccountBalanceWallet)
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = TerminalColors.Bg,
        bottomBar = {
            Column {
                HorizontalDivider(thickness = 0.6.dp, color = TerminalColors.Divider)
                NavigationBar(
                    containerColor = TerminalColors.Surface,
                    contentColor = TerminalColors.TextPrimary,
                    tonalElevation = 0.dp
                ) {
                    tabs.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(21.dp)) },
                            label = { Text(tab.label, fontSize = 10.sp, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = TerminalColors.EvGreen,
                                selectedTextColor = TerminalColors.EvGreen,
                                indicatorColor = TerminalColors.EvGreenBg,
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
            Crossfade(targetState = selectedTab, animationSpec = tween(180), label = "tabTransition") { tabIdx ->
                when (tabIdx) {
                    0 -> ScannerScreen(
                        viewModel = scannerVm,
                        onOpenAiForMatch = { eventId, matchTitle, contextBlock ->
                            assistantVm.openMatchContext(eventId, matchTitle, contextBlock)
                            selectedTab = 1
                        }
                    )
                    1 -> AiAssistantScreen(viewModel = assistantVm)
                    2 -> BetTrackerScreen(viewModel = trackerVm)
                    3 -> WalletSettingsScreen(viewModel = settingsVm)
                }
            }
        }
    }
}

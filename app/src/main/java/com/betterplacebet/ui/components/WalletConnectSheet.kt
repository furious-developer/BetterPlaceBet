package com.betterplacebet.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.data.remote.AzuroService
import com.betterplacebet.data.remote.WalletConnectionState
import com.betterplacebet.domain.model.WalletBalances
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletConnectBottomSheet(
    connectionState: WalletConnectionState,
    walletBalances: WalletBalances,
    azuroFrontendUrl: String,
    onBuildPhantomConnectUrl: () -> String,
    onConnectMetaMaskAddress: (String) -> Unit,
    onConnectPhantomManual: (String) -> Unit,
    onDisconnectMetaMask: () -> Unit,
    onDisconnectPhantom: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var mmInput by remember(connectionState.metaMaskAddress) { mutableStateOf(connectionState.metaMaskAddress) }
    var phInput by remember(connectionState.phantomAddress) { mutableStateOf(connectionState.phantomAddress) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader(
                title = "CONNECT WEB3 WALLET",
                subtitle = "MetaMask (Polygon USDT / Azuro) & Phantom (Solana / Multi-Chain)"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(TerminalColors.EvGreenBg)
                    .border(0.75.dp, TerminalColors.EvGreen.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                    .padding(9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(Icons.Default.Security, null, tint = TerminalColors.EvGreen, modifier = Modifier.size(16.dp))
                Text(
                    "Non-custodial: privatni ključevi i seed fraze su blokirani. Svako potpisivanje oklade ostaje u MetaMask/Phantom aplikaciji.",
                    fontSize = 11.sp,
                    color = TerminalColors.TextPrimary
                )
            }

            // 1. METAMASK (POLYGON USDT FOR AZURO & POLYMARKET)
            TerminalCard(
                containerColor = TerminalColors.SurfaceElevated,
                borderColor = if (connectionState.metaMaskConnected) TerminalColors.EvGreen.copy(alpha = 0.7f) else TerminalColors.MarginalAmber.copy(alpha = 0.5f)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            if (connectionState.metaMaskConnected) Icons.Default.CheckCircle else Icons.Default.AccountBalanceWallet,
                            null,
                            tint = if (connectionState.metaMaskConnected) TerminalColors.EvGreen else TerminalColors.MarginalAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text("MetaMask (Polygon)", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.TextPrimary)
                            Text("Azuro USDT · Polymarket USDC · POL", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                        }
                    }
                    TerminalBadge(
                        text = if (connectionState.metaMaskConnected) "CONNECTED" else "DISCONNECTED",
                        textColor = if (connectionState.metaMaskConnected) TerminalColors.EvGreenBright else TerminalColors.MarginalAmber,
                        backgroundColor = if (connectionState.metaMaskConnected) TerminalColors.EvGreenBg else TerminalColors.MarginalAmberBg
                    )
                }

                if (connectionState.metaMaskConnected) {
                    Spacer(Modifier.height(6.dp))
                    TabularText(
                        text = "USDT: $${String.format(Locale.US, "%.2f", walletBalances.polygonUsdt)} · USDC: $${String.format(Locale.US, "%.2f", walletBalances.polygonUsdc)} · POL: ${String.format(Locale.US, "%.2f", walletBalances.polygonPol)}",
                        fontSize = 11.sp,
                        color = TerminalColors.SharpCyan
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            val mmUrl = AzuroService.buildMetaMaskAzuroUrl(azuroFrontendUrl)
                            launchUriSafely(context, "metamask://", mmUrl)
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(13.dp), tint = TerminalColors.MarginalAmber)
                        Spacer(Modifier.width(4.dp))
                        Text("Otvori MetaMask", fontSize = 11.sp, color = TerminalColors.MarginalAmber)
                    }
                    OutlinedButton(
                        onClick = {
                            val clip = readClipboardText(context)
                            if (clip.startsWith("0x") && clip.length == 42) {
                                mmInput = clip
                                onConnectMetaMaskAddress(clip)
                            } else {
                                Toast.makeText(context, "Kopiraj svoju 0x adresu u MetaMasku pa klikni ovdje.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, null, modifier = Modifier.size(13.dp), tint = TerminalColors.EvGreen)
                        Spacer(Modifier.width(4.dp))
                        Text("1-Tap Paste 0x", fontSize = 11.sp, color = TerminalColors.EvGreen)
                    }
                }

                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = mmInput,
                    onValueChange = { mmInput = it },
                    label = { Text("MetaMask Public Polygon Address (0x...)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onConnectMetaMaskAddress(mmInput) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.EvGreen, contentColor = Color(0xFF031910))
                    ) {
                        Text(if (connectionState.metaMaskConnected) "Sync MetaMask" else "Connect MetaMask", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    if (connectionState.metaMaskConnected) {
                        OutlinedButton(onClick = onDisconnectMetaMask) {
                            Icon(Icons.Default.LinkOff, null, modifier = Modifier.size(14.dp), tint = TerminalColors.NegRed)
                        }
                    }
                }
            }

            // 2. PHANTOM WALLET (NATIVE ENCRYPTED DEEP-LINK HANDSHAKE)
            TerminalCard(
                containerColor = TerminalColors.SurfaceElevated,
                borderColor = if (connectionState.phantomConnected) TerminalColors.EvGreen.copy(alpha = 0.7f) else TerminalColors.SteamPurple.copy(alpha = 0.55f)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            if (connectionState.phantomConnected) Icons.Default.CheckCircle else Icons.Default.AccountBalanceWallet,
                            null,
                            tint = if (connectionState.phantomConnected) TerminalColors.EvGreen else TerminalColors.SteamPurple,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text("Phantom Wallet", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.TextPrimary)
                            Text("Solana + Multi-Chain Azuro dApp Browser", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                        }
                    }
                    TerminalBadge(
                        text = if (connectionState.phantomConnected) "CONNECTED" else "DISCONNECTED",
                        textColor = if (connectionState.phantomConnected) TerminalColors.EvGreenBright else TerminalColors.SteamPurple,
                        backgroundColor = if (connectionState.phantomConnected) TerminalColors.EvGreenBg else TerminalColors.SteamPurpleBg
                    )
                }

                if (connectionState.phantomConnected) {
                    Spacer(Modifier.height(6.dp))
                    TabularText(
                        text = "SOL: ${String.format(Locale.US, "%.3f", walletBalances.solanaSol)} · USDC: $${String.format(Locale.US, "%.2f", walletBalances.solanaUsdc)}",
                        fontSize = 11.sp,
                        color = TerminalColors.SharpCyan
                    )
                }

                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val connectUrl = onBuildPhantomConnectUrl()
                        launchUriSafely(context, connectUrl, "https://phantom.app/")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = TerminalColors.SteamPurple, contentColor = Color.White)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Connect Phantom App (Auto Handshake)", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text(
                    "Otvara Phantom aplikaciju i automatski vraća tvoj javni ključ u BetterPlaceBet (X25519 enkripcija).",
                    fontSize = 10.sp,
                    color = TerminalColors.TextMuted
                )

                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = phInput,
                    onValueChange = { phInput = it },
                    label = { Text("Ili ručno zalijepi javnu Solana adresu", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onConnectPhantomManual(phInput) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Spremi Phantom adresu", fontSize = 11.sp, color = TerminalColors.SharpCyan)
                    }
                    if (connectionState.phantomConnected) {
                        OutlinedButton(onClick = onDisconnectPhantom) {
                            Icon(Icons.Default.LinkOff, null, modifier = Modifier.size(14.dp), tint = TerminalColors.NegRed)
                        }
                    }
                }
            }
        }
    }
}

private fun readClipboardText(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = cm.primaryClip ?: return ""
    if (clip.itemCount == 0) return ""
    return clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
}

private fun launchUriSafely(context: Context, primary: String, fallback: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(primary)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallback)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Instaliraj MetaMask ili Phantom na uređaju.", Toast.LENGTH_SHORT).show()
        }
    }
}

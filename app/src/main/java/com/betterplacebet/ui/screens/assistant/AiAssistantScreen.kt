package com.betterplacebet.ui.screens.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.ChatMessage
import com.betterplacebet.ui.components.TerminalBadge
import com.betterplacebet.ui.components.TerminalBanner
import com.betterplacebet.ui.components.TerminalCard
import com.betterplacebet.ui.theme.TerminalColors

@Composable
fun AiAssistantScreen(
    viewModel: AiAssistantViewModel,
    onBack: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val messages by viewModel.messages.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var showProviderSwitcher by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val activeProvider = settings.activeChatProvider
    val activeModel = settings.providers[activeProvider]?.chatModel?.ifBlank { activeProvider.defaultChatModel }
        ?: activeProvider.defaultChatModel
    val liveSearchActive = settings.enableWebSearchGrounding && (
        activeProvider == AiProviderType.GEMINI ||
            (activeProvider == AiProviderType.OPENAI && activeModel.contains("search", ignoreCase = true))
        )

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalColors.Bg)
    ) {
        // Top Bar with Optional Back Button (Overlay Mode) & Quick Provider/Model Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TerminalColors.Surface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Natrag", tint = TerminalColors.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("AI ANALITIČAR", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = TerminalColors.SharpCyan)
                    Text("Vrijednost (+EV) vs. efikasnost tržišta", fontSize = 10.sp, color = TerminalColors.TextSecondary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = TerminalColors.SurfaceElevated,
                    border = BorderStroke(1.dp, TerminalColors.SharpCyan.copy(alpha = 0.6f)),
                    modifier = Modifier.clickable { showProviderSwitcher = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.SwapHoriz, null, modifier = Modifier.size(14.dp), tint = TerminalColors.SharpCyan)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${activeProvider.displayName.substringBefore(" ")} · $activeModel",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = TerminalColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = viewModel::clearCurrentSession, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Clear Chat", tint = TerminalColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider(color = TerminalColors.Divider)

        // Web Search Grounding Status Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (liveSearchActive) TerminalColors.EvGreenBg else TerminalColors.MarginalAmberBg)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (liveSearchActive) Icons.Default.Public else Icons.Default.Warning,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (liveSearchActive) TerminalColors.EvGreen else TerminalColors.MarginalAmber
            )
            Text(
                text = if (liveSearchActive) {
                    "Live Web pretraga AKTIVNA — ozljede i sastavi se provjeravaju uživo."
                } else {
                    "Live Web pretraga ISKLJUČENA na ${activeProvider.displayName} — ozljede nisu provjerene uživo."
                },
                fontSize = 11.sp,
                color = if (liveSearchActive) TerminalColors.EvGreen else TerminalColors.MarginalAmber
            )
        }

        // Pre-loaded Match Context Chip
        uiState.matchContextTitle?.let { title ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TerminalColors.SurfaceElevated)
                    .border(1.dp, TerminalColors.EvGreen.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text("UČITAN KONTEKST UTAKMICE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TerminalColors.EvGreen)
                    Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TerminalColors.TextPrimary)
                }
                IconButton(onClick = viewModel::switchToStandalone, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Zatvori kontekst", tint = TerminalColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        uiState.errorMessage?.let { err ->
            TerminalBanner(err, isError = true, onDismiss = viewModel::dismissError, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }

        // Structured Chat Stream
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    TerminalCard(containerColor = TerminalColors.SurfaceElevated) {
                        Text("DVOSTRANI KVANTITATIVNI PROTOKOL", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Svaka analiza utakmice razdvaja argumente u dvije kartice: Smaragdna (Zašto vrijednost postoji) vs. Jantarna/Crvena (Ključni rizici i efikasnost linije). Bez slijepog pogađanja.",
                            fontSize = 12.sp,
                            color = TerminalColors.TextSecondary
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { msg ->
                StructuredChatBubble(msg)
            }
            if (uiState.isSending) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TerminalColors.EvGreen)
                        Text("Analiziram tržište (${activeProvider.displayName})...", fontSize = 12.sp, color = TerminalColors.TextSecondary)
                    }
                }
            }
        }

        // Quick Prompt Chips
        val quickPrompts = if (uiState.matchContextTitle != null) {
            listOf(
                "Analiziraj vrijednost vs. efikasnost ove utakmice",
                "Provjeri svježe ozljede, umor i početne sastave",
                "Objasni kretanje sharp kvota i razliku na Polymarketu/Azuru",
                "Isplati li se odigrati na SuperSport/Favbet nakon HR poreza?"
            )
        } else {
            listOf(
                "Objasni razliku između Shin i Power deviga",
                "Minimalna kvota za +EV na SuperSportu uz 5% MT i 10% poreza",
                "Kada podijeliti listić ispod €1.500 dobitka zbog poreza?"
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickPrompts.forEach { prompt ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(TerminalColors.SurfaceElevated)
                        .border(0.8.dp, TerminalColors.Border, RoundedCornerShape(16.dp))
                        .clickable { viewModel.sendMessage(prompt) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(prompt, fontSize = 11.sp, color = TerminalColors.TextPrimary)
                }
            }
        }

        // Message Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TerminalColors.Surface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask about pricing edge, injuries, or steam...", fontSize = 12.sp) },
                modifier = Modifier.weight(1f),
                maxLines = 3
            )
            IconButton(
                onClick = {
                    val toSend = inputText
                    inputText = ""
                    viewModel.sendMessage(toSend)
                },
                enabled = inputText.isNotBlank() && !uiState.isSending
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (inputText.isNotBlank() && !uiState.isSending) TerminalColors.EvGreen else TerminalColors.TextMuted
                )
            }
        }
    }

    if (showProviderSwitcher) {
        AlertDialog(
            onDismissRequest = { showProviderSwitcher = false },
            containerColor = TerminalColors.Surface,
            title = { Text("Switch Active AI Provider", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Live Web Search Grounding", fontSize = 12.sp, color = TerminalColors.TextPrimary)
                        Switch(checked = settings.enableWebSearchGrounding, onCheckedChange = viewModel::toggleWebSearch)
                    }
                    HorizontalDivider(color = TerminalColors.Divider)
                    AiProviderType.entries.forEach { provider ->
                        val cfg = settings.providers[provider]
                        val hasKey = !cfg?.apiKey.isNullOrBlank() || provider == AiProviderType.CUSTOM
                        val selected = provider == activeProvider
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) TerminalColors.SharpCyanBg else TerminalColors.SurfaceElevated)
                                .border(1.dp, if (selected) TerminalColors.SharpCyan else TerminalColors.Border, RoundedCornerShape(8.dp))
                                .clickable {
                                    viewModel.quickSwitchProvider(provider)
                                    showProviderSwitcher = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(provider.displayName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextPrimary)
                                Text(cfg?.chatModel?.ifBlank { provider.defaultChatModel } ?: provider.defaultChatModel, fontSize = 10.sp, color = TerminalColors.TextSecondary)
                            }
                            TerminalBadge(
                                text = if (hasKey) "READY" else "NO KEY",
                                textColor = if (hasKey) TerminalColors.EvGreen else TerminalColors.MarginalAmber,
                                backgroundColor = if (hasKey) TerminalColors.EvGreenBg else TerminalColors.MarginalAmberBg
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProviderSwitcher = false }) { Text("Close") }
            }
        )
    }
}

private data class ParsedQuantReply(
    val preamble: String,
    val valueSection: String?,
    val riskSection: String?,
    val sources: List<String>
)

private fun parseStructuredQuantReply(raw: String): ParsedQuantReply {
    val sourcesMarker = "**Live Grounding Sources:**"
    val (mainBody, sourcesBlock) = if (raw.contains(sourcesMarker)) {
        raw.substringBefore(sourcesMarker).trim().removeSuffix("---").trim() to
            raw.substringAfter(sourcesMarker).trim()
    } else {
        raw to ""
    }
    val sources = sourcesBlock.lines()
        .map { it.trim().removePrefix("•").removePrefix("-").trim() }
        .filter { it.isNotBlank() }

    val valueRegex = Regex("(?i)(?:^|\\n)#*\\s*\\**why value might exist\\**:?\\s*\\n?")
    val riskRegex = Regex("(?i)(?:^|\\n)#*\\s*\\**key risks[^\\n]*\\**:?\\s*\\n?")

    val valMatch = valueRegex.find(mainBody)
    val riskMatch = riskRegex.find(mainBody)

    if (valMatch == null || riskMatch == null || riskMatch.range.first <= valMatch.range.last) {
        return ParsedQuantReply(mainBody, null, null, sources)
    }

    val preamble = mainBody.substring(0, valMatch.range.first).trim()
    val valueText = mainBody.substring(valMatch.range.last + 1, riskMatch.range.first).trim()
    val riskText = mainBody.substring(riskMatch.range.last + 1).trim()
    return ParsedQuantReply(preamble, valueText, riskText, sources)
}

@Composable
private fun StructuredChatBubble(message: ChatMessage) {
    val isUser = message.role == "user"
    if (isUser) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.86f),
                shape = RoundedCornerShape(12.dp),
                color = TerminalColors.SurfaceHighlight,
                border = BorderStroke(0.8.dp, TerminalColors.SharpCyan.copy(alpha = 0.5f))
            ) {
                Text(
                    text = message.content,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = TerminalColors.TextPrimary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        return
    }

    val parsed = remember(message.content) { parseStructuredQuantReply(message.content) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (message.providerLabel.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(message.providerLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                if (message.webSearchUsed) {
                    TerminalBadge("LIVE WEB GROUNDED", TerminalColors.EvGreen, TerminalColors.EvGreenBg)
                }
            }
        }

        if (parsed.valueSection != null && parsed.riskSection != null) {
            if (parsed.preamble.isNotBlank()) {
                Text(parsed.preamble, fontSize = 11.sp, color = TerminalColors.MarginalAmber)
            }
            // Card 1: Why Value Might Exist (Emerald)
            TerminalCard(
                containerColor = TerminalColors.SurfaceElevated,
                borderColor = TerminalColors.EvGreen.copy(alpha = 0.55f)
            ) {
                TerminalBadge("WHY VALUE MIGHT EXIST", TerminalColors.EvGreen, TerminalColors.EvGreenBg)
                Spacer(Modifier.height(6.dp))
                Text(parsed.valueSection, fontSize = 12.sp, lineHeight = 18.sp, color = TerminalColors.TextPrimary)
            }
            // Card 2: Key Risks / Market Efficiency (Amber/Red)
            TerminalCard(
                containerColor = TerminalColors.SurfaceElevated,
                borderColor = TerminalColors.MarginalAmber.copy(alpha = 0.55f)
            ) {
                TerminalBadge("KEY RISKS / WHY THE LINE COULD BE EFFICIENT", TerminalColors.MarginalAmber, TerminalColors.MarginalAmberBg)
                Spacer(Modifier.height(6.dp))
                Text(parsed.riskSection, fontSize = 12.sp, lineHeight = 18.sp, color = TerminalColors.TextPrimary)
            }
        } else {
            TerminalCard {
                Text(parsed.preamble, fontSize = 13.sp, lineHeight = 19.sp, color = TerminalColors.TextPrimary)
            }
        }

        if (parsed.sources.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                parsed.sources.forEach { src ->
                    TerminalBadge(src.take(42), TerminalColors.SharpCyan, TerminalColors.SharpCyanBg)
                }
            }
        }
    }
}

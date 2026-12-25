package com.betterplacebet.data.remote.ai

import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.PortfolioSummary
import com.betterplacebet.domain.model.SlipOcrResult
import com.betterplacebet.domain.model.TopRecommendedPick
import java.util.Locale

/**
 * Routes Chat, Vision/OCR, Connection Tests, and Anonymized Performance Audits to the user's
 * configured BYOK AI provider(s), enforcing strict quantitative system prompts.
 */
class AiProviderRouter(
    private val prefs: SecurePreferencesManager,
    private val providers: List<AiProvider>
) {
    private fun findProvider(type: AiProviderType): AiProvider =
        providers.first { type in it.supportedProviders }

    fun activeChatConfig(): Pair<AiCallConfig, Boolean> {
        val settings = prefs.settings.value
        val type = settings.activeChatProvider
        val cfg = settings.providers[type]
        val model = cfg?.chatModel?.ifBlank { type.defaultChatModel } ?: type.defaultChatModel
        val canSearch = settings.enableWebSearchGrounding && (
            type == AiProviderType.GEMINI ||
                (type == AiProviderType.OPENAI && model.contains("search", ignoreCase = true))
            )
        return AiCallConfig(
            providerType = type,
            apiKey = cfg?.apiKey.orEmpty(),
            baseUrl = cfg?.baseUrl?.ifBlank { type.defaultBaseUrl } ?: type.defaultBaseUrl,
            modelId = model
        ) to canSearch
    }

    fun activeVisionConfig(): AiCallConfig {
        val settings = prefs.settings.value
        val type = settings.effectiveVisionProvider()
        val cfg = settings.providers[type]
        val model = cfg?.visionModel?.ifBlank { type.defaultVisionModel } ?: type.defaultVisionModel
        return AiCallConfig(
            providerType = type,
            apiKey = cfg?.apiKey.orEmpty(),
            baseUrl = cfg?.baseUrl?.ifBlank { type.defaultBaseUrl } ?: type.defaultBaseUrl,
            modelId = model
        )
    }

    suspend fun chatQuantitative(
        matchContextBlock: String?,
        history: List<AiPromptMessage>
    ): Result<AiResponse> {
        val (config, canSearch) = activeChatConfig()
        val systemPrompt = buildQuantitativeSystemPrompt(matchContextBlock, canSearch)
        val result = findProvider(config.providerType).chat(
            config = config,
            systemPrompt = systemPrompt,
            messages = history,
            enableWebSearch = canSearch
        )
        return result.map { resp ->
            val finalText = if (!resp.webSearchUsed) {
                "⚠️ *Note: Live web search is not enabled on ${resp.providerLabel}. Injury reports, starting lineups, and breaking team news are NOT live-verified.*\n\n${resp.text}"
            } else if (resp.groundingSources.isNotEmpty()) {
                "${resp.text}\n\n---\n**Live Grounding Sources:**\n" +
                    resp.groundingSources.joinToString("\n") { "• $it" }
            } else {
                resp.text
            }
            resp.copy(text = finalText)
        }
    }

    suspend fun analyzeSlipScreenshot(base64Image: String, mimeType: String): Result<SlipOcrResult> {
        val config = activeVisionConfig()
        return findProvider(config.providerType).analyzeSlipImage(config, base64Image, mimeType)
    }

    suspend fun testProviderConnection(type: AiProviderType): Result<String> {
        val settings = prefs.settings.value
        val cfg = settings.providers[type]
        val callConfig = AiCallConfig(
            providerType = type,
            apiKey = cfg?.apiKey.orEmpty(),
            baseUrl = cfg?.baseUrl?.ifBlank { type.defaultBaseUrl } ?: type.defaultBaseUrl,
            modelId = cfg?.chatModel?.ifBlank { type.defaultChatModel } ?: type.defaultChatModel
        )
        return findProvider(type).testConnection(callConfig)
    }

    /**
     * Phase 3: 1-Tap AI Sanity Check on Top PLAY NOW candidates (uses live web search grounding when enabled)
     * to detect injury traps, lineup rotations, suspensions, or stale-line hazards before placing bets.
     */
    suspend fun runTopPicksSanityCheck(picks: List<TopRecommendedPick>): Result<AiResponse> {
        if (picks.isEmpty()) return Result.failure(IllegalArgumentException("Nema aktivnih PLAY NOW parova za provjeru."))
        val (config, canSearch) = activeChatConfig()
        val systemPrompt = buildString {
            appendLine("You are a sharp sports-betting pre-execution risk officer. Reply in concise Croatian.")
            if (canSearch) {
                appendLine("LIVE WEB SEARCH IS ENABLED: Verify breaking injuries, starting lineups, suspensions, B2B fatigue, and weather for each listed match.")
            } else {
                appendLine("LIVE WEB SEARCH IS UNAVAILABLE: Do NOT invent breaking injuries. Flag market/line-staleness risks and remind the user which lineup news to check manually.")
            }
            appendLine("For EACH pick, output EXACTLY 1-2 short lines starting with one status tag:")
            appendLine("- ✅ ČISTO — nema ključnih izostanaka ili zamke kvote")
            appendLine("- ⚠️ RIZIK SASTAVA — upitni ključni igrači, rotacija ili umor")
            appendLine("- 🛑 ZAMKA STARE KVOTE — potvrđena ozljeda/vijest zbog koje kvota može biti zastarjela")
            appendLine("Keep the total response crisp and scannable.")
        }

        val userPrompt = buildString {
            appendLine("Provjeri sljedeće top +EV / ARB / STEAM prijedloge prije uplate:")
            picks.take(4).forEachIndexed { idx, p ->
                val evStr = p.netEvPercent?.let { "+${fmt(it)}% EV" } ?: p.badgeLabel
                appendLine(
                    "${idx + 1}. [${p.sport.shortCode} · ${p.leagueName}] ${p.matchTitle} | " +
                        "Tržište: ${p.marketLabel} · Izbor: ${p.recommendedSelection} | " +
                        "${p.bestVenueLabel} @ ${fmt(p.referenceOdds)} (Fair ${fmt(p.fairDecimalOdds)}, $evStr)"
                )
            }
        }

        val res = findProvider(config.providerType).chat(
            config = config,
            systemPrompt = systemPrompt,
            messages = listOf(AiPromptMessage("user", userPrompt)),
            enableWebSearch = canSearch
        )
        return res.map { resp ->
            val prefix = if (!resp.webSearchUsed) "⚠️ Bez live pretrage weba (uključi Gemini Search Grounding za svježe ozljede):\n" else ""
            resp.copy(text = prefix + resp.text)
        }
    }

    suspend fun runAnonymizedPerformanceAudit(
        summary: PortfolioSummary,
        bets: List<BetRecord>
    ): Result<AiResponse> {
        val (config, _) = activeChatConfig()
        val systemPrompt = """
            You are a quantitative sports betting risk & CLV (Closing Line Value) auditor.
            Analyze the user's anonymized betting ledger below. NEVER give generic gambling advice.
            Focus strictly on:
            1. CLV% vs ROI% divergence (identifying luck vs true edge).
            2. Venue efficiency (impact of Croatian 5% MT + progressive tax on SuperSport/Favbet vs 0% tax on Roobet/Cloudbet/Polymarket/Azuro).
            3. Which sports & markets are generating positive CLV and where value is leaking.
            4. Bankroll sizing, exposure discipline, and concrete quantitative adjustments.
            Keep your report structured, crisp, and actionable.
        """.trimIndent()

        val sb = StringBuilder()
        sb.appendLine("=== ANONYMIZED PORTFOLIO SUMMARY ===")
        sb.appendLine("Settled Bets: ${summary.settledCount} | Pending: ${summary.pendingCount} | Win Rate: ${fmt(summary.winRatePercent)}%")
        sb.appendLine("Total P/L: €${fmt(summary.totalProfitEur)} | ROI: ${fmt(summary.totalRoiPercent)}% | Avg CLV: ${summary.avgClvPercent?.let { "${fmt(it)}%" } ?: "N/A"}")
        sb.appendLine("Open Exposure: €${fmt(summary.openExposureEur)} (${fmt(summary.openExposurePercent)}% of bankroll)")
        sb.appendLine("\n=== BY BOOKMAKER ===")
        summary.byBookmaker.filter { it.totalBets > 0 }.forEach { b ->
            sb.appendLine("- ${b.bookmaker.displayName}: ${b.totalBets} bets, Settled P/L €${fmt(b.netProfitEur)}, ROI ${fmt(b.roiPercent)}%, Avg CLV ${b.avgClvPercent?.let { "${fmt(it)}%" } ?: "N/A"}")
        }
        sb.appendLine("\n=== RECENT ANONYMIZED BET LOGS (up to 60) ===")
        bets.take(60).forEach { bet ->
            sb.appendLine(
                "[${bet.sport.shortCode}] ${bet.market} | Book=${bet.bookmaker.displayName} | Raw=${fmt(bet.rawOdds)} Net=${fmt(bet.netEffectiveOdds)} " +
                    "| FairClose=${bet.closingSharpOdds?.let { fmt(it) } ?: "N/A"} | EV=${bet.evPercentAtPlacement?.let { "${fmt(it)}%" } ?: "N/A"} " +
                    "| CLV=${bet.clvPercent?.let { "${fmt(it)}%" } ?: "N/A"} | Status=${bet.status.name}"
            )
        }

        return findProvider(config.providerType).chat(
            config = config,
            systemPrompt = systemPrompt,
            messages = listOf(AiPromptMessage("user", sb.toString())),
            enableWebSearch = false
        )
    }

    private fun buildQuantitativeSystemPrompt(matchContextBlock: String?, hasLiveWebSearch: Boolean): String {
        val searchInstruction = if (hasLiveWebSearch) {
            "LIVE WEB SEARCH IS ENABLED: Actively verify current injury reports, starting lineups, late scratches, rest/travel fatigue, weather, and breaking news before forming conclusions."
        } else {
            "LIVE WEB SEARCH IS UNAVAILABLE: Do NOT fabricate current injuries or confirmed starting lineups. State clearly that live team news is unverified and focus on market structure, pricing, and historical/situational factors."
        }

        return buildString {
            appendLine("You are BetterPlaceBet's Quantitative Market Analyst — NOT a tipster or pick predictor.")
            appendLine("CRITICAL RULES:")
            appendLine("1. NEVER blindly predict who will win. Sports betting profit comes strictly from beating the sharp no-vig closing price (+EV / +CLV).")
            appendLine("2. $searchInstruction")
            appendLine("3. Always account for venue friction when mentioned (Croatian SuperSport/Favbet 5% Manipulativni trošak + progressive 10–30% winnings tax vs 0% tax on Roobet, Cloudbet, Polymarket, Azuro).")
            appendLine("4. Structure EVERY match analysis response clearly into these two mandatory sections:")
            appendLine("   ## Why Value Might Exist")
            appendLine("   (pricing discrepancies, stale lines, steam direction, market inefficiency, injury/fatigue edge)")
            appendLine("   ## Key Risks / Why the Line Could Be Efficient")
            appendLine("   (sharp consensus, reverse line movement, vig/tax drag, correlation risk, missing info)")
            if (!matchContextBlock.isNullOrBlank()) {
                appendLine("\n=== PRE-LOADED MATCH & MARKET CONTEXT ===")
                appendLine(matchContextBlock)
            }
        }
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}

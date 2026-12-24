package com.betterplacebet.data.remote.ai

import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.ParlayLegInput
import com.betterplacebet.domain.model.SlipOcrResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class AiCallConfig(
    val providerType: AiProviderType,
    val apiKey: String,
    val baseUrl: String,
    val modelId: String
)

data class AiPromptMessage(
    val role: String,
    val content: String
)

data class AiResponse(
    val text: String,
    val providerLabel: String,
    val webSearchUsed: Boolean,
    val groundingSources: List<String> = emptyList()
)

interface AiProvider {
    val supportedProviders: Set<AiProviderType>

    suspend fun chat(
        config: AiCallConfig,
        systemPrompt: String,
        messages: List<AiPromptMessage>,
        enableWebSearch: Boolean
    ): Result<AiResponse>

    suspend fun analyzeSlipImage(
        config: AiCallConfig,
        base64Image: String,
        mimeType: String
    ): Result<SlipOcrResult>

    suspend fun testConnection(config: AiCallConfig): Result<String>
}

object AiSlipOcrParser {
    val OCR_SYSTEM_PROMPT = """
        You are an expert sports betting slip OCR parser supporting both single bets and multi-leg parlays (kombinatori).
        Extract the primary match/event, betting market, selection/pick, offered decimal odds, and bookmaker name (SuperSport, Favbet, Roobet, Cloudbet, Polymarket, Azuro).
        If the slip contains MULTIPLE legs (a parlay / kombinator with 2 to 8 picks), ALSO populate the "legs" array with every leg's matchName, selection, and decimalOdds.
        Return ONLY valid raw JSON (no markdown fences, no commentary) with this exact schema:
        {
          "matchName": "Team A vs Team B",
          "market": "1X2 / Moneyline / Spread / Total / Player Prop / Parlay",
          "selection": "Exact selection picked",
          "decimalOdds": 2.15,
          "detectedBookmaker": "SuperSport or Favbet or Roobet or Cloudbet or Polymarket or Azuro or null",
          "confidenceNote": "Brief note on legibility",
          "legs": [
            { "matchName": "Team A vs Team B", "selection": "Team A", "decimalOdds": 1.85 }
          ]
        }
        Convert any American or fractional odds to decimal odds.
    """.trimIndent()

    fun parse(rawText: String, json: Json): Result<SlipOcrResult> = runCatching {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val startIdx = cleaned.indexOf('{')
        val endIdx = cleaned.lastIndexOf('}')
        require(startIdx >= 0 && endIdx > startIdx) {
            "Vision model did not return structured JSON. Raw reply: ${rawText.take(180)}"
        }
        val jsonSlice = cleaned.substring(startIdx, endIdx + 1)
        val obj = json.parseToJsonElement(jsonSlice).jsonObject

        val parsedLegs = obj["legs"]?.jsonArray?.mapNotNull { legEl ->
            val lo = legEl.jsonObject
            val lOdds = lo["decimalOdds"]?.jsonPrimitive?.doubleOrNull
                ?: lo["decimalOdds"]?.jsonPrimitive?.contentOrNull?.replace(",", ".")?.toDoubleOrNull()
                ?: return@mapNotNull null
            val mName = lo["matchName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val sel = lo["selection"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val label = listOf(mName, sel).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Leg" }
            ParlayLegInput(
                label = label,
                fairOdds = lOdds.coerceAtLeast(1.01),
                offeredRawOdds = lOdds.coerceAtLeast(1.01)
            )
        }.orEmpty()

        val odds = obj["decimalOdds"]?.jsonPrimitive?.doubleOrNull
            ?: obj["decimalOdds"]?.jsonPrimitive?.contentOrNull?.replace(",", ".")?.toDoubleOrNull()
            ?: parsedLegs.fold(1.0) { acc, l -> acc * l.offeredRawOdds }.takeIf { parsedLegs.isNotEmpty() }
            ?: error("Could not extract decimal odds from slip image.")

        SlipOcrResult(
            matchName = obj["matchName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: parsedLegs.firstOrNull()?.label ?: "Unknown Match",
            market = obj["market"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: if (parsedLegs.size >= 2) "Parlay (${parsedLegs.size} legs)" else "Main Market",
            selection = obj["selection"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: parsedLegs.firstOrNull()?.label ?: "Selection",
            decimalOdds = odds.coerceAtLeast(1.01),
            detectedBookmaker = obj["detectedBookmaker"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" },
            confidenceNote = obj["confidenceNote"]?.jsonPrimitive?.contentOrNull ?: "",
            batchLegs = if (parsedLegs.size >= 2) parsedLegs else emptyList()
        )
    }
}

package com.betterplacebet.data.remote.ai

import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.SlipOcrResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Google Gemini REST API adapter supporting:
 * - Google Search Grounding (live injuries, starting lineups, breaking team news)
 * - Gemini Vision (inline base64 betting slip OCR)
 */
class GeminiAiProvider(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) : AiProvider {

    override val supportedProviders = setOf(AiProviderType.GEMINI)
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override suspend fun chat(
        config: AiCallConfig,
        systemPrompt: String,
        messages: List<AiPromptMessage>,
        enableWebSearch: Boolean
    ): Result<AiResponse> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.apiKey.isNotBlank()) { "Google Gemini API key is missing. Add it in Settings." }
            val model = config.modelId.ifBlank { AiProviderType.GEMINI.defaultChatModel }
            val endpoint = buildEndpoint(config.baseUrl, model, config.apiKey)

            val response = executeGenerateContent(endpoint, systemPrompt, messages, enableWebSearch)
            // If Google Search tool is unsupported on a specific preview model, retry cleanly without search
            val finalResp = if (response.isFailure && enableWebSearch) {
                executeGenerateContent(endpoint, systemPrompt, messages, false).getOrThrow()
            } else {
                response.getOrThrow()
            }
            finalResp.copy(providerLabel = "Gemini · $model")
        }
    }

    override suspend fun analyzeSlipImage(
        config: AiCallConfig,
        base64Image: String,
        mimeType: String
    ): Result<SlipOcrResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.apiKey.isNotBlank()) { "Google Gemini API key is missing. Add it in Settings." }
            val model = config.modelId.ifBlank { AiProviderType.GEMINI.defaultVisionModel }
            val endpoint = buildEndpoint(config.baseUrl, model, config.apiKey)

            val body = buildJsonObject {
                put("system_instruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", AiSlipOcrParser.OCR_SYSTEM_PROMPT) })
                    })
                })
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", "Extract the betting slip details from this screenshot as JSON.") })
                            add(buildJsonObject {
                                put("inline_data", buildJsonObject {
                                    put("mime_type", mimeType)
                                    put("data", base64Image)
                                })
                            })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.1)
                })
            }.toString()

            val text = postAndExtractText(endpoint, body).first
            AiSlipOcrParser.parse(text, json).getOrThrow()
        }
    }

    override suspend fun testConnection(config: AiCallConfig): Result<String> = withContext(Dispatchers.IO) {
        chat(
            config = config,
            systemPrompt = "Reply concisely in one short line.",
            messages = listOf(AiPromptMessage("user", "Confirm connection with 'Gemini OK'.")),
            enableWebSearch = false
        ).map { "Connected (${config.modelId}): ${it.text.take(80)}" }
    }

    private fun buildEndpoint(baseUrl: String, model: String, apiKey: String): String {
        val cleanBase = baseUrl.ifBlank { AiProviderType.GEMINI.defaultBaseUrl }.trimEnd('/')
        val cleanModel = model.removePrefix("models/")
        return "$cleanBase/models/$cleanModel:generateContent?key=$apiKey"
    }

    private fun executeGenerateContent(
        endpoint: String,
        systemPrompt: String,
        messages: List<AiPromptMessage>,
        enableWebSearch: Boolean
    ): Result<AiResponse> = runCatching {
        val body = buildJsonObject {
            put("system_instruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", systemPrompt) })
                })
            })
            put("contents", buildJsonArray {
                messages.forEach { msg ->
                    add(buildJsonObject {
                        put("role", if (msg.role == "assistant") "model" else "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", msg.content) })
                        })
                    })
                }
            })
            if (enableWebSearch) {
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("google_search", buildJsonObject {})
                    })
                })
            }
            put("generationConfig", buildJsonObject {
                put("temperature", 0.3)
            })
        }.toString()

        val (text, sources) = postAndExtractText(endpoint, body)
        AiResponse(
            text = text,
            providerLabel = "Gemini",
            webSearchUsed = enableWebSearch,
            groundingSources = sources
        )
    }

    private fun postAndExtractText(endpoint: String, body: String): Pair<String, List<String>> {
        val req = Request.Builder()
            .url(endpoint)
            .post(body.toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Gemini API HTTP ${resp.code}: ${extractErrorMessage(raw)}")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            val candidates = root["candidates"]?.jsonArray
            val firstCandidate = candidates?.firstOrNull()?.jsonObject
                ?: error("Gemini returned no candidates.")
            val parts = firstCandidate["content"]?.jsonObject?.get("parts")?.jsonArray
                ?: error("Gemini returned empty content.")
            val text = parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                .joinToString("\n")
                .trim()

            val sources = mutableListOf<String>()
            val chunks = firstCandidate["groundingMetadata"]?.jsonObject
                ?.get("groundingChunks")?.jsonArray
            chunks?.forEach { chunk ->
                val web = chunk.jsonObject["web"]?.jsonObject
                val title = web?.get("title")?.jsonPrimitive?.contentOrNull
                val uri = web?.get("uri")?.jsonPrimitive?.contentOrNull
                if (!title.isNullOrBlank() && !uri.isNullOrBlank()) {
                    sources.add("$title ($uri)")
                }
            }
            return text to sources.distinct().take(5)
        }
    }

    private fun extractErrorMessage(raw: String): String {
        return runCatching {
            json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: raw.take(240)
    }
}

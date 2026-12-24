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
 * Anthropic Claude Messages API adapter (/v1/messages) with full Claude Vision OCR support.
 */
class AnthropicAiProvider(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) : AiProvider {

    override val supportedProviders = setOf(AiProviderType.ANTHROPIC)
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override suspend fun chat(
        config: AiCallConfig,
        systemPrompt: String,
        messages: List<AiPromptMessage>,
        enableWebSearch: Boolean
    ): Result<AiResponse> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.apiKey.isNotBlank()) { "Anthropic API key is missing. Add it in Settings." }
            val model = config.modelId.ifBlank { AiProviderType.ANTHROPIC.defaultChatModel }
            val endpoint = resolveEndpoint(config.baseUrl)

            val body = buildJsonObject {
                put("model", model)
                put("max_tokens", 1600)
                put("system", systemPrompt)
                put("messages", buildJsonArray {
                    messages.forEach { msg ->
                        add(buildJsonObject {
                            put("role", if (msg.role == "assistant") "assistant" else "user")
                            put("content", msg.content)
                        })
                    }
                })
            }.toString()

            val text = executeMessages(endpoint, config.apiKey, body)
            AiResponse(
                text = text,
                providerLabel = "Claude · $model",
                webSearchUsed = false
            )
        }
    }

    override suspend fun analyzeSlipImage(
        config: AiCallConfig,
        base64Image: String,
        mimeType: String
    ): Result<SlipOcrResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.apiKey.isNotBlank()) { "Anthropic API key is missing. Add it in Settings." }
            val model = config.modelId.ifBlank { AiProviderType.ANTHROPIC.defaultVisionModel }
            val endpoint = resolveEndpoint(config.baseUrl)

            val body = buildJsonObject {
                put("model", model)
                put("max_tokens", 800)
                put("system", AiSlipOcrParser.OCR_SYSTEM_PROMPT)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            add(buildJsonObject {
                                put("type", "image")
                                put("source", buildJsonObject {
                                    put("type", "base64")
                                    put("media_type", mimeType)
                                    put("data", base64Image)
                                })
                            })
                            add(buildJsonObject {
                                put("type", "text")
                                put("text", "Extract the betting slip details from this screenshot as JSON.")
                            })
                        })
                    })
                })
            }.toString()

            val raw = executeMessages(endpoint, config.apiKey, body)
            AiSlipOcrParser.parse(raw, json).getOrThrow()
        }
    }

    override suspend fun testConnection(config: AiCallConfig): Result<String> = withContext(Dispatchers.IO) {
        chat(
            config = config,
            systemPrompt = "Reply concisely in one short line.",
            messages = listOf(AiPromptMessage("user", "Confirm connection with 'Claude OK'.")),
            enableWebSearch = false
        ).map { "Connected (${config.modelId}): ${it.text.take(80)}" }
    }

    private fun resolveEndpoint(baseUrl: String): String {
        val clean = baseUrl.ifBlank { AiProviderType.ANTHROPIC.defaultBaseUrl }.trim().trimEnd('/')
        return if (clean.endsWith("/messages")) clean else "$clean/messages"
    }

    private fun executeMessages(endpoint: String, apiKey: String, body: String): String {
        val req = Request.Builder()
            .url(endpoint)
            .post(body.toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey.trim())
            .header("anthropic-version", "2023-06-01")
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = runCatching {
                    json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                }.getOrNull() ?: raw.take(240)
                error("Anthropic HTTP ${resp.code}: $errMsg")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            val blocks = root["content"]?.jsonArray ?: error("Anthropic returned no content.")
            return blocks.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                .joinToString("\n")
                .trim()
        }
    }
}

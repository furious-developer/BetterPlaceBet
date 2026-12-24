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
 * Unified adapter for OpenAI, OpenRouter, Groq, DeepSeek, and any Custom OpenAI-Compatible
 * /v1/chat/completions endpoint (including vision base64 image_url payloads where supported).
 */
class OpenAiCompatibleProvider(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) : AiProvider {

    override val supportedProviders = setOf(
        AiProviderType.OPENAI,
        AiProviderType.OPENROUTER,
        AiProviderType.GROQ,
        AiProviderType.DEEPSEEK,
        AiProviderType.CUSTOM
    )

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override suspend fun chat(
        config: AiCallConfig,
        systemPrompt: String,
        messages: List<AiPromptMessage>,
        enableWebSearch: Boolean
    ): Result<AiResponse> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.apiKey.isNotBlank() || config.providerType == AiProviderType.CUSTOM) {
                "${config.providerType.displayName} API key is missing. Add it in Settings."
            }
            val model = config.modelId.ifBlank { config.providerType.defaultChatModel }
            val endpoint = resolveChatCompletionsUrl(config.baseUrl, config.providerType)
            val isSearchModel = config.providerType == AiProviderType.OPENAI &&
                enableWebSearch &&
                model.contains("search", ignoreCase = true)

            val body = buildJsonObject {
                put("model", model)
                if (!model.startsWith("o1") && !model.startsWith("o3") && !isSearchModel) {
                    put("temperature", 0.3)
                }
                if (isSearchModel) {
                    put("web_search_options", buildJsonObject {})
                }
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    messages.forEach { msg ->
                        add(buildJsonObject {
                            put("role", msg.role)
                            put("content", msg.content)
                        })
                    }
                })
            }.toString()

            val reply = executeCompletion(endpoint, config, body)
            AiResponse(
                text = reply,
                providerLabel = "${config.providerType.displayName} · $model",
                webSearchUsed = isSearchModel
            )
        }
    }

    override suspend fun analyzeSlipImage(
        config: AiCallConfig,
        base64Image: String,
        mimeType: String
    ): Result<SlipOcrResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (config.providerType == AiProviderType.DEEPSEEK) {
                error("DeepSeek chat models do not support image OCR. Enable a separate Vision Model (e.g., Gemini or OpenAI GPT-4o) in Settings.")
            }
            require(config.apiKey.isNotBlank() || config.providerType == AiProviderType.CUSTOM) {
                "${config.providerType.displayName} API key is missing. Add it in Settings."
            }
            val model = config.modelId.ifBlank { config.providerType.defaultVisionModel }
            val endpoint = resolveChatCompletionsUrl(config.baseUrl, config.providerType)
            val dataUrl = "data:$mimeType;base64,$base64Image"

            val body = buildJsonObject {
                put("model", model)
                put("temperature", 0.1)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", AiSlipOcrParser.OCR_SYSTEM_PROMPT)
                    })
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            add(buildJsonObject {
                                put("type", "text")
                                put("text", "Extract the betting slip details from this screenshot as JSON.")
                            })
                            add(buildJsonObject {
                                put("type", "image_url")
                                put("image_url", buildJsonObject {
                                    put("url", dataUrl)
                                })
                            })
                        })
                    })
                })
            }.toString()

            val rawReply = try {
                executeCompletion(endpoint, config, body)
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                if (msg.contains("image", ignoreCase = true) ||
                    msg.contains("vision", ignoreCase = true) ||
                    msg.contains("multimodal", ignoreCase = true) ||
                    msg.contains("content must be a string", ignoreCase = true)
                ) {
                    error("Selected model ($model) does not support Vision/OCR images. Configure a separate Vision Model in Settings (e.g., Gemini 2.5 Flash or GPT-4o).")
                }
                throw e
            }
            AiSlipOcrParser.parse(rawReply, json).getOrThrow()
        }
    }

    override suspend fun testConnection(config: AiCallConfig): Result<String> = withContext(Dispatchers.IO) {
        chat(
            config = config,
            systemPrompt = "Reply concisely in one short line.",
            messages = listOf(AiPromptMessage("user", "Confirm connection with 'OK'.")),
            enableWebSearch = false
        ).map { "Connected (${config.modelId}): ${it.text.take(80)}" }
    }

    private fun resolveChatCompletionsUrl(baseUrl: String, type: AiProviderType): String {
        val clean = baseUrl.ifBlank { type.defaultBaseUrl }.trim().trimEnd('/')
        return when {
            clean.endsWith("/chat/completions") -> clean
            clean.endsWith("/v1") -> "$clean/chat/completions"
            else -> "$clean/v1/chat/completions"
        }
    }

    private fun executeCompletion(endpoint: String, config: AiCallConfig, body: String): String {
        val builder = Request.Builder()
            .url(endpoint)
            .post(body.toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")

        if (config.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        if (config.providerType == AiProviderType.OPENROUTER) {
            builder.header("HTTP-Referer", "https://betterplacebet.local")
            builder.header("X-Title", "BetterPlaceBet")
        }

        okHttpClient.newCall(builder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = runCatching {
                    json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                }.getOrNull() ?: raw.take(240)
                error("${config.providerType.displayName} HTTP ${resp.code}: $errMsg")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: error("API returned no choices.")
            val messageObj = choice["message"]?.jsonObject
                ?: error("API returned empty message.")
            return messageObj["content"]?.jsonPrimitive?.contentOrNull?.trim()
                ?: error("API returned non-text content.")
        }
    }
}

package com.betterplacebet.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.betterplacebet.data.local.BetterPlaceBetDatabase
import com.betterplacebet.data.local.ChatMessageEntity
import com.betterplacebet.data.remote.ai.AiPromptMessage
import com.betterplacebet.data.remote.ai.AiProviderRouter
import com.betterplacebet.data.remote.ai.AiResponse
import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.ChatMessage
import com.betterplacebet.domain.model.PortfolioSummary
import com.betterplacebet.domain.model.SlipOcrResult
import com.betterplacebet.domain.model.TopRecommendedPick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class AiRepository(
    private val context: Context,
    private val database: BetterPlaceBetDatabase,
    private val aiRouter: AiProviderRouter
) {
    fun observeSessionMessages(sessionKey: String): Flow<List<ChatMessage>> =
        database.chatDao().observeSession(sessionKey).map { list -> list.map { it.toDomain() } }

    suspend fun sendChatMessage(
        sessionKey: String,
        userMessage: String,
        matchContextBlock: String?
    ): Result<AiResponse> {
        val existingHistory = database.chatDao().getSessionMessagesSync(sessionKey)
            .takeLast(13)
            .map { AiPromptMessage(role = it.role, content = it.content) }
        val historyWithPrompt = existingHistory + AiPromptMessage(role = "user", content = userMessage)

        val userMsgId = database.chatDao().insert(
            ChatMessageEntity(
                sessionKey = sessionKey,
                role = "user",
                content = userMessage,
                timestampMs = System.currentTimeMillis()
            )
        )

        val response = aiRouter.chatQuantitative(
            matchContextBlock = matchContextBlock,
            history = historyWithPrompt
        )

        response
            .onSuccess { aiResp ->
                database.chatDao().insert(
                    ChatMessageEntity(
                        sessionKey = sessionKey,
                        role = "assistant",
                        content = aiResp.text,
                        providerLabel = aiResp.providerLabel,
                        webSearchUsed = aiResp.webSearchUsed,
                        timestampMs = System.currentTimeMillis()
                    )
                )
            }
            .onFailure {
                // Roll back the persisted user turn on failure so retrying does not duplicate messages
                database.chatDao().deleteById(userMsgId)
            }
        return response
    }

    suspend fun clearSession(sessionKey: String) {
        database.chatDao().clearSession(sessionKey)
    }

    suspend fun scanBetSlipFromUri(imageUri: Uri): Result<SlipOcrResult> = withContext(Dispatchers.IO) {
        val encoded = runCatching { encodeImageUriToBase64Jpeg(imageUri) }
        if (encoded.isFailure) return@withContext Result.failure(encoded.exceptionOrNull()!!)
        aiRouter.analyzeSlipScreenshot(encoded.getOrThrow(), "image/jpeg")
    }

    suspend fun runPerformanceAudit(
        summary: PortfolioSummary,
        bets: List<BetRecord>
    ): Result<AiResponse> = aiRouter.runAnonymizedPerformanceAudit(summary, bets)

    suspend fun runTopPicksSanityCheck(
        picks: List<TopRecommendedPick>
    ): Result<AiResponse> = aiRouter.runTopPicksSanityCheck(picks)

    suspend fun testProviderConnection(type: AiProviderType): Result<String> =
        aiRouter.testProviderConnection(type)

    private fun encodeImageUriToBase64Jpeg(uri: Uri): String {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read selected screenshot image.")
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            ?: error("Selected file is not a valid image.")

        // Downscale if huge so OCR uploads remain fast & within vision API limits
        val maxDim = 1600
        val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
            val scale = maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }

        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }
}

package com.betterplacebet.data.remote

import com.betterplacebet.domain.model.AzuroMarketCard
import com.betterplacebet.domain.model.AzuroOutcome
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.SportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/**
 * Strictly READ-ONLY Azuro Protocol V3 (Polygon USDT) feed & on-chain bet history client,
 * plus non-custodial MetaMask & Phantom deep-link builders for Bookmaker.xyz.
 * Never requests or touches private keys or seed phrases.
 */
class AzuroService(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    companion object {
        fun buildMetaMaskAzuroUrl(frontendBaseUrl: String, searchQuery: String? = null): String {
            val cleanHost = frontendBaseUrl
                .trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/')
                .ifBlank { "bookmaker.xyz" }
            val path = if (!searchQuery.isNullOrBlank()) {
                val enc = runCatching { URLEncoder.encode(searchQuery, "UTF-8") }.getOrDefault("")
                "$cleanHost/events/sports?search=$enc"
            } else {
                cleanHost
            }
            return "https://metamask.app.link/dapp/$path"
        }

        fun buildPhantomAzuroUrl(frontendBaseUrl: String, searchQuery: String? = null): String {
            val base = frontendBaseUrl.trim().trimEnd('/').ifBlank { "https://bookmaker.xyz" }
            val targetUrl = if (!searchQuery.isNullOrBlank()) {
                val enc = runCatching { URLEncoder.encode(searchQuery, "UTF-8") }.getOrDefault("")
                "$base/events/sports?search=$enc"
            } else {
                base
            }
            val encodedTarget = runCatching { URLEncoder.encode(targetUrl, "UTF-8") }.getOrDefault(targetUrl)
            return "https://phantom.app/ul/browse/$encodedTarget?ref=$encodedTarget"
        }
    }

    suspend fun fetchActivePolygonGames(
        apiBaseUrl: String,
        frontendBaseUrl: String,
        sport: SportType
    ): Result<List<AzuroMarketCard>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = apiBaseUrl.trim().trimEnd('/').ifBlank { "https://api.onchainfeed.org/api/v1/public" }
            val sportSlug = when (sport) {
                SportType.FOOTBALL -> "football"
                SportType.NBA -> "basketball"
                SportType.NHL -> "ice-hockey"
                SportType.NFL -> "american-football"
                SportType.TENNIS -> "tennis"
            }
            val url = "$cleanBase/market-manager/games-by-filters?environment=PolygonUSDT&sportSlug=$sportSlug&perPage=25&page=1"
            val raw = executeGet(url)
            val root = json.parseToJsonElement(raw).jsonObject
            val games = root["games"]?.jsonArray ?: return@runCatching emptyList()

            games.mapNotNull { gEl ->
                val g = gEl.jsonObject
                val gameId = g["gameId"]?.jsonPrimitive?.contentOrNull
                    ?: g["id"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val title = g["title"]?.jsonPrimitive?.contentOrNull ?: "Azuro Match"
                val league = g["league"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull ?: sport.displayName
                val startsAtSec = g["startsAt"]?.jsonPrimitive?.longOrNull ?: (System.currentTimeMillis() / 1000L)

                val outcomes = g["conditions"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("outcomes")?.jsonArray?.mapNotNull { oEl ->
                        val o = oEl.jsonObject
                        val oid = o["outcomeId"]?.jsonPrimitive?.contentOrNull ?: ""
                        val odds = o["currentOdds"]?.jsonPrimitive?.doubleOrNull
                            ?: o["odds"]?.jsonPrimitive?.doubleOrNull
                            ?: return@mapNotNull null
                        if (odds <= 1.0) return@mapNotNull null
                        val label = o["title"]?.jsonPrimitive?.contentOrNull ?: "Outcome $oid"
                        AzuroOutcome(oid, label, odds)
                    }.orEmpty()

                AzuroMarketCard(
                    gameId = gameId,
                    title = title,
                    league = league,
                    sportGuess = sport,
                    startsAtEpochMs = startsAtSec * 1000L,
                    outcomes = outcomes,
                    dappUrl = "${frontendBaseUrl.trimEnd('/')}/event/$gameId"
                )
            }
        }
    }

    /**
     * Read-only import of user's on-chain Azuro bets on Polygon USDT by public 0x address.
     */
    suspend fun fetchOnChainBetsByBettor(
        apiBaseUrl: String,
        publicPolygonAddress: String,
        usdtToEurRate: Double
    ): Result<List<BetRecord>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanAddr = publicPolygonAddress.trim().lowercase()
            require(cleanAddr.startsWith("0x") && cleanAddr.length == 42) {
                "Add your public Polygon address in Wallet first to sync on-chain Azuro bets."
            }
            val cleanBase = apiBaseUrl.trim().trimEnd('/').ifBlank { "https://api.onchainfeed.org/api/v1/public" }
            val url = "$cleanBase/bet/orders/bettor/$cleanAddr?environment=PolygonUSDT"
            val raw = executeGet(url)
            val root = json.parseToJsonElement(raw).jsonObject
            val orders = root["orders"]?.jsonArray ?: return@runCatching emptyList()

            orders.mapNotNull { ordEl ->
                val o = ordEl.jsonObject
                val orderId = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val amountUsdt = o["amount"]?.jsonPrimitive?.doubleOrNull
                    ?: o["amount"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    ?: return@mapNotNull null
                val odds = o["odds"]?.jsonPrimitive?.doubleOrNull
                    ?: o["odds"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    ?: 2.0
                val statusStr = o["result"]?.jsonPrimitive?.contentOrNull
                    ?: o["status"]?.jsonPrimitive?.contentOrNull
                    ?: "Pending"
                val status = when {
                    statusStr.contains("Won", true) -> BetStatus.WON
                    statusStr.contains("Lost", true) -> BetStatus.LOST
                    statusStr.contains("Cancel", true) -> BetStatus.VOID
                    else -> BetStatus.PENDING
                }
                val createdSec = o["createdAt"]?.jsonPrimitive?.longOrNull ?: (System.currentTimeMillis() / 1000L)
                val firstSel = o["selections"]?.jsonArray?.firstOrNull()?.jsonObject
                val matchTitle = firstSel?.get("game")?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull
                    ?: "Azuro On-Chain Bet #${orderId.takeLast(6)}"
                val outcomeLabel = firstSel?.get("outcomeName")?.jsonPrimitive?.contentOrNull ?: "Azuro Pick"

                BetRecord(
                    matchName = matchTitle,
                    sport = SportType.FOOTBALL,
                    market = "Azuro Polygon USDT",
                    selection = outcomeLabel,
                    bookmaker = BookmakerVenue.AZURO,
                    stakeEur = amountUsdt * usdtToEurRate,
                    rawOdds = odds.coerceAtLeast(1.01),
                    netEffectiveOdds = odds.coerceAtLeast(1.01),
                    hrMtApplied = false,
                    hrTaxApplied = false,
                    status = status,
                    notes = "azuro_order:$orderId",
                    createdAtMs = createdSec * 1000L,
                    settledAtMs = if (status == BetStatus.PENDING) null else System.currentTimeMillis()
                )
            }
        }
    }

    private fun executeGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 BetterPlaceBet/3.0")
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Azuro feed HTTP ${resp.code} (use MetaMask/Phantom deep link to bet directly on Bookmaker.xyz).")
            }
            return body
        }
    }
}

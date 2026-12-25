package com.betterplacebet.data.remote

import com.betterplacebet.domain.model.AzuroMarketCard
import com.betterplacebet.domain.model.AzuroOutcome
import com.betterplacebet.domain.model.AzuroSlipLeg
import com.betterplacebet.domain.model.AzuroSlipQuote
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.SportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

data class AzuroFeedResponse(
    val games: List<AzuroMarketCard>,
    val isGeoBlocked: Boolean = false,
    val infoMessage: String? = null
)

/**
 * Strictly READ-ONLY Azuro Protocol V3 (Polygon USDT) client aligned with @azuro-org/toolkit v7.2.0:
 *  - GET  /market-manager/games-by-filters
 *  - POST /market-manager/conditions-by-game-ids
 *  - POST /bet/calculation
 *  - GET  /bet/orders/bettor/{address}
 * Plus non-custodial MetaMask & Phantom dApp deep-link builders for Bookmaker.xyz Polygon betting.
 * Never requests, accepts, or touches private keys or seed phrases.
 */
class AzuroService(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun buildMetaMaskAzuroUrl(frontendBaseUrl: String, searchQuery: String? = null, directEventUrl: String? = null): String {
            if (!directEventUrl.isNullOrBlank() && directEventUrl.startsWith("http")) {
                val stripped = directEventUrl.removePrefix("https://").removePrefix("http://")
                return "https://metamask.app.link/dapp/$stripped"
            }
            val cleanHost = frontendBaseUrl
                .trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/')
                .ifBlank { "bookmaker.xyz" }
            val path = if (!searchQuery.isNullOrBlank()) {
                val enc = runCatching { URLEncoder.encode(searchQuery, "UTF-8") }.getOrDefault("")
                "$cleanHost/polygon/events/sports?search=$enc"
            } else {
                "$cleanHost/polygon/events/sports"
            }
            return "https://metamask.app.link/dapp/$path"
        }

        fun buildPhantomAzuroUrl(frontendBaseUrl: String, searchQuery: String? = null, directEventUrl: String? = null): String {
            val base = frontendBaseUrl.trim().trimEnd('/').ifBlank { "https://bookmaker.xyz" }
            val targetUrl = if (!directEventUrl.isNullOrBlank() && directEventUrl.startsWith("http")) {
                directEventUrl
            } else if (!searchQuery.isNullOrBlank()) {
                val enc = runCatching { URLEncoder.encode(searchQuery, "UTF-8") }.getOrDefault("")
                "$base/polygon/events/sports?search=$enc"
            } else {
                "$base/polygon/events/sports"
            }
            val encodedTarget = runCatching { URLEncoder.encode(targetUrl, "UTF-8") }.getOrDefault(targetUrl)
            return "https://phantom.com/ul/browse/$encodedTarget?ref=$encodedTarget"
        }

        fun buildBridgeCardsFromCachedMatches(
            cachedMatches: List<MatchOddsCard>,
            frontendBaseUrl: String
        ): List<AzuroMarketCard> {
            val base = frontendBaseUrl.trim().trimEnd('/').ifBlank { "https://bookmaker.xyz" }
            return cachedMatches.take(20).mapNotNull { card ->
                val h2h = card.markets.firstOrNull { it.marketKey == "h2h" } ?: card.markets.firstOrNull() ?: return@mapNotNull null
                val encQuery = runCatching { URLEncoder.encode(card.homeTeam, "UTF-8") }.getOrDefault("")
                val eventSearchUrl = "$base/polygon/events/sports?search=$encQuery"
                val outcomes = h2h.outcomes.mapIndexed { idx, out ->
                    // Apply typical ~3.5% Azuro V3 pool margin on sharp fair odds as realistic indicative quote
                    val indicativeAzuroOdds = (out.fairDecimalOdds * 0.965).coerceAtLeast(1.02)
                    AzuroOutcome(
                        outcomeId = "bridge_${idx + 1}",
                        label = out.name,
                        decimalOdds = indicativeAzuroOdds,
                        conditionId = "bridge_${card.eventId}",
                        marketLabel = h2h.marketLabel,
                        sharpFairOdds = out.fairDecimalOdds
                    )
                }
                AzuroMarketCard(
                    gameId = "bridge_${card.eventId}",
                    title = card.matchTitle,
                    league = card.leagueName,
                    sportGuess = card.sport,
                    startsAtEpochMs = card.commenceTimeEpochMs,
                    outcomes = outcomes,
                    dappUrl = eventSearchUrl,
                    isLiveAzuroFeed = false,
                    sourceNote = "Bookmaker.xyz Direct · Fair-Ref (0% HR porez)"
                )
            }
        }
    }

    /**
     * Fetches active Azuro Polygon USDT games & live conditions/outcomes.
     * Supports `sport == null` for "Svi sportovi" (fetches across all active sports!).
     */
    suspend fun fetchActivePolygonGames(
        apiBaseUrl: String,
        frontendBaseUrl: String,
        sport: SportType?
    ): Result<AzuroFeedResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = apiBaseUrl.trim().trimEnd('/').ifBlank { "https://api.onchainfeed.org/api/v1/public" }
            val cleanFrontend = frontendBaseUrl.trim().trimEnd('/').ifBlank { "https://bookmaker.xyz" }
            val sportSlugParam = when (sport) {
                SportType.FOOTBALL -> "&sportSlug=football"
                SportType.NBA -> "&sportSlug=basketball"
                SportType.NHL -> "&sportSlug=ice-hockey"
                SportType.NFL -> "&sportSlug=american-football"
                SportType.TENNIS -> "&sportSlug=tennis"
                null -> ""
            }
            val url = "$cleanBase/market-manager/games-by-filters" +
                "?environment=PolygonUSDT&gameState=Prematch$sportSlugParam" +
                "&orderBy=startsAt&orderDirection=asc&perPage=25&page=1"

            val (code, raw) = executeGetRaw(url)
            if (code == 404 || code == 403 || code == 451) {
                return@runCatching AzuroFeedResponse(
                    games = emptyList(),
                    isGeoBlocked = true,
                    infoMessage = "Azuro live feed (api.onchainfeed.org) vratio je HTTP $code — najčešće geo-blokada za HR/EU IP. Uključi VPN za live Azuro on-chain kvote ili koristi Bookmaker.xyz listić ispod (MetaMask / Phantom)."
                )
            }
            if (code !in 200..299) {
                error("Azuro feed HTTP $code.")
            }

            val root = json.parseToJsonElement(raw).jsonObject
            val gamesArr = root["games"]?.jsonArray ?: return@runCatching AzuroFeedResponse(emptyList())

            val parsedGameIds = mutableListOf<String>()
            val rawGames = mutableListOf<JsonObject>()
            for (gEl in gamesArr) {
                val gObj = gEl.jsonObject
                val gid = gObj["gameId"]?.jsonPrimitive?.contentOrNull
                    ?: gObj["id"]?.jsonPrimitive?.contentOrNull
                    ?: continue
                parsedGameIds.add(gid)
                rawGames.add(gObj)
            }

            // Step 2: Fetch live conditions & outcomes in batch via @azuro-org/toolkit V3 endpoint
            val conditionsByGame = fetchConditionsByGameIds(cleanBase, parsedGameIds)

            val cards = rawGames.mapNotNull { g ->
                val gameId = g["gameId"]?.jsonPrimitive?.contentOrNull
                    ?: g["id"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val participants = g["participants"]?.jsonArray?.mapNotNull {
                    it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                }.orEmpty()
                val title = g["title"]?.jsonPrimitive?.contentOrNull
                    ?: if (participants.size >= 2) "${participants[0]} vs ${participants[1]}" else "Azuro Match"
                val league = g["league"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                    ?: sport?.displayName ?: "Azuro"
                val sportSlug = g["sport"]?.jsonObject?.get("slug")?.jsonPrimitive?.contentOrNull.orEmpty()
                val sportGuess = sport ?: mapAzuroSlugToSport(sportSlug)
                val startsAtSec = g["startsAt"]?.jsonPrimitive?.longOrNull ?: (System.currentTimeMillis() / 1000L)

                val inlineConds = g["conditions"]?.jsonArray?.map { it.jsonObject }.orEmpty()
                val batchConds = conditionsByGame[gameId].orEmpty()
                val allConds = (batchConds + inlineConds)

                val outcomes = extractPrimaryOutcomes(allConds, participants)
                if (outcomes.isEmpty()) return@mapNotNull null

                AzuroMarketCard(
                    gameId = gameId,
                    title = title,
                    league = league,
                    sportGuess = sportGuess,
                    startsAtEpochMs = startsAtSec * 1000L,
                    outcomes = outcomes,
                    dappUrl = "$cleanFrontend/polygon/event/$gameId",
                    isLiveAzuroFeed = true,
                    sourceNote = "Azuro V3 Live · Polygon USDT (0% porez)"
                )
            }

            AzuroFeedResponse(
                games = cards,
                isGeoBlocked = false,
                infoMessage = if (cards.isEmpty()) "Trenutno nema aktivnih prematch Azuro tržišta za odabrani filter." else null
            )
        }
    }

    /**
     * Queries Azuro V3 /bet/calculation for exact live combo/single odds and max USDT stake.
     */
    suspend fun calculateBetSlip(
        apiBaseUrl: String,
        legs: List<AzuroSlipLeg>
    ): AzuroSlipQuote = withContext(Dispatchers.IO) {
        val localCombined = legs.fold(1.0) { acc, leg -> acc * leg.decimalOdds }
        val realLegs = legs.filter { it.conditionId.isNotBlank() && !it.conditionId.startsWith("bridge_") }
        if (realLegs.size != legs.size || realLegs.isEmpty()) {
            return@withContext AzuroSlipQuote(combinedOdds = localCombined, maxBetUsdt = null, fromLiveRelayer = false)
        }
        runCatching {
            val cleanBase = apiBaseUrl.trim().trimEnd('/').ifBlank { "https://api.onchainfeed.org/api/v1/public" }
            val payload = buildJsonObject {
                put("environment", "PolygonUSDT")
                put(
                    "selections",
                    buildJsonArray {
                        realLegs.forEach { leg ->
                            add(
                                buildJsonObject {
                                    put("conditionId", leg.conditionId)
                                    put("outcomeId", leg.outcomeId)
                                }
                            )
                        }
                    }
                )
            }.toString()

            val (code, raw) = executePostRaw("$cleanBase/bet/calculation", payload)
            if (code !in 200..299) {
                return@runCatching AzuroSlipQuote(combinedOdds = localCombined, maxBetUsdt = null, fromLiveRelayer = false)
            }
            val obj = json.parseToJsonElement(raw).jsonObject
            val maxBet = obj["maxBet"]?.jsonPrimitive?.doubleOrNull
                ?: obj["maxBet"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            val odds = obj["odds"]?.jsonPrimitive?.doubleOrNull
                ?: obj["odds"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                ?: localCombined
            AzuroSlipQuote(
                combinedOdds = odds.coerceAtLeast(1.01),
                maxBetUsdt = maxBet,
                fromLiveRelayer = true
            )
        }.getOrDefault(AzuroSlipQuote(combinedOdds = localCombined, maxBetUsdt = null, fromLiveRelayer = false))
    }

    private fun fetchConditionsByGameIds(
        cleanBase: String,
        gameIds: List<String>
    ): Map<String, List<JsonObject>> {
        if (gameIds.isEmpty()) return emptyMap()
        return runCatching {
            val payload = buildJsonObject {
                put("environment", "PolygonUSDT")
                put("gameIds", buildJsonArray { gameIds.take(25).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            }.toString()
            val (code, raw) = executePostRaw("$cleanBase/market-manager/conditions-by-game-ids", payload)
            if (code !in 200..299) return@runCatching emptyMap()
            val parsed = json.parseToJsonElement(raw)
            val arr = when {
                parsed is JsonObject && parsed["conditions"] != null -> parsed["conditions"]!!.jsonArray
                parsed is JsonObject && parsed["data"] != null -> parsed["data"]!!.jsonArray
                else -> parsed.jsonArray
            }
            arr.map { it.jsonObject }.groupBy { cond ->
                cond["gameId"]?.jsonPrimitive?.contentOrNull
                    ?: cond["game"]?.jsonObject?.get("gameId")?.jsonPrimitive?.contentOrNull
                    ?: ""
            }
        }.getOrDefault(emptyMap())
    }

    private fun extractPrimaryOutcomes(
        conditions: List<JsonObject>,
        participants: List<String>
    ): List<AzuroOutcome> {
        val homeName = participants.getOrNull(0) ?: "Home (1)"
        val awayName = participants.getOrNull(1) ?: "Away (2)"
        val collected = mutableListOf<AzuroOutcome>()

        for (cond in conditions.take(3)) {
            val state = cond["state"]?.jsonPrimitive?.contentOrNull ?: cond["status"]?.jsonPrimitive?.contentOrNull ?: "Active"
            if (state.equals("Stopped", true) || state.equals("Canceled", true) || state.equals("Resolved", true)) continue
            val condId = cond["conditionId"]?.jsonPrimitive?.contentOrNull
                ?: cond["id"]?.jsonPrimitive?.contentOrNull
                ?: ""
            val outcomesArr = cond["outcomes"]?.jsonArray ?: continue
            val mapped = outcomesArr.mapNotNull { oEl ->
                val o = oEl.jsonObject
                val oid = o["outcomeId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val rawOdds = o["currentOdds"]?.jsonPrimitive?.doubleOrNull
                    ?: o["currentOdds"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    ?: o["odds"]?.jsonPrimitive?.doubleOrNull
                    ?: o["odds"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    ?: return@mapNotNull null
                if (rawOdds <= 1.005) return@mapNotNull null
                val label = o["title"]?.jsonPrimitive?.contentOrNull
                    ?: mapAzuroOutcomeIdToLabel(oid, homeName, awayName)
                val marketLabel = mapAzuroOutcomeIdToMarket(oid)
                AzuroOutcome(
                    outcomeId = oid,
                    label = label,
                    decimalOdds = rawOdds,
                    conditionId = condId,
                    marketLabel = marketLabel
                )
            }
            if (mapped.size in 2..3) {
                collected.addAll(mapped)
                if (collected.size >= 3) break
            }
        }
        return collected.distinctBy { "${it.conditionId}_${it.outcomeId}" }.take(6)
    }

    private fun mapAzuroOutcomeIdToLabel(outcomeId: String, home: String, away: String): String = when (outcomeId) {
        "29", "1" -> home
        "30", "2" -> "Draw (X)"
        "31", "3" -> away
        "27" -> "BTTS Yes"
        "28" -> "BTTS No"
        "21" -> "Over 2.5"
        "22" -> "Under 2.5"
        "10001" -> "1X"
        "10002" -> "12"
        "10003" -> "X2"
        else -> "Pick #$outcomeId"
    }

    private fun mapAzuroOutcomeIdToMarket(outcomeId: String): String = when (outcomeId) {
        "29", "30", "31", "1", "2", "3" -> "Full Time (1X2 / ML)"
        "27", "28" -> "Both Teams To Score"
        "21", "22" -> "Total Goals (O/U)"
        "10001", "10002", "10003" -> "Double Chance"
        else -> "Azuro Market"
    }

    private fun mapAzuroSlugToSport(slug: String): SportType? = when {
        slug.contains("football", true) && !slug.contains("american", true) -> SportType.FOOTBALL
        slug.contains("soccer", true) -> SportType.FOOTBALL
        slug.contains("basketball", true) -> SportType.NBA
        slug.contains("hockey", true) -> SportType.NHL
        slug.contains("american-football", true) -> SportType.NFL
        slug.contains("tennis", true) -> SportType.TENNIS
        else -> null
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
                "Spoji svoju javnu MetaMask Polygon 0x adresu u Walletu za sinkronizaciju Azuro oklada."
            }
            val cleanBase = apiBaseUrl.trim().trimEnd('/').ifBlank { "https://api.onchainfeed.org/api/v1/public" }
            val url = "$cleanBase/bet/orders/bettor/$cleanAddr?environment=PolygonUSDT"
            val (code, raw) = executeGetRaw(url)
            if (code == 404 || code == 403 || code == 451) {
                error("Azuro API je vratio HTTP $code (geo-blokada — uključi VPN ili sinkroniziraj nakon spajanja).")
            }
            if (code !in 200..299) {
                error("Azuro bets HTTP $code.")
            }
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
                val gameObj = firstSel?.get("game")?.jsonObject
                val matchTitle = gameObj?.get("title")?.jsonPrimitive?.contentOrNull
                    ?: "Azuro On-Chain Bet #${orderId.takeLast(6)}"
                val sportSlug = gameObj?.get("sport")?.jsonObject?.get("slug")?.jsonPrimitive?.contentOrNull.orEmpty()
                val detectedSport = mapAzuroSlugToSport(sportSlug) ?: SportType.FOOTBALL
                val outcomeLabel = firstSel?.get("outcomeName")?.jsonPrimitive?.contentOrNull ?: "Azuro Pick"

                BetRecord(
                    matchName = matchTitle,
                    sport = detectedSport,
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

    private fun executeGetRaw(url: String): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 BetterPlaceBet/4.1")
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            return resp.code to resp.body?.string().orEmpty()
        }
    }

    private fun executePostRaw(url: String, jsonBody: String): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA))
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 BetterPlaceBet/4.1")
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            return resp.code to resp.body?.string().orEmpty()
        }
    }
}

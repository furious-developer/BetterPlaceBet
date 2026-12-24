package com.betterplacebet.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import retrofit2.http.GET
import retrofit2.http.Query

@Serializable
data class GammaMarketDto(
    val id: String = "",
    val question: String = "",
    val outcomes: JsonElement? = null,
    val outcomePrices: JsonElement? = null,
    val clobTokenIds: JsonElement? = null,
    val volumeNum: Double? = null,
    val liquidityNum: Double? = null,
    val active: Boolean = true,
    val closed: Boolean = false
)

@Serializable
data class GammaEventDto(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
    val endDate: String? = null,
    val volume: Double? = null,
    val liquidity: Double? = null,
    val active: Boolean = true,
    val closed: Boolean = false,
    val markets: List<GammaMarketDto> = emptyList()
)

@Serializable
data class ClobOrderLevelDto(
    val price: String = "0",
    val size: String = "0"
)

@Serializable
data class ClobOrderBookDto(
    val market: String? = null,
    @SerialName("asset_id") val assetId: String? = null,
    val bids: List<ClobOrderLevelDto> = emptyList(),
    val asks: List<ClobOrderLevelDto> = emptyList()
)

interface PolymarketGammaService {
    @GET("events")
    suspend fun getActiveSportsEvents(
        @Query("active") active: Boolean = true,
        @Query("closed") closed: Boolean = false,
        @Query("tag_slug") tagSlug: String = "sports",
        @Query("limit") limit: Int = 50,
        @Query("order") order: String = "volume",
        @Query("ascending") ascending: Boolean = false
    ): List<GammaEventDto>

    @GET("events")
    suspend fun getAllActiveEvents(
        @Query("active") active: Boolean = true,
        @Query("closed") closed: Boolean = false,
        @Query("limit") limit: Int = 80,
        @Query("order") order: String = "volume",
        @Query("ascending") ascending: Boolean = false
    ): List<GammaEventDto>
}

interface PolymarketClobService {
    @GET("book")
    suspend fun getOrderBook(
        @Query("token_id") tokenId: String
    ): ClobOrderBookDto
}

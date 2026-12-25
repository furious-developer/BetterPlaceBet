package com.betterplacebet.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class OddsOutcomeDto(
    val name: String = "",
    val price: Double = 0.0,
    val point: Double? = null,
    val description: String? = null
)

@Serializable
data class OddsMarketDto(
    val key: String = "",
    @SerialName("last_update") val lastUpdate: String? = null,
    val outcomes: List<OddsOutcomeDto> = emptyList()
)

@Serializable
data class OddsBookmakerDto(
    val key: String = "",
    val title: String = "",
    @SerialName("last_update") val lastUpdate: String? = null,
    val markets: List<OddsMarketDto> = emptyList()
)

@Serializable
data class OddsEventDto(
    val id: String = "",
    @SerialName("sport_key") val sportKey: String = "",
    @SerialName("sport_title") val sportTitle: String = "",
    @SerialName("commence_time") val commenceTime: String = "",
    @SerialName("home_team") val homeTeam: String = "",
    @SerialName("away_team") val awayTeam: String = "",
    val bookmakers: List<OddsBookmakerDto> = emptyList()
)

@Serializable
data class OddsSportDto(
    val key: String = "",
    val group: String = "",
    val title: String = "",
    val description: String = "",
    val active: Boolean = false,
    @SerialName("has_outrights") val hasOutrights: Boolean = false
)

interface OddsApiService {
    /** Free endpoint on The Odds API (consumes 0 monthly quota!) */
    @GET("sports")
    suspend fun getActiveSports(
        @Query("apiKey") apiKey: String
    ): Response<List<OddsSportDto>>

    @GET("sports/{sport}/odds")
    suspend fun getSportOdds(
        @Path("sport") sportKey: String,
        @Query("apiKey") apiKey: String,
        @Query("regions") regions: String = "eu,uk,us",
        @Query("markets") markets: String = "h2h,spreads,totals",
        @Query("oddsFormat") oddsFormat: String = "decimal",
        @Query("dateFormat") dateFormat: String = "iso",
        @Query("commenceTimeFrom") commenceTimeFrom: String? = null,
        @Query("commenceTimeTo") commenceTimeTo: String? = null
    ): Response<List<OddsEventDto>>

    @GET("sports/{sport}/events/{eventId}/odds")
    suspend fun getEventOdds(
        @Path("sport") sportKey: String,
        @Path("eventId") eventId: String,
        @Query("apiKey") apiKey: String,
        @Query("regions") regions: String = "eu,us",
        @Query("markets") markets: String,
        @Query("oddsFormat") oddsFormat: String = "decimal",
        @Query("dateFormat") dateFormat: String = "iso"
    ): Response<OddsEventDto>
}

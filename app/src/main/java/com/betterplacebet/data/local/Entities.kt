package com.betterplacebet.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.betterplacebet.domain.model.BetRecord
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.ChatMessage
import com.betterplacebet.domain.model.SportType
import kotlinx.serialization.Serializable

@Entity(
    tableName = "cached_events",
    indices = [Index(value = ["sport", "isPropOrNiche", "commenceTimeEpochMs"])]
)
@Serializable
data class CachedEventEntity(
    @PrimaryKey val eventId: String,
    val sport: String,
    val isPropOrNiche: Boolean,
    val leagueName: String,
    val homeTeam: String,
    val awayTeam: String,
    val commenceTimeEpochMs: Long,
    val fetchedAtEpochMs: Long,
    val sharpSourceName: String,
    val rawBookmakersJson: String
)

@Entity(
    tableName = "odds_snapshots",
    indices = [Index(value = ["eventId", "marketKey", "outcomeKey", "recordedAtEpochMs"])]
)
@Serializable
data class OddsSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: String,
    val marketKey: String,
    val outcomeKey: String,
    val sharpBookmaker: String,
    val rawOdds: Double,
    val recordedAtEpochMs: Long
)

@Entity(tableName = "cached_polymarket")
@Serializable
data class CachedPolymarketEntity(
    @PrimaryKey val id: String,
    val slug: String,
    val title: String,
    val question: String,
    val sportGuess: String?,
    val endDateEpochMs: Long?,
    val volumeUsd: Double,
    val liquidityUsd: Double,
    val outcomesJson: String,
    val fetchedAtEpochMs: Long
)

@Entity(
    tableName = "bets",
    indices = [Index(value = ["status"]), Index(value = ["bookmaker"]), Index(value = ["createdAtMs"])]
)
@Serializable
data class BetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val matchName: String,
    val sport: String,
    val market: String,
    val selection: String,
    val bookmaker: String,
    val stakeEur: Double,
    val rawOdds: Double,
    val netEffectiveOdds: Double,
    val hrMtApplied: Boolean,
    val hrTaxApplied: Boolean,
    val sharpFairOddsAtPlacement: Double? = null,
    val closingSharpOdds: Double? = null,
    val evPercentAtPlacement: Double? = null,
    val status: String,
    val notes: String = "",
    val createdAtMs: Long,
    val settledAtMs: Long? = null
) {
    fun toDomain(): BetRecord = BetRecord(
        id = id,
        matchName = matchName,
        sport = runCatching { SportType.valueOf(sport) }.getOrDefault(SportType.FOOTBALL),
        market = market,
        selection = selection,
        bookmaker = runCatching { BookmakerVenue.valueOf(bookmaker) }.getOrDefault(BookmakerVenue.SUPERSPORT),
        stakeEur = stakeEur,
        rawOdds = rawOdds,
        netEffectiveOdds = netEffectiveOdds,
        hrMtApplied = hrMtApplied,
        hrTaxApplied = hrTaxApplied,
        sharpFairOddsAtPlacement = sharpFairOddsAtPlacement,
        closingSharpOdds = closingSharpOdds,
        evPercentAtPlacement = evPercentAtPlacement,
        status = runCatching { BetStatus.valueOf(status) }.getOrDefault(BetStatus.PENDING),
        notes = notes,
        createdAtMs = createdAtMs,
        settledAtMs = settledAtMs
    )

    companion object {
        fun fromDomain(record: BetRecord): BetEntity = BetEntity(
            id = record.id,
            matchName = record.matchName,
            sport = record.sport.name,
            market = record.market,
            selection = record.selection,
            bookmaker = record.bookmaker.name,
            stakeEur = record.stakeEur,
            rawOdds = record.rawOdds,
            netEffectiveOdds = record.netEffectiveOdds,
            hrMtApplied = record.hrMtApplied,
            hrTaxApplied = record.hrTaxApplied,
            sharpFairOddsAtPlacement = record.sharpFairOddsAtPlacement,
            closingSharpOdds = record.closingSharpOdds,
            evPercentAtPlacement = record.evPercentAtPlacement,
            status = record.status.name,
            notes = record.notes,
            createdAtMs = record.createdAtMs,
            settledAtMs = record.settledAtMs
        )
    }
}

@Entity(
    tableName = "chat_messages",
    indices = [Index(value = ["sessionKey", "timestampMs"])]
)
@Serializable
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionKey: String,
    val role: String,
    val content: String,
    val providerLabel: String = "",
    val webSearchUsed: Boolean = false,
    val timestampMs: Long
) {
    fun toDomain(): ChatMessage = ChatMessage(
        id = id,
        sessionKey = sessionKey,
        role = role,
        content = content,
        providerLabel = providerLabel,
        webSearchUsed = webSearchUsed,
        timestampMs = timestampMs
    )

    companion object {
        fun fromDomain(msg: ChatMessage): ChatMessageEntity = ChatMessageEntity(
            id = msg.id,
            sessionKey = msg.sessionKey,
            role = msg.role,
            content = msg.content,
            providerLabel = msg.providerLabel,
            webSearchUsed = msg.webSearchUsed,
            timestampMs = msg.timestampMs
        )
    }
}

@Entity(tableName = "pinned_watchlist")
@Serializable
data class PinnedWatchlistEntity(
    @PrimaryKey val eventId: String,
    val sport: String,
    val leagueKey: String,
    val matchTitle: String,
    val homeTeam: String,
    val awayTeam: String,
    val commenceTimeEpochMs: Long,
    val pinnedAtMs: Long,
    val lastKnownScore: String = "",
    val lastSharpOddsHome: Double? = null
)

@Entity(
    tableName = "live_tape_points",
    indices = [Index(value = ["eventId", "timestampMs"])]
)
@Serializable
data class LiveTapePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: String,
    val timestampMs: Long,
    val clockLabel: String,
    val homeScore: String,
    val awayScore: String,
    val sharpOddsHome: Double,
    val sharpOddsDraw: Double? = null,
    val sharpOddsAway: Double,
    val polymarketHomePrice: Double? = null,
    val eventNote: String = ""
) {
    fun toDomain(): com.betterplacebet.domain.model.LiveTapePoint =
        com.betterplacebet.domain.model.LiveTapePoint(
            id = id,
            eventId = eventId,
            timestampMs = timestampMs,
            clockLabel = clockLabel,
            homeScore = homeScore,
            awayScore = awayScore,
            sharpOddsHome = sharpOddsHome,
            sharpOddsDraw = sharpOddsDraw,
            sharpOddsAway = sharpOddsAway,
            polymarketHomePrice = polymarketHomePrice,
            eventNote = eventNote
        )
}

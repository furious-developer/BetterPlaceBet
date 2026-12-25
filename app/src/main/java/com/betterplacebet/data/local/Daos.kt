package com.betterplacebet.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Query("SELECT * FROM cached_events WHERE sport = :sport AND isPropOrNiche = :isPropOrNiche ORDER BY commenceTimeEpochMs ASC")
    fun observeEvents(sport: String, isPropOrNiche: Boolean): Flow<List<CachedEventEntity>>

    @Query("SELECT * FROM cached_events WHERE isPropOrNiche = :isPropOrNiche ORDER BY commenceTimeEpochMs ASC")
    fun observeAllEventsByProp(isPropOrNiche: Boolean): Flow<List<CachedEventEntity>>

    @Query("SELECT * FROM cached_events ORDER BY commenceTimeEpochMs ASC")
    fun observeAllEvents(): Flow<List<CachedEventEntity>>

    @Query("SELECT * FROM cached_events WHERE sport = :sport AND isPropOrNiche = :isPropOrNiche ORDER BY commenceTimeEpochMs ASC")
    suspend fun getEventsSync(sport: String, isPropOrNiche: Boolean): List<CachedEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(events: List<CachedEventEntity>)

    @Query("DELETE FROM cached_events WHERE sport = :sport AND isPropOrNiche = :isPropOrNiche")
    suspend fun clearSportEvents(sport: String, isPropOrNiche: Boolean)

    @Query("DELETE FROM cached_events WHERE sport = :sport AND isPropOrNiche = 1 AND eventId NOT LIKE '%_props'")
    suspend fun clearSportNicheExcludingProps(sport: String)

    @Query("SELECT * FROM cached_events ORDER BY commenceTimeEpochMs ASC")
    suspend fun getAllEventsSync(): List<CachedEventEntity>

    @Query("DELETE FROM cached_events WHERE commenceTimeEpochMs < :cutoffMs")
    suspend fun pruneExpired(cutoffMs: Long)
}

@Dao
interface OddsSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(snapshots: List<OddsSnapshotEntity>)

    @Query("SELECT * FROM odds_snapshots WHERE eventId IN (:eventIds) ORDER BY recordedAtEpochMs ASC")
    suspend fun getSnapshotsForEvents(eventIds: List<String>): List<OddsSnapshotEntity>

    @Query("SELECT * FROM odds_snapshots ORDER BY recordedAtEpochMs ASC")
    suspend fun getAllSnapshots(): List<OddsSnapshotEntity>

    @Query("DELETE FROM odds_snapshots")
    suspend fun clearAll()

    @Query("DELETE FROM odds_snapshots WHERE recordedAtEpochMs < :cutoffMs")
    suspend fun pruneOldSnapshots(cutoffMs: Long)
}

@Dao
interface PolymarketDao {
    @Query("SELECT * FROM cached_polymarket ORDER BY volumeUsd DESC")
    fun observeAll(): Flow<List<CachedPolymarketEntity>>

    @Query("SELECT * FROM cached_polymarket ORDER BY volumeUsd DESC")
    suspend fun getAllSync(): List<CachedPolymarketEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(events: List<CachedPolymarketEntity>)

    @Query("DELETE FROM cached_polymarket")
    suspend fun clearAll()
}

@Dao
interface BetDao {
    @Query("SELECT * FROM bets ORDER BY createdAtMs DESC")
    fun observeAllBets(): Flow<List<BetEntity>>

    @Query("SELECT * FROM bets ORDER BY createdAtMs DESC")
    suspend fun getAllBetsSync(): List<BetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bet: BetEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(bets: List<BetEntity>)

    @Update
    suspend fun update(bet: BetEntity)

    @Query("UPDATE bets SET status = :status, settledAtMs = :settledAtMs WHERE id = :betId")
    suspend fun updateStatus(betId: Long, status: String, settledAtMs: Long?)

    @Query("UPDATE bets SET closingSharpOdds = :closingOdds WHERE id = :betId")
    suspend fun updateClosingOdds(betId: Long, closingOdds: Double)

    @Query("DELETE FROM bets WHERE id = :betId")
    suspend fun deleteById(betId: Long)

    @Query("DELETE FROM bets")
    suspend fun clearAll()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE sessionKey = :sessionKey ORDER BY timestampMs ASC")
    fun observeSession(sessionKey: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionKey = :sessionKey ORDER BY timestampMs ASC")
    suspend fun getSessionMessagesSync(sessionKey: String): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY timestampMs ASC")
    suspend fun getAllMessagesSync(): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ChatMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<ChatMessageEntity>)

    @Query("DELETE FROM chat_messages WHERE sessionKey = :sessionKey")
    suspend fun clearSession(sessionKey: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface WatchlistDao {
    @Query("SELECT * FROM pinned_watchlist ORDER BY commenceTimeEpochMs ASC")
    fun observeAll(): Flow<List<PinnedWatchlistEntity>>

    @Query("SELECT * FROM pinned_watchlist ORDER BY commenceTimeEpochMs ASC")
    suspend fun getAllSync(): List<PinnedWatchlistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PinnedWatchlistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PinnedWatchlistEntity>)

    @Query("DELETE FROM pinned_watchlist WHERE eventId = :eventId")
    suspend fun remove(eventId: String)

    @Query("DELETE FROM pinned_watchlist")
    suspend fun clearAll()

    @Query("UPDATE pinned_watchlist SET lastKnownScore = :score, lastSharpOddsHome = :oddsHome WHERE eventId = :eventId")
    suspend fun updateLiveSnapshot(eventId: String, score: String, oddsHome: Double?)
}

@Dao
interface LiveTapeDao {
    @Query("SELECT * FROM live_tape_points WHERE eventId = :eventId ORDER BY timestampMs ASC")
    fun observeForEvent(eventId: String): Flow<List<LiveTapePointEntity>>

    @Query("SELECT * FROM live_tape_points WHERE eventId = :eventId ORDER BY timestampMs ASC")
    suspend fun getForEventSync(eventId: String): List<LiveTapePointEntity>

    @Query("SELECT * FROM live_tape_points ORDER BY timestampMs ASC")
    suspend fun getAllSync(): List<LiveTapePointEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(point: LiveTapePointEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(points: List<LiveTapePointEntity>)

    @Query("DELETE FROM live_tape_points")
    suspend fun clearAll()

    @Query("DELETE FROM live_tape_points WHERE timestampMs < :cutoffMs")
    suspend fun pruneOld(cutoffMs: Long)
}

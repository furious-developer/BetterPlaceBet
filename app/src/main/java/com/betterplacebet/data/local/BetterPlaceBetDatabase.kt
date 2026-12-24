package com.betterplacebet.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CachedEventEntity::class,
        OddsSnapshotEntity::class,
        CachedPolymarketEntity::class,
        BetEntity::class,
        ChatMessageEntity::class,
        PinnedWatchlistEntity::class,
        LiveTapePointEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class BetterPlaceBetDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao
    abstract fun oddsSnapshotDao(): OddsSnapshotDao
    abstract fun polymarketDao(): PolymarketDao
    abstract fun betDao(): BetDao
    abstract fun chatDao(): ChatDao
    abstract fun watchlistDao(): WatchlistDao
    abstract fun liveTapeDao(): LiveTapeDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pinned_watchlist` (
                        `eventId` TEXT NOT NULL,
                        `sport` TEXT NOT NULL,
                        `leagueKey` TEXT NOT NULL,
                        `matchTitle` TEXT NOT NULL,
                        `homeTeam` TEXT NOT NULL,
                        `awayTeam` TEXT NOT NULL,
                        `commenceTimeEpochMs` INTEGER NOT NULL,
                        `pinnedAtMs` INTEGER NOT NULL,
                        `lastKnownScore` TEXT NOT NULL,
                        `lastSharpOddsHome` REAL,
                        PRIMARY KEY(`eventId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `live_tape_points` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `eventId` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `clockLabel` TEXT NOT NULL,
                        `homeScore` TEXT NOT NULL,
                        `awayScore` TEXT NOT NULL,
                        `sharpOddsHome` REAL NOT NULL,
                        `sharpOddsDraw` REAL,
                        `sharpOddsAway` REAL NOT NULL,
                        `polymarketHomePrice` REAL,
                        `eventNote` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_live_tape_points_eventId_timestampMs` ON `live_tape_points` (`eventId`, `timestampMs`)"
                )
            }
        }
    }
}

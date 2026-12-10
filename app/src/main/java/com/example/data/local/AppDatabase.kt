package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaItemEntity::class,
        MediaServerEntity::class,
        HostProfileEntity::class,
        WatchSessionEntity::class,
        VirtualChannelEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun mediaServerDao(): MediaServerDao
    abstract fun hostProfileDao(): HostProfileDao
    abstract fun watchSessionDao(): WatchSessionDao
    abstract fun virtualChannelDao(): VirtualChannelDao

    companion object {
        const val DB_NAME = "lootstream_media.db"

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN castCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN director TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN imdbId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN metadataFetchedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN subtitleUrl TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN offlineFilePath TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN offlineSubtitlePath TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN downloadedBytes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN downloadedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN contentRating TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `host_profiles` (
                        `compositeKey` TEXT NOT NULL,
                        `serverId` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `maxRating` TEXT NOT NULL DEFAULT 'NC-17',
                        `avatarColorHex` TEXT NOT NULL DEFAULT '#00E5FF',
                        `isDefault` INTEGER NOT NULL DEFAULT 0,
                        `isActiveOnHost` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`compositeKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `watch_sessions` (
                        `id` TEXT NOT NULL,
                        `mediaId` TEXT NOT NULL,
                        `serverId` TEXT,
                        `profileKey` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `profileName` TEXT NOT NULL,
                        `mediaTitle` TEXT NOT NULL,
                        `mediaType` TEXT NOT NULL DEFAULT 'VIDEO',
                        `genresCsv` TEXT NOT NULL DEFAULT '',
                        `watchedMs` INTEGER NOT NULL DEFAULT 0,
                        `startedAtMs` INTEGER NOT NULL DEFAULT 0,
                        `recordedAtMs` INTEGER NOT NULL DEFAULT 0,
                        `hourOfDay` INTEGER NOT NULL DEFAULT 0,
                        `dayOfWeek` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_sessions_profileKey` ON `watch_sessions` (`profileKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_sessions_recordedAtMs` ON `watch_sessions` (`recordedAtMs`)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_servers ADD COLUMN remoteUrl TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `virtual_channels` (
                        `id` TEXT NOT NULL,
                        `channelNumber` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `tagline` TEXT NOT NULL DEFAULT '',
                        `accentColorHex` TEXT NOT NULL DEFAULT '#00E5FF',
                        `scheduleMode` TEXT NOT NULL DEFAULT 'SHUFFLE',
                        `mediaTypesCsv` TEXT NOT NULL DEFAULT '',
                        `genreFilter` TEXT NOT NULL DEFAULT '',
                        `favoritesOnly` INTEGER NOT NULL DEFAULT 0,
                        `seed` INTEGER NOT NULL DEFAULT 101,
                        `epochMs` INTEGER NOT NULL DEFAULT 1704067200000,
                        `isAutoGenerated` INTEGER NOT NULL DEFAULT 1,
                        `autoSlug` TEXT NOT NULL DEFAULT '',
                        `isPinned` INTEGER NOT NULL DEFAULT 0,
                        `createdAtMs` INTEGER NOT NULL DEFAULT 0,
                        `updatedAtMs` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                ).addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                    .fallbackToDestructiveMigration(true)
                    .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            db.execSQL("PRAGMA synchronous = NORMAL")
                            db.execSQL("PRAGMA temp_store = MEMORY")
                            db.execSQL("PRAGMA cache_size = -2000")
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }

        fun vacuumAndCompact(context: Context) {
            runCatching {
                val db = getInstance(context)
                val writableDb = db.openHelper.writableDatabase
                writableDb.execSQL("PRAGMA wal_checkpoint(TRUNCATE)")
                writableDb.execSQL("VACUUM")
            }
        }
    }
}

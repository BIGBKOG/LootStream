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
        VirtualChannelEntity::class,
        IptvSourceEntity::class,
        IptvChannelEntity::class,
        EpgProgramEntity::class,
        DvrRecordingEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun mediaServerDao(): MediaServerDao
    abstract fun hostProfileDao(): HostProfileDao
    abstract fun watchSessionDao(): WatchSessionDao
    abstract fun virtualChannelDao(): VirtualChannelDao
    abstract fun iptvSourceDao(): IptvSourceDao
    abstract fun iptvChannelDao(): IptvChannelDao
    abstract fun epgProgramDao(): EpgProgramDao
    abstract fun dvrRecordingDao(): DvrRecordingDao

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

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `iptv_sources` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `m3uUriOrUrl` TEXT NOT NULL DEFAULT '',
                        `xmltvUriOrUrl` TEXT NOT NULL DEFAULT '',
                        `deviceId` TEXT NOT NULL DEFAULT '',
                        `modelNumber` TEXT NOT NULL DEFAULT '',
                        `baseUrl` TEXT NOT NULL DEFAULT '',
                        `tunerCount` INTEGER NOT NULL DEFAULT 0,
                        `channelCount` INTEGER NOT NULL DEFAULT 0,
                        `epgProgramCount` INTEGER NOT NULL DEFAULT 0,
                        `lastSyncedAtMs` INTEGER NOT NULL DEFAULT 0,
                        `isEnabled` INTEGER NOT NULL DEFAULT 1,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `iptv_channels` (
                        `id` TEXT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `channelNumber` TEXT NOT NULL DEFAULT '',
                        `name` TEXT NOT NULL,
                        `streamUrl` TEXT NOT NULL,
                        `logoUrl` TEXT NOT NULL DEFAULT '',
                        `groupTitle` TEXT NOT NULL DEFAULT 'Live TV',
                        `tvgId` TEXT NOT NULL DEFAULT '',
                        `tvgName` TEXT NOT NULL DEFAULT '',
                        `isHd` INTEGER NOT NULL DEFAULT 0,
                        `isFavorite` INTEGER NOT NULL DEFAULT 0,
                        `sourceType` TEXT NOT NULL DEFAULT 'M3U_FILE',
                        `userAgent` TEXT NOT NULL DEFAULT '',
                        `referer` TEXT NOT NULL DEFAULT '',
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_iptv_channels_sourceId` ON `iptv_channels` (`sourceId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `iptv_epg_programs` (
                        `id` TEXT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `channelTvgId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT NOT NULL DEFAULT '',
                        `description` TEXT NOT NULL DEFAULT '',
                        `category` TEXT NOT NULL DEFAULT '',
                        `startTimeMs` INTEGER NOT NULL,
                        `endTimeMs` INTEGER NOT NULL,
                        `iconUrl` TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_iptv_epg_programs_sourceId` ON `iptv_epg_programs` (`sourceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_iptv_epg_programs_channelTvgId_startTimeMs` ON `iptv_epg_programs` (`channelTvgId`, `startTimeMs`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dvr_recordings` (
                        `id` TEXT NOT NULL,
                        `channelId` TEXT NOT NULL,
                        `channelName` TEXT NOT NULL,
                        `channelNumber` TEXT NOT NULL DEFAULT '',
                        `streamUrl` TEXT NOT NULL,
                        `programTitle` TEXT NOT NULL,
                        `programSubtitle` TEXT NOT NULL DEFAULT '',
                        `startTimeMs` INTEGER NOT NULL,
                        `endTimeMs` INTEGER NOT NULL,
                        `actualStartMs` INTEGER NOT NULL DEFAULT 0,
                        `actualEndMs` INTEGER NOT NULL DEFAULT 0,
                        `status` TEXT NOT NULL DEFAULT 'SCHEDULED',
                        `filePath` TEXT NOT NULL DEFAULT '',
                        `bytesRecorded` INTEGER NOT NULL DEFAULT 0,
                        `errorMessage` TEXT NOT NULL DEFAULT '',
                        `sourceType` TEXT NOT NULL DEFAULT 'M3U_FILE',
                        `userAgent` TEXT NOT NULL DEFAULT '',
                        `referer` TEXT NOT NULL DEFAULT '',
                        `createdAtMs` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dvr_recordings_status_startTimeMs` ON `dvr_recordings` (`status`, `startTimeMs`)")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN originServerId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN originServerName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN originItemId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN isFederatedPeer INTEGER NOT NULL DEFAULT 0")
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
                ).addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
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

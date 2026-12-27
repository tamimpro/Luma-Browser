package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

import com.example.watchmovie.data.MovieDomainCacheEntity
import com.example.watchmovie.data.MovieHistoryEntity
import com.example.watchmovie.data.MovieMyListEntity
import com.example.watchmovie.data.MovieOfflineVideoEntity
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.data.WatchMovieDao

@Database(
    entities = [
        BookmarkEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        ShortcutEntity::class,
        TabGroupEntity::class,
        SavedTabEntity::class,
        SitePermissionEntity::class,
        SiteSettingsEntity::class,
        MovieMyListEntity::class,
        MovieProgressEntity::class,
        MovieHistoryEntity::class,
        MovieDomainCacheEntity::class,
        MovieOfflineVideoEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class LumaDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun shortcutDao(): ShortcutDao
    abstract fun tabSessionDao(): TabSessionDao
    abstract fun sitePermissionDao(): SitePermissionDao
    abstract fun siteSettingsDao(): SiteSettingsDao
    abstract fun watchMovieDao(): WatchMovieDao

    companion object {
        @Volatile
        private var INSTANCE: LumaDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE shortcuts ADD COLUMN faviconUrl TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS site_permissions (
                        host TEXT NOT NULL,
                        permissionType TEXT NOT NULL,
                        granted INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(host, permissionType)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS site_settings (
                        host TEXT NOT NULL,
                        cookiesAllowed INTEGER NOT NULL,
                        trackingPolicy TEXT NOT NULL,
                        desktopMode INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(host)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO site_settings (host, cookiesAllowed, trackingPolicy, desktopMode, updatedAt)
                    VALUES ('google.com', 1, 'standard', 0, ${System.currentTimeMillis()})
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN etag TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE downloads ADD COLUMN lastModified TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE downloads ADD COLUMN referer TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE downloads ADD COLUMN errorMessage TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE downloads ADD COLUMN supportsRange INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN connectionModeNote TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS watch_my_list (
                        itemId TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        posterUrl TEXT NOT NULL DEFAULT '',
                        backdropUrl TEXT NOT NULL DEFAULT '',
                        detailUrl TEXT NOT NULL,
                        sourceHost TEXT NOT NULL DEFAULT '',
                        mediaType TEXT NOT NULL DEFAULT 'movie',
                        language TEXT NOT NULL DEFAULT '',
                        year TEXT NOT NULL DEFAULT '',
                        quality TEXT NOT NULL DEFAULT '',
                        rating TEXT NOT NULL DEFAULT '',
                        ottPlatform TEXT NOT NULL DEFAULT '',
                        categoriesCsv TEXT NOT NULL DEFAULT '',
                        addedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS watch_progress (
                        progressKey TEXT NOT NULL PRIMARY KEY,
                        itemId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        episodeTitle TEXT NOT NULL DEFAULT '',
                        seasonNumber INTEGER NOT NULL DEFAULT 0,
                        episodeNumber INTEGER NOT NULL DEFAULT 0,
                        posterUrl TEXT NOT NULL DEFAULT '',
                        episodeThumbUrl TEXT NOT NULL DEFAULT '',
                        detailUrl TEXT NOT NULL DEFAULT '',
                        episodeUrl TEXT NOT NULL DEFAULT '',
                        mediaType TEXT NOT NULL DEFAULT 'movie',
                        positionMs INTEGER NOT NULL DEFAULT 0,
                        durationMs INTEGER NOT NULL DEFAULT 0,
                        completed INTEGER NOT NULL DEFAULT 0,
                        lastStreamUrl TEXT NOT NULL DEFAULT '',
                        preferredAudioLang TEXT NOT NULL DEFAULT '',
                        preferredSubtitleLang TEXT NOT NULL DEFAULT '',
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS watch_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        itemId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        episodeTitle TEXT NOT NULL DEFAULT '',
                        seasonNumber INTEGER NOT NULL DEFAULT 0,
                        episodeNumber INTEGER NOT NULL DEFAULT 0,
                        posterUrl TEXT NOT NULL DEFAULT '',
                        detailUrl TEXT NOT NULL DEFAULT '',
                        mediaType TEXT NOT NULL DEFAULT 'movie',
                        positionMs INTEGER NOT NULL DEFAULT 0,
                        durationMs INTEGER NOT NULL DEFAULT 0,
                        watchedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS watch_domain_cache (
                        sourceKey TEXT NOT NULL PRIMARY KEY,
                        resolvedBaseUrl TEXT NOT NULL,
                        verifiedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS watch_offline_videos (
                        offlineKey TEXT NOT NULL PRIMARY KEY,
                        itemId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        episodeTitle TEXT NOT NULL DEFAULT '',
                        seasonNumber INTEGER NOT NULL DEFAULT 0,
                        episodeNumber INTEGER NOT NULL DEFAULT 0,
                        mediaType TEXT NOT NULL DEFAULT 'movie',
                        posterUrl TEXT NOT NULL DEFAULT '',
                        thumbnailUrl TEXT NOT NULL DEFAULT '',
                        localThumbPath TEXT NOT NULL DEFAULT '',
                        detailUrl TEXT NOT NULL DEFAULT '',
                        sourceHost TEXT NOT NULL DEFAULT '',
                        language TEXT NOT NULL DEFAULT '',
                        year TEXT NOT NULL DEFAULT '',
                        quality TEXT NOT NULL DEFAULT '',
                        rating TEXT NOT NULL DEFAULT '',
                        ottPlatform TEXT NOT NULL DEFAULT '',
                        remoteUrl TEXT NOT NULL DEFAULT '',
                        formatHint TEXT NOT NULL DEFAULT '',
                        headersJson TEXT NOT NULL DEFAULT '',
                        localFilePath TEXT NOT NULL DEFAULT '',
                        fileSizeBytes INTEGER NOT NULL DEFAULT 0,
                        downloadedBytes INTEGER NOT NULL DEFAULT 0,
                        totalBytes INTEGER NOT NULL DEFAULT -1,
                        totalSegments INTEGER NOT NULL DEFAULT 0,
                        downloadedSegments INTEGER NOT NULL DEFAULT 0,
                        status TEXT NOT NULL DEFAULT 'QUEUED',
                        errorMessage TEXT NOT NULL DEFAULT '',
                        durationMs INTEGER NOT NULL DEFAULT 0,
                        addedAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): LumaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LumaDatabase::class.java,
                    "luma_browser.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}


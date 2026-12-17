package com.vidglass.app.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        VideoEntity::class,
        PlaylistEntity::class,
        PlaylistVideoCrossRef::class,
        VaultEntity::class,
        StreamHistoryEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class VidGlassDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun vaultDao(): VaultDao
    abstract fun streamHistoryDao(): StreamHistoryDao

    companion object {
        private const val DATABASE_NAME = "vidglass.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE videos ADD COLUMN thumbnailCacheKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE videos ADD COLUMN categoryTag TEXT NOT NULL DEFAULT 'All'")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_videos_categoryTag ON videos(categoryTag)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_videos_sourceType ON videos(sourceType)")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlists (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlist_video_cross_ref (
                        playlistId TEXT NOT NULL,
                        videoId TEXT NOT NULL,
                        addedAtEpochMs INTEGER NOT NULL,
                        PRIMARY KEY(playlistId, videoId),
                        FOREIGN KEY(playlistId) REFERENCES playlists(id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_video_cross_ref_playlistId ON playlist_video_cross_ref(playlistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_video_cross_ref_videoId ON playlist_video_cross_ref(videoId)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS vault_items (
                        id TEXT NOT NULL PRIMARY KEY,
                        encryptedTitleBlob TEXT NOT NULL,
                        encryptedFileName TEXT NOT NULL,
                        durationMs INTEGER NOT NULL,
                        plaintextSizeBytes INTEGER NOT NULL,
                        encryptedSizeBytes INTEGER NOT NULL,
                        width INTEGER NOT NULL,
                        height INTEGER NOT NULL,
                        mimeType TEXT NOT NULL,
                        importedAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS stream_history (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        safeUrl TEXT NOT NULL,
                        displayUrl TEXT NOT NULL,
                        protocol TEXT NOT NULL,
                        lastPlayedEpochMs INTEGER NOT NULL,
                        isFavourite INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stream_history_lastPlayedEpochMs ON stream_history(lastPlayedEpochMs)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stream_history_isFavourite ON stream_history(isFavourite)")
            }
        }

        fun create(context: Context): VidGlassDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                VidGlassDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}

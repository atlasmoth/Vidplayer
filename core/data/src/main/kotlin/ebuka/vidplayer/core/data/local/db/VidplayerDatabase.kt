package ebuka.vidplayer.core.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaSourceEntity::class,
        VideoEntity::class,
        PlaybackProgressEntity::class,
        PlaylistEntity::class,
        PlaylistVideoCrossRef::class,
        VideoBookmarkEntity::class,
        FolderProfileEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class VidplayerDatabase : RoomDatabase() {
    abstract fun mediaSourceDao(): MediaSourceDao
    abstract fun videoDao(): VideoDao
    abstract fun playbackProgressDao(): PlaybackProgressDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun folderProfileDao(): FolderProfileDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE videos ADD COLUMN lastViewedAtMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_sources ADD COLUMN isLocked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_sources ADD COLUMN credentialsJson TEXT")
                db.execSQL("ALTER TABLE videos ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_videos_isFavorite ON videos(isFavorite)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlists (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlist_videos (
                        playlistId TEXT NOT NULL,
                        videoId TEXT NOT NULL,
                        addedAtMs INTEGER NOT NULL,
                        PRIMARY KEY(playlistId, videoId)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_videos_videoId ON playlist_videos(videoId)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS video_bookmarks (
                        id TEXT NOT NULL PRIMARY KEY,
                        videoId TEXT NOT NULL,
                        positionMs INTEGER NOT NULL,
                        label TEXT NOT NULL,
                        createdAtMs INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_video_bookmarks_videoId ON video_bookmarks(videoId)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS folder_profiles (
                        sourceId TEXT NOT NULL PRIMARY KEY,
                        playbackSpeed REAL NOT NULL,
                        skipSilence INTEGER NOT NULL,
                        eqPreset TEXT NOT NULL,
                        resizeMode TEXT NOT NULL,
                        preferredAudioLang TEXT NOT NULL,
                        preferredSubtitleLang TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }
    }
}

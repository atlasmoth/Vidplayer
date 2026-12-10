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
        VideoEmbeddingEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class VidplayerDatabase : RoomDatabase() {
    abstract fun mediaSourceDao(): MediaSourceDao
    abstract fun videoDao(): VideoDao
    abstract fun playbackProgressDao(): PlaybackProgressDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun folderProfileDao(): FolderProfileDao
    abstract fun videoEmbeddingDao(): VideoEmbeddingDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `video_embeddings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `videoId` TEXT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `vectorBlob` BLOB NOT NULL,
                        `vectorScale` REAL NOT NULL,
                        `modelVersion` TEXT NOT NULL,
                        `indexedAtMs` INTEGER NOT NULL,
                        FOREIGN KEY(`videoId`) REFERENCES `videos`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_video_embeddings_videoId` ON `video_embeddings` (`videoId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_video_embeddings_sourceId` ON `video_embeddings` (`sourceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_video_embeddings_modelVersion` ON `video_embeddings` (`modelVersion`)")
            }
        }
    }
}

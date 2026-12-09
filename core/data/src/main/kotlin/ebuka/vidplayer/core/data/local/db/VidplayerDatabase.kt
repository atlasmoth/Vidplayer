package ebuka.vidplayer.core.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase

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
    version = 1,
    exportSchema = false,
)
abstract class VidplayerDatabase : RoomDatabase() {
    abstract fun mediaSourceDao(): MediaSourceDao
    abstract fun videoDao(): VideoDao
    abstract fun playbackProgressDao(): PlaybackProgressDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun folderProfileDao(): FolderProfileDao
}

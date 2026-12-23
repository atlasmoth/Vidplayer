package ebuka.vidplayer.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaSourceDao {
    @Query("SELECT * FROM media_sources ORDER BY lastSyncedAtMs DESC, name ASC")
    fun observeAll(): Flow<List<MediaSourceEntity>>

    @Query("SELECT * FROM media_sources")
    suspend fun getAll(): List<MediaSourceEntity>

    @Query("SELECT * FROM media_sources WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaSourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: MediaSourceEntity)

    @Query("UPDATE media_sources SET isAvailable = :isAvailable, videoCount = :videoCount, lastSyncedAtMs = :syncedAtMs WHERE id = :id")
    suspend fun updateSyncStatus(id: String, isAvailable: Boolean, videoCount: Int, syncedAtMs: Long)

    @Query("UPDATE media_sources SET isAvailable = :isAvailable WHERE id = :id")
    suspend fun updateAvailability(id: String, isAvailable: Boolean)

    @Query("UPDATE media_sources SET isLocked = :isLocked WHERE id = :id")
    suspend fun updateLocked(id: String, isLocked: Boolean)

    @Query("DELETE FROM media_sources WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos WHERE (:sourceId IS NULL OR sourceId = :sourceId)")
    fun observeForSource(sourceId: String?): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isFavorite = 1 ORDER BY lastViewedAtMs DESC, createdAtMs DESC")
    fun observeFavorites(): Flow<List<VideoEntity>>

    @Query(
        """
        SELECT v.* FROM videos v
        INNER JOIN playback_progress p ON v.id = p.videoId
        WHERE p.positionMs >= 5000 AND (p.durationMs <= 0 OR p.positionMs < p.durationMs - 10000)
        ORDER BY p.updatedAtMs DESC
        LIMIT :limit
        """,
    )
    fun observeContinueWatching(limit: Int = 20): Flow<List<VideoEntity>>

    @Query(
        """
        SELECT v.* FROM videos v
        LEFT JOIN playback_progress p ON v.id = p.videoId
        WHERE v.lastViewedAtMs > 0 OR p.updatedAtMs IS NOT NULL
        ORDER BY MAX(v.lastViewedAtMs, COALESCE(p.updatedAtMs, 0)) DESC
        LIMIT :limit
        """,
    )
    fun observeRecentlyWatched(limit: Int = 100): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos")
    suspend fun getAll(): List<VideoEntity>

    @Query("SELECT COUNT(*) FROM videos")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT id FROM videos WHERE isFavorite = 1")
    suspend fun getFavoriteIds(): List<String>

    @Query("SELECT * FROM videos WHERE sourceId = :sourceId")
    suspend fun getForSource(sourceId: String): List<VideoEntity>

    @Query("SELECT * FROM videos WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE thumbnailPath IS NULL OR durationMs = 0 LIMIT :limit")
    suspend fun getMissingMetadata(limit: Int): List<VideoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(videos: List<VideoEntity>)

    @Query("UPDATE videos SET thumbnailPath = :thumbnailPath, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END WHERE id = :id")
    suspend fun updateThumbnailAndDuration(id: String, thumbnailPath: String?, durationMs: Long)

    @Transaction
    suspend fun updateThumbnailsBatch(updates: List<Triple<String, String?, Long>>) {
        for ((id, path, durationMs) in updates) {
            updateThumbnailAndDuration(id, path, durationMs)
        }
    }

    @Query("UPDATE videos SET durationMs = :durationMs WHERE id = :id")
    suspend fun updateDuration(id: String, durationMs: Long)

    @Query("UPDATE videos SET lastViewedAtMs = :viewedAtMs WHERE id = :id")
    suspend fun updateLastViewed(id: String, viewedAtMs: Long)

    @Query("UPDATE videos SET lastViewedAtMs = 0 WHERE lastViewedAtMs > 0")
    suspend fun clearAllLastViewed()

    @Query("UPDATE videos SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE videos SET title = :title, fileName = :fileName, uri = :uri WHERE id = :id")
    suspend fun updateRenamed(id: String, title: String, fileName: String, uri: String)

    @Query("DELETE FROM videos WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM videos WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: String)

    @Query("DELETE FROM videos WHERE sourceId = :sourceId AND id NOT IN (:keepIds)")
    suspend fun deleteStaleForSource(sourceId: String, keepIds: List<String>)

    @Query("UPDATE videos SET thumbnailPath = NULL WHERE thumbnailPath NOT LIKE 'http%'")
    suspend fun clearLocalThumbnails()
}

@Dao
interface PlaybackProgressDao {
    @Query("SELECT * FROM playback_progress")
    fun observeAll(): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress")
    suspend fun getAll(): List<PlaybackProgressEntity>

    @Query("SELECT * FROM playback_progress WHERE videoId = :videoId LIMIT 1")
    suspend fun get(videoId: String): PlaybackProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: PlaybackProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<PlaybackProgressEntity>)

    @Query("DELETE FROM playback_progress WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM playback_progress")
    suspend fun deleteAll()
}

@Dao
interface PlaylistDao {
    @Query(
        """
        SELECT p.id, p.name, p.updatedAtMs, COUNT(pv.videoId) AS videoCount
        FROM playlists p
        LEFT JOIN playlist_videos pv ON p.id = pv.playlistId
        GROUP BY p.id
        ORDER BY p.updatedAtMs DESC, p.name ASC
        """,
    )
    fun observePlaylists(): Flow<List<PlaylistWithCountRow>>

    @Query("SELECT * FROM playlists")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_videos")
    suspend fun getAllEntries(): List<PlaylistVideoCrossRef>

    @Query(
        """
        SELECT v.* FROM videos v
        INNER JOIN playlist_videos pv ON v.id = pv.videoId
        WHERE pv.playlistId = :playlistId
        ORDER BY pv.addedAtMs ASC
        """,
    )
    fun observeVideosForPlaylist(playlistId: String): Flow<List<VideoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addVideo(crossRef: PlaylistVideoCrossRef)

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun removeVideo(playlistId: String, videoId: String)

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId")
    suspend fun clearPlaylistVideos(playlistId: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("UPDATE playlists SET updatedAtMs = :updatedAtMs WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: String, updatedAtMs: Long)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM video_bookmarks WHERE videoId = :videoId ORDER BY positionMs ASC")
    fun observeForVideo(videoId: String): Flow<List<VideoBookmarkEntity>>

    @Query("SELECT * FROM video_bookmarks")
    suspend fun getAll(): List<VideoBookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: VideoBookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(bookmarks: List<VideoBookmarkEntity>)

    @Query("DELETE FROM video_bookmarks WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface FolderProfileDao {
    @Query("SELECT * FROM folder_profiles WHERE sourceId = :sourceId LIMIT 1")
    suspend fun get(sourceId: String): FolderProfileEntity?

    @Query("SELECT * FROM folder_profiles")
    suspend fun getAll(): List<FolderProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: FolderProfileEntity)

    @Query("DELETE FROM folder_profiles WHERE sourceId = :sourceId")
    suspend fun delete(sourceId: String)
}

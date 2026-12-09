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

    @Query("DELETE FROM media_sources WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos WHERE (:sourceId IS NULL OR sourceId = :sourceId)")
    fun observeForSource(sourceId: String?): Flow<List<VideoEntity>>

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

    @Query("SELECT * FROM playback_progress WHERE videoId = :videoId LIMIT 1")
    suspend fun get(videoId: String): PlaybackProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: PlaybackProgressEntity)

    @Query("DELETE FROM playback_progress WHERE videoId = :videoId")
    suspend fun delete(videoId: String)
}

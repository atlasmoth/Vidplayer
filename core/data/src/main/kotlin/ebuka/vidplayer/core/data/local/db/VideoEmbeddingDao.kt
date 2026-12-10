package ebuka.vidplayer.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoEmbeddingDao {

    @Query("SELECT * FROM video_embeddings WHERE modelVersion = :modelVersion")
    suspend fun getAllForModel(modelVersion: String): List<VideoEmbeddingEntity>

    @Query("SELECT * FROM video_embeddings WHERE videoId = :videoId AND modelVersion = :modelVersion")
    suspend fun getForVideo(videoId: String, modelVersion: String): List<VideoEmbeddingEntity>

    @Query("SELECT DISTINCT videoId FROM video_embeddings WHERE modelVersion = :modelVersion")
    suspend fun getIndexedVideoIds(modelVersion: String): List<String>

    @Query("SELECT COUNT(DISTINCT videoId) FROM video_embeddings WHERE modelVersion = :modelVersion")
    fun observeIndexedVideoCount(modelVersion: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM video_embeddings WHERE modelVersion = :modelVersion")
    fun observeTotalEmbeddingCount(modelVersion: String): Flow<Int>

    @Query("DELETE FROM video_embeddings WHERE videoId = :videoId")
    suspend fun deleteForVideo(videoId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<VideoEmbeddingEntity>)

    @Transaction
    suspend fun replaceForVideo(videoId: String, items: List<VideoEmbeddingEntity>) {
        deleteForVideo(videoId)
        if (items.isNotEmpty()) {
            insertAll(items)
        }
    }

    @Query("DELETE FROM video_embeddings WHERE modelVersion != :modelVersion")
    suspend fun deleteStaleModels(modelVersion: String)

    @Query("DELETE FROM video_embeddings")
    suspend fun deleteAll()
}

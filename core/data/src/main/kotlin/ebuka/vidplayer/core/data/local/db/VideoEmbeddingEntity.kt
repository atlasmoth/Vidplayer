package ebuka.vidplayer.core.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "video_embeddings",
    foreignKeys = [
        ForeignKey(
            entity = VideoEntity::class,
            parentColumns = ["id"],
            childColumns = ["videoId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["videoId"]),
        Index(value = ["sourceId"]),
        Index(value = ["modelVersion"]),
    ],
)
data class VideoEmbeddingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val videoId: String,
    val sourceId: String,
    val timestampMs: Long,
    val vectorBlob: ByteArray,
    val vectorScale: Float,
    val modelVersion: String,
    val indexedAtMs: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VideoEmbeddingEntity) return false
        return id == other.id &&
            videoId == other.videoId &&
            sourceId == other.sourceId &&
            timestampMs == other.timestampMs &&
            vectorBlob.contentEquals(other.vectorBlob) &&
            vectorScale == other.vectorScale &&
            modelVersion == other.modelVersion &&
            indexedAtMs == other.indexedAtMs
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + videoId.hashCode()
        result = 31 * result + sourceId.hashCode()
        result = 31 * result + timestampMs.hashCode()
        result = 31 * result + vectorBlob.contentHashCode()
        result = 31 * result + vectorScale.hashCode()
        result = 31 * result + modelVersion.hashCode()
        result = 31 * result + indexedAtMs.hashCode()
        return result
    }
}

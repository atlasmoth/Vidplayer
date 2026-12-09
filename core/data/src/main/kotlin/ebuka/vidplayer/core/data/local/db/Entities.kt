package ebuka.vidplayer.core.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.VideoItem

@Entity(tableName = "media_sources")
data class MediaSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val uri: String,
    val type: String,
    val includeSubfolders: Boolean,
    val isAvailable: Boolean,
    val videoCount: Int,
    val lastSyncedAtMs: Long,
) {
    fun toDomain(): MediaSource = MediaSource(
        id = id,
        name = name,
        uri = uri,
        type = runCatching { MediaSourceType.valueOf(type) }.getOrDefault(MediaSourceType.LOCAL_FOLDER),
        includeSubfolders = includeSubfolders,
        isAvailable = isAvailable,
        videoCount = videoCount,
        lastSyncedAtMs = lastSyncedAtMs,
    )
}

fun MediaSource.toEntity(): MediaSourceEntity = MediaSourceEntity(
    id = id,
    name = name,
    uri = uri,
    type = type.name,
    includeSubfolders = includeSubfolders,
    isAvailable = isAvailable,
    videoCount = videoCount,
    lastSyncedAtMs = lastSyncedAtMs,
)

@Entity(
    tableName = "videos",
    indices = [
        Index(value = ["sourceId"]),
        Index(value = ["title"]),
    ],
)
data class VideoEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val fileName: String,
    val title: String,
    val uri: String,
    val thumbnailPath: String?,
    val sizeBytes: Long,
    val durationMs: Long,
    val createdAtMs: Long,
    val modifiedAtMs: Long,
    val lastViewedAtMs: Long = 0L,
    val extension: String,
    val mimeType: String?,
    val relativePath: String,
) {
    fun toDomain(): VideoItem = VideoItem(
        id = id,
        sourceId = sourceId,
        fileName = fileName,
        title = title,
        uri = uri,
        thumbnailPath = thumbnailPath,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        createdAtMs = createdAtMs,
        modifiedAtMs = modifiedAtMs,
        lastViewedAtMs = lastViewedAtMs,
        extension = extension,
        mimeType = mimeType,
        relativePath = relativePath,
    )
}

fun VideoItem.toEntity(): VideoEntity = VideoEntity(
    id = id,
    sourceId = sourceId,
    fileName = fileName,
    title = title,
    uri = uri,
    thumbnailPath = thumbnailPath,
    sizeBytes = sizeBytes,
    durationMs = durationMs,
    createdAtMs = createdAtMs,
    modifiedAtMs = modifiedAtMs,
    lastViewedAtMs = lastViewedAtMs,
    extension = extension,
    mimeType = mimeType,
    relativePath = relativePath,
)

@Entity(tableName = "playback_progress")
data class PlaybackProgressEntity(
    @PrimaryKey val videoId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
) {
    fun toDomain(): PlaybackProgress = PlaybackProgress(
        videoId = videoId,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAtMs = updatedAtMs,
    )
}

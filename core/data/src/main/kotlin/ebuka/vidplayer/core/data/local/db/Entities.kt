package ebuka.vidplayer.core.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ebuka.vidplayer.core.model.EqualizerPreset
import ebuka.vidplayer.core.model.FolderPlaybackProfile
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.PlaylistItem
import ebuka.vidplayer.core.model.ResizeMode
import ebuka.vidplayer.core.model.VideoBookmark
import ebuka.vidplayer.core.model.VideoItem

@Entity(tableName = "media_sources")
data class MediaSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val uri: String,
    val type: String,
    val includeSubfolders: Boolean,
    val isAvailable: Boolean,
    val isLocked: Boolean = false,
    val credentialsJson: String? = null,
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
        isLocked = isLocked,
        videoCount = videoCount,
        lastSyncedAtMs = lastSyncedAtMs,
    )
}

fun MediaSource.toEntity(credentialsJson: String? = null): MediaSourceEntity = MediaSourceEntity(
    id = id,
    name = name,
    uri = uri,
    type = type.name,
    includeSubfolders = includeSubfolders,
    isAvailable = isAvailable,
    isLocked = isLocked,
    credentialsJson = credentialsJson,
    videoCount = videoCount,
    lastSyncedAtMs = lastSyncedAtMs,
)

@Entity(
    tableName = "videos",
    indices = [
        Index(value = ["sourceId"]),
        Index(value = ["title"]),
        Index(value = ["isFavorite"]),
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
    val isFavorite: Boolean = false,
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
        isFavorite = isFavorite,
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
    isFavorite = isFavorite,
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

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val updatedAtMs: Long,
)

@Entity(
    tableName = "playlist_videos",
    primaryKeys = ["playlistId", "videoId"],
    indices = [Index(value = ["videoId"])],
)
data class PlaylistVideoCrossRef(
    val playlistId: String,
    val videoId: String,
    val addedAtMs: Long,
)

data class PlaylistWithCountRow(
    val id: String,
    val name: String,
    val updatedAtMs: Long,
    val videoCount: Int,
) {
    fun toDomain(): PlaylistItem = PlaylistItem(
        id = id,
        name = name,
        videoCount = videoCount,
        updatedAtMs = updatedAtMs,
    )
}

@Entity(
    tableName = "video_bookmarks",
    indices = [Index(value = ["videoId"])],
)
data class VideoBookmarkEntity(
    @PrimaryKey val id: String,
    val videoId: String,
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long,
) {
    fun toDomain(): VideoBookmark = VideoBookmark(
        id = id,
        videoId = videoId,
        positionMs = positionMs,
        label = label,
        createdAtMs = createdAtMs,
    )
}

@Entity(tableName = "folder_profiles")
data class FolderProfileEntity(
    @PrimaryKey val sourceId: String,
    val playbackSpeed: Float,
    val skipSilence: Boolean,
    val eqPreset: String,
    val resizeMode: String,
    val preferredAudioLang: String,
    val preferredSubtitleLang: String,
) {
    fun toDomain(): FolderPlaybackProfile = FolderPlaybackProfile(
        sourceId = sourceId,
        playbackSpeed = playbackSpeed.coerceIn(0.25f, 3f),
        skipSilence = skipSilence,
        eqPreset = runCatching { EqualizerPreset.valueOf(eqPreset) }.getOrDefault(EqualizerPreset.OFF),
        resizeMode = runCatching { ResizeMode.valueOf(resizeMode) }.getOrDefault(ResizeMode.FIT),
        preferredAudioLang = preferredAudioLang,
        preferredSubtitleLang = preferredSubtitleLang,
    )
}

fun FolderPlaybackProfile.toEntity(): FolderProfileEntity = FolderProfileEntity(
    sourceId = sourceId,
    playbackSpeed = playbackSpeed,
    skipSilence = skipSilence,
    eqPreset = eqPreset.name,
    resizeMode = resizeMode.name,
    preferredAudioLang = preferredAudioLang,
    preferredSubtitleLang = preferredSubtitleLang,
)

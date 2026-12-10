package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

data class VideoTransformState(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
) {
    val isDefault: Boolean
        get() = rotationDegrees == 0 && !flipHorizontal && !flipVertical

    fun rotatedClockwise(): VideoTransformState =
        copy(rotationDegrees = (rotationDegrees + 90) % 360)
}

@Serializable
data class FolderPlaybackProfile(
    val sourceId: String,
    val playbackSpeed: Float = 1f,
    val skipSilence: Boolean = false,
    val eqPreset: EqualizerPreset = EqualizerPreset.OFF,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val preferredAudioLang: String = "",
    val preferredSubtitleLang: String = "",
)

data class DuplicateVideoGroup(
    val groupKey: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val videos: List<VideoItem>,
    val isVisualMatch: Boolean = false,
    val similarityPercent: Int? = null,
) {
    val reclaimableBytes: Long
        get() = if (videos.size <= 1) 0L else videos.drop(1).sumOf { it.sizeBytes.coerceAtLeast(0L) }
}

data class StorageAnalysisReport(
    val totalVideos: Int = 0,
    val totalBytes: Long = 0L,
    val duplicateGroups: List<DuplicateVideoGroup> = emptyList(),
    val largestVideos: List<VideoItem> = emptyList(),
    val brokenVideos: List<VideoItem> = emptyList(),
) {
    val totalReclaimableBytes: Long
        get() = duplicateGroups.sumOf { it.reclaimableBytes }
}

@Serializable
data class BackupPlaylistEntry(
    val playlistId: String,
    val videoId: String,
    val addedAtMs: Long,
)

@Serializable
data class VidplayerBackupPayload(
    val version: Int = 1,
    val exportedAtMs: Long = 0L,
    val favoriteVideoIds: List<String> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val playlistEntries: List<BackupPlaylistEntry> = emptyList(),
    val bookmarks: List<VideoBookmark> = emptyList(),
    val progress: List<PlaybackProgress> = emptyList(),
    val folderProfiles: List<FolderPlaybackProfile> = emptyList(),
)

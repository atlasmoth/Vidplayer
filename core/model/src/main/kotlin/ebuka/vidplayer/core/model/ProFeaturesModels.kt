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

enum class DuplicateMatchKind(val label: String, val badgeLabel: String) {
    EXACT("Exact Copies", "Exact Copy"),
    REENCODE("Re-encodes", "Re-encode"),
    TRIMMED_CLIP("Shorter Clips", "Shorter Clip"),
}

data class DuplicateScanProgress(
    val isScanning: Boolean = false,
    val stageLabel: String = "",
    val processed: Int = 0,
    val total: Int = 0,
) {
    val fraction: Float
        get() = if (total > 0) (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
}

data class DuplicateVideoGroup(
    val groupKey: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val videos: List<VideoItem>,
    val kind: DuplicateMatchKind = DuplicateMatchKind.EXACT,
    val recommendedKeeperId: String = videos.firstOrNull()?.id.orEmpty(),
    val isVisualMatch: Boolean = kind != DuplicateMatchKind.EXACT,
    val similarityPercent: Int? = null,
) {
    val isExactByteMatch: Boolean
        get() = kind == DuplicateMatchKind.EXACT

    val reclaimableBytes: Long
        get() {
            if (videos.size <= 1) return 0L
            val keeper = recommendedKeeperId.ifEmpty { videos.first().id }
            return videos
                .filter { it.id != keeper }
                .sumOf { it.sizeBytes.coerceAtLeast(0L) }
        }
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

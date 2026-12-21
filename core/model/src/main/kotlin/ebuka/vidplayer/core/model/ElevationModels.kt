package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class LibraryViewMode(val label: String) {
    ALL("All"),
    FOLDERS("Folders"),
    HISTORY("History"),
    FAVORITES("Favorites"),
    PLAYLISTS("Playlists"),
}

@Serializable
enum class LibraryLayoutMode(val label: String) {
    GRID("Grid"),
    LIST("List"),
    DETAILED_LIST("Detailed"),
}

@Serializable
data class PlaylistItem(
    val id: String,
    val name: String,
    val videoCount: Int = 0,
    val updatedAtMs: Long = 0L,
)

@Serializable
data class VideoBookmark(
    val id: String,
    val videoId: String,
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long = 0L,
)

data class MediaTechInfo(
    val title: String,
    val fileName: String,
    val uri: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val videoCodec: String = "Unknown",
    val frameRate: Float = 0f,
    val bitrateKbps: Int = 0,
    val isHdr: Boolean = false,
    val hdrFormat: String? = null,
    val audioTracksSummary: List<String> = emptyList(),
    val subtitleTrackCount: Int = 0,
) {
    val resolutionLabel: String
        get() = when {
            width <= 0 || height <= 0 -> "Unknown"
            height >= 2160 || width >= 3840 -> "4K (${width}×${height})"
            height >= 1440 -> "1440p (${width}×${height})"
            height >= 1080 -> "1080p (${width}×${height})"
            height >= 720 -> "720p (${width}×${height})"
            else -> "${width}×${height}"
        }
}

data class PictureFilterConfig(
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val warmth: Float = 0f,
    val ambientGlowEnabled: Boolean = true,
) {
    val isDefault: Boolean
        get() = brightness == 0f && contrast == 1f && saturation == 1f && warmth == 0f
}

@Serializable
enum class EqualizerPreset(val label: String) {
    OFF("Off"),
    DIALOGUE("Dialogue"),
    CINEMA_BASS("Cinema"),
    NIGHT_MODE("Night"),
    CUSTOM("Custom"),
}

data class EqualizerBandState(
    val index: Int,
    val centerFreqHz: Int,
    val levelMb: Int,
    val minMb: Int,
    val maxMb: Int,
) {
    val freqLabel: String
        get() = if (centerFreqHz >= 1000) "${centerFreqHz / 1000}kHz" else "${centerFreqHz}Hz"
}

data class FolderEntry(
    val path: String,
    val name: String,
    val videoCount: Int,
    val previewThumbnailPath: String? = null,
)

@Serializable
data class RemoteSubtitleResult(
    val id: String,
    val fileName: String,
    val language: String,
    val downloadUrl: String,
    val provider: String = "OpenSubtitles",
)

data class WifiTransferState(
    val isRunning: Boolean = false,
    val serverUrl: String? = null,
    val uploadedCount: Int = 0,
    val lastUploadedFile: String? = null,
    val errorMessage: String? = null,
)

@Serializable
data class NetworkCredentials(
    val username: String = "",
    val password: String = "",
    val domain: String = "",
)

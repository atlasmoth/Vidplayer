package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class VisualIndexDensity(
    val label: String,
    val description: String,
    val scaleFactor: Float,
) {
    FAST("Fast", "2–12 frames / video", 0.5f),
    BALANCED("Balanced", "2–36 frames / video", 1.0f),
    DEEP("Deep", "4–60 frames / video", 2.0f),
}

enum class VisualModelStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    READY,
    ERROR,
}

data class VisualModelState(
    val status: VisualModelStatus = VisualModelStatus.NOT_DOWNLOADED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val modelPath: String? = null,
    val errorMessage: String? = null,
) {
    val downloadProgress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class VisualIndexProgress(
    val isRunning: Boolean = false,
    val indexedVideos: Int = 0,
    val totalVideos: Int = 0,
    val totalEmbeddings: Int = 0,
    val currentVideoTitle: String? = null,
    val pausedForPlayback: Boolean = false,
    val lastError: String? = null,
) {
    val progressFraction: Float
        get() = if (totalVideos > 0) (indexedVideos.toFloat() / totalVideos.toFloat()).coerceIn(0f, 1f) else 0f
}

data class VisualSearchHit(
    val videoId: String,
    val score: Float,
    val matchedTimestampMs: Long,
    val isVisualMatch: Boolean,
)

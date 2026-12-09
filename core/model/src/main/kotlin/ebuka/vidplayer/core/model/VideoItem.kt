package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
data class VideoItem(
    val id: String,
    val sourceId: String,
    val fileName: String,
    val title: String,
    val uri: String,
    val thumbnailPath: String? = null,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val createdAtMs: Long = 0L,
    val modifiedAtMs: Long = 0L,
    val lastViewedAtMs: Long = 0L,
    val extension: String = "",
    val mimeType: String? = null,
    val relativePath: String = "",
)

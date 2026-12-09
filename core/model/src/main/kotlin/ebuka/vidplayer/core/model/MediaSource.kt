package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaSourceType {
    LOCAL_FOLDER,
    EXTERNAL_STORAGE,
    FILESYSTEM_FOLDER,
    VIDS_SERVER,
    SMB_SHARE,
    WEBDAV_SERVER,
}

@Serializable
data class MediaSource(
    val id: String,
    val name: String,
    val uri: String,
    val type: MediaSourceType,
    val includeSubfolders: Boolean = true,
    val isAvailable: Boolean = true,
    val isLocked: Boolean = false,
    val videoCount: Int = 0,
    val lastSyncedAtMs: Long = 0L,
)

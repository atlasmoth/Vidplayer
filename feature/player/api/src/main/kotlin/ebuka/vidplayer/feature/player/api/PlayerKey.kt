package ebuka.vidplayer.feature.player.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class PlayerKey(
    val videoId: String = "",
    val sourceId: String? = null,
    val externalUri: String? = null,
    val startPositionMs: Long? = null,
    val isStandaloneWindow: Boolean = false,
    val transitionOrigin: String? = null,
    val previewThumbnailPath: String? = null,
) : NavKey

package ebuka.vidplayer.feature.library.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class LibraryKey(
    val folderId: String? = null,
) : NavKey

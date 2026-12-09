package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ResizeMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom");

    fun next(): ResizeMode = entries[(ordinal + 1) % entries.size]
}

@Serializable
data class PlayerPreferences(
    val activeSourceId: String? = null,
    val sortField: SortField = SortField.CREATED_AT,
    val sortDirection: SortDirection = SortDirection.DESC,
    val theaterMode: Boolean = false,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val playbackSpeed: Float = 1f,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val autoPlayNext: Boolean = true,
    val dynamicColor: Boolean = false,
    val seekStepSeconds: Int = 5,
)

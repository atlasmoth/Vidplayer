package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlayerDisplayMode(val label: String) {
    THEATER("Theater"),
    FULLSCREEN("Fullscreen");

    fun toggled(): PlayerDisplayMode =
        if (this == THEATER) FULLSCREEN else THEATER
}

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
    val displayMode: PlayerDisplayMode = PlayerDisplayMode.THEATER,
    val liveNotificationsEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = false,
    val audioBoostPercent: Int = 100,
    val subtitleFontScale: Float = 1f,
    val subtitleBgOpacity: Float = 0.72f,
    val subtitleBottomMarginDp: Int = 28,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val playbackSpeed: Float = 1f,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val autoPlayNext: Boolean = true,
    val dynamicColor: Boolean = false,
    val seekStepSeconds: Int = 5,
)

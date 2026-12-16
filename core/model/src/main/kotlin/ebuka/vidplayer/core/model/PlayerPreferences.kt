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
    val libraryViewMode: LibraryViewMode = LibraryViewMode.ALL,
    val libraryLayoutMode: LibraryLayoutMode = LibraryLayoutMode.GRID,
    val sortField: SortField = SortField.CREATED_AT,
    val sortDirection: SortDirection = SortDirection.DESC,
    val displayMode: PlayerDisplayMode = PlayerDisplayMode.THEATER,
    val liveNotificationsEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = false,
    val audioBoostPercent: Int = 100,
    val subtitleFontScale: Float = 1f,
    val subtitleBgOpacity: Float = 0.72f,
    val subtitleBottomMarginDp: Int = 28,
    val ambientGlowEnabled: Boolean = true,
    val pictureBrightness: Float = 0f,
    val pictureContrast: Float = 1f,
    val pictureSaturation: Float = 1f,
    val pictureWarmth: Float = 0f,
    val eqPreset: EqualizerPreset = EqualizerPreset.OFF,
    val preferredAudioLang: String = "",
    val preferredSubtitleLang: String = "",
    val skipSilenceEnabled: Boolean = false,
    val filmstripScrubEnabled: Boolean = true,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val playbackSpeed: Float = 1f,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val autoPlayNext: Boolean = true,
    val dynamicColor: Boolean = false,
    val seekStepSeconds: Int = 5,
    val visualSearchEnabled: Boolean = false,
    val visualIndexDensity: VisualIndexDensity = VisualIndexDensity.BALANCED,
    val visualIndexChargingOnly: Boolean = false,
    val visualIndexStage2ChargingOnly: Boolean = true,
    val smartCollectionsJson: String = "[]",
    val searchHistoryJson: String = "[]",
    val videoTrackSelectionsJson: String = "{}",
    val aiDubEnabled: Boolean = false,
    val aiDubVoiceId: String = "kokoro_af_heart",
)

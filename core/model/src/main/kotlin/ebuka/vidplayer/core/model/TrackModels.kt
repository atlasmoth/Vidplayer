package ebuka.vidplayer.core.model

data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val details: String,
    val isSelected: Boolean,
)

data class SubtitleTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val details: String,
    val isSelected: Boolean,
)

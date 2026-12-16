package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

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

@Serializable
data class VideoTrackSelection(
    val audioTrackId: String? = null,
    val audioLanguage: String? = null,
    val audioLabel: String? = null,
    val audioOrdinal: Int? = null,
    val subtitleExplicit: Boolean = false,
    val subtitleDisabled: Boolean = false,
    val subtitleTrackId: String? = null,
    val subtitleLanguage: String? = null,
    val subtitleLabel: String? = null,
    val subtitleOrdinal: Int? = null,
    val externalSubtitleUri: String? = null,
    val externalSubtitleLabel: String? = null,
    val updatedAtMs: Long = 0L,
)

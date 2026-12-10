package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ChapterMarker(
    val title: String,
    val startMs: Long,
    val endMs: Long = 0L,
    val isAiGenerated: Boolean = false,
)

data class AbLoopState(
    val startMs: Long? = null,
    val endMs: Long? = null,
) {
    val isActive: Boolean
        get() = startMs != null && endMs != null && endMs > startMs

    fun withNextPoint(currentMs: Long): AbLoopState = when {
        startMs == null -> AbLoopState(startMs = currentMs)
        endMs == null -> {
            if (currentMs > startMs + 500L) copy(endMs = currentMs)
            else AbLoopState(startMs = currentMs)
        }
        else -> AbLoopState()
    }
}

enum class SleepTimerMode(val label: String, val durationMs: Long?) {
    OFF("Off", null),
    MIN_15("15 min", 15L * 60_000L),
    MIN_30("30 min", 30L * 60_000L),
    MIN_60("60 min", 60L * 60_000L),
    END_OF_VIDEO("End of video", -1L),
}

data class SubtitleStyleConfig(
    val fontScale: Float = 1f,
    val backgroundOpacity: Float = 0.72f,
    val bottomMarginDp: Int = 28,
    val delayMs: Long = 0L,
)

data class ClipExportState(
    val isExporting: Boolean = false,
    val progressPercent: Int = 0,
    val lastResultMessage: String? = null,
)

data class CastDeviceOption(
    val id: String,
    val name: String,
    val description: String,
    val isSelected: Boolean,
)

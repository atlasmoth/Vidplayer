package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackProgress(
    val videoId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
) {
    fun shouldResume(): Boolean {
        if (positionMs < RESUME_MIN_MS) return false
        return !(durationMs > 0L && positionMs >= durationMs - END_THRESHOLD_MS)
    }

    fun isFinished(): Boolean =
        durationMs > 0L && positionMs >= durationMs - END_THRESHOLD_MS

    fun progressFraction(): Float {
        if (durationMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    companion object {
        const val RESUME_MIN_MS = 3_000L
        const val END_THRESHOLD_MS = 8_000L
    }
}

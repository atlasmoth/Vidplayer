package ebuka.vidplayer.core.player

import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.C

class AudioEnhancerController {
    private var enhancer: LoudnessEnhancer? = null
    private var attachedSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var currentBoostPercent: Int = 100

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        if (attachedSessionId == audioSessionId && enhancer != null) {
            applyGain()
            return
        }
        release()
        attachedSessionId = audioSessionId
        enhancer = runCatching {
            LoudnessEnhancer(audioSessionId)
        }.getOrNull()
        applyGain()
    }

    fun setBoostPercent(percent: Int) {
        currentBoostPercent = percent.coerceIn(100, 200)
        applyGain()
    }

    private fun applyGain() {
        val effect = enhancer ?: return
        try {
            val gainMb = (currentBoostPercent - 100) * 18
            effect.setTargetGain(gainMb)
            effect.enabled = gainMb > 0
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            enhancer?.enabled = false
            enhancer?.release()
        } catch (_: Exception) {
        }
        enhancer = null
        attachedSessionId = C.AUDIO_SESSION_ID_UNSET
    }
}

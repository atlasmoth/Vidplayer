package ebuka.vidplayer.core.player

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import androidx.media3.common.C
import ebuka.vidplayer.core.model.EqualizerBandState
import ebuka.vidplayer.core.model.EqualizerPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class EqualizerController {

    private val releaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var equalizer: Equalizer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var attachedSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var currentPreset: EqualizerPreset = EqualizerPreset.OFF
    private val customBandLevels = HashMap<Int, Short>()

    private val _bands = MutableStateFlow<List<EqualizerBandState>>(emptyList())
    val bands: StateFlow<List<EqualizerBandState>> = _bands.asStateFlow()

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        if (attachedSessionId == audioSessionId && equalizer != null) {
            applyCurrentPreset()
            return
        }
        release()
        attachedSessionId = audioSessionId
        try {
            equalizer = Equalizer(0, audioSessionId)
        } catch (_: Exception) {
            equalizer = null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    false,
                    0,
                    true,
                    1,
                    false,
                    0,
                    true,
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, audioSessionId, cfg).apply {
                    val mbc = DynamicsProcessing.Mbc(true, true, 1)
                    val band = mbc.getBand(0)
                    band.isEnabled = true
                    band.attackTime = 15f
                    band.releaseTime = 180f
                    band.ratio = 4.5f
                    band.threshold = -24f
                    band.kneeWidth = 10f
                    band.postGain = 6f
                    setMbcAllChannelsTo(mbc)
                    enabled = false
                }
            } catch (_: Exception) {
                dynamicsProcessing = null
            }
        }
        applyCurrentPreset()
    }

    fun applyPreset(preset: EqualizerPreset) {
        currentPreset = preset
        applyCurrentPreset()
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val eq = equalizer ?: return
        currentPreset = EqualizerPreset.CUSTOM
        try {
            val range = eq.bandLevelRange
            val clamped = levelMb.coerceIn(range[0].toInt(), range[1].toInt()).toShort()
            customBandLevels[bandIndex] = clamped
            eq.enabled = true
            eq.setBandLevel(bandIndex.toShort(), clamped)
            setNightDrc(false)
            publishBands()
        } catch (_: Exception) {
        }
    }

    private fun applyCurrentPreset() {
        val eq = equalizer
        if (eq == null) {
            _bands.value = emptyList()
            return
        }
        try {
            val bandCount = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()

            when (currentPreset) {
                EqualizerPreset.OFF -> {
                    for (i in 0 until bandCount) {
                        eq.setBandLevel(i.toShort(), 0)
                    }
                    eq.enabled = false
                    setNightDrc(false)
                }
                EqualizerPreset.DIALOGUE -> {
                    eq.enabled = true
                    setNightDrc(false)
                    applyCurve(eq, bandCount, minMb, maxMb, floatArrayOf(-0.2f, 0.1f, 0.45f, 0.5f, 0.15f))
                }
                EqualizerPreset.CINEMA_BASS -> {
                    eq.enabled = true
                    setNightDrc(false)
                    applyCurve(eq, bandCount, minMb, maxMb, floatArrayOf(0.55f, 0.25f, 0.0f, 0.2f, 0.35f))
                }
                EqualizerPreset.NIGHT_MODE -> {
                    eq.enabled = true
                    setNightDrc(true)
                    applyCurve(eq, bandCount, minMb, maxMb, floatArrayOf(-0.35f, -0.1f, 0.3f, 0.35f, -0.1f))
                }
                EqualizerPreset.CUSTOM -> {
                    eq.enabled = true
                    setNightDrc(false)
                    for (i in 0 until bandCount) {
                        val level = customBandLevels[i] ?: eq.getBandLevel(i.toShort())
                        eq.setBandLevel(i.toShort(), level)
                    }
                }
            }
            publishBands()
        } catch (_: Exception) {
        }
    }

    private fun applyCurve(
        eq: Equalizer,
        bandCount: Int,
        minMb: Int,
        maxMb: Int,
        normalizedCurve: FloatArray,
    ) {
        val span = maxOf(kotlin.math.abs(minMb), kotlin.math.abs(maxMb)).coerceAtMost(1200)
        for (i in 0 until bandCount) {
            val curveIdx = if (bandCount <= 1) 0 else ((i.toFloat() / (bandCount - 1)) * (normalizedCurve.size - 1)).roundToInt()
            val target = (normalizedCurve[curveIdx] * span).roundToInt().coerceIn(minMb, maxMb).toShort()
            eq.setBandLevel(i.toShort(), target)
        }
    }

    private fun setNightDrc(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                dynamicsProcessing?.enabled = enabled
            } catch (_: Exception) {
            }
        }
    }

    private fun publishBands() {
        val eq = equalizer ?: return
        try {
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val count = eq.numberOfBands.toInt()
            _bands.value = (0 until count).map { i ->
                EqualizerBandState(
                    index = i,
                    centerFreqHz = eq.getCenterFreq(i.toShort()) / 1000,
                    levelMb = eq.getBandLevel(i.toShort()).toInt(),
                    minMb = minMb,
                    maxMb = maxMb,
                )
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        val eq = equalizer
        val drc = dynamicsProcessing
        equalizer = null
        dynamicsProcessing = null
        attachedSessionId = C.AUDIO_SESSION_ID_UNSET
        if (eq != null || drc != null) {
            releaseScope.launch {
                try {
                    eq?.enabled = false
                    eq?.release()
                } catch (_: Exception) {
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    try {
                        drc?.enabled = false
                        drc?.release()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }
}

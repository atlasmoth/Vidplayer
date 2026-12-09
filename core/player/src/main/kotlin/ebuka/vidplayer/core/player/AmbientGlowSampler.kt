package ebuka.vidplayer.core.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

data class AmbientGlowPalette(
    val leftArgb: Long = 0xFF1A2A3AL,
    val rightArgb: Long = 0xFF10202FL,
)

class AmbientGlowSampler(private val context: Context) {

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "vidplayer-ambient-glow").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }.asCoroutineDispatcher()

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val sampleRequests = MutableSharedFlow<Long>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private var retriever: MediaMetadataRetriever? = null
    private var boundUri: String? = null
    private var lastSampledWallMs: Long = 0L

    private val _palette = MutableStateFlow(AmbientGlowPalette())
    val palette: StateFlow<AmbientGlowPalette> = _palette.asStateFlow()

    init {
        scope.launch {
            sampleRequests.collect { positionMs ->
                val now = System.currentTimeMillis()
                if (now - lastSampledWallMs < 1_600L) return@collect
                lastSampledWallMs = now
                val sampled = sampleColors(positionMs)
                if (sampled != null) {
                    _palette.value = sampled
                }
            }
        }
    }

    fun bind(uriString: String) {
        if (boundUri == uriString) return
        scope.launch {
            releaseRetrieverInternal()
            boundUri = uriString
            lastSampledWallMs = 0L
            _palette.value = AmbientGlowPalette()
            val scheme = Uri.parse(uriString).scheme?.lowercase()
            if (scheme !in setOf("file", "content")) return@launch
            val r = MediaMetadataRetriever()
            try {
                val uri = Uri.parse(uriString)
                if (scheme == "file" && !uri.path.isNullOrBlank()) {
                    r.setDataSource(uri.path)
                } else {
                    r.setDataSource(context, uri)
                }
                retriever = r
            } catch (_: Exception) {
                try {
                    r.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun requestSample(positionMs: Long) {
        sampleRequests.tryEmit(positionMs.coerceAtLeast(0L))
    }

    fun release() {
        scope.launch {
            releaseRetrieverInternal()
            boundUri = null
        }
    }

    private fun sampleColors(positionMs: Long): AmbientGlowPalette? {
        val r = retriever ?: return null
        val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
        val bmp: Bitmap = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 24, 14)
            } else {
                r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Exception) {
            null
        } ?: return null

        return try {
            val w = bmp.width
            val h = bmp.height
            if (w < 4 || h < 4) return null
            val midX = w / 2
            val left = averageRegion(bmp, 0, 0, midX, h)
            val right = averageRegion(bmp, midX, 0, w, h)
            AmbientGlowPalette(leftArgb = boostAmbient(left), rightArgb = boostAmbient(right))
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun averageRegion(bmp: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val stepX = maxOf(1, (x1 - x0) / 6)
        val stepY = maxOf(1, (y1 - y0) / 4)
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                val px = bmp.getPixel(x, y)
                rSum += AndroidColor.red(px)
                gSum += AndroidColor.green(px)
                bSum += AndroidColor.blue(px)
                count++
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return AndroidColor.rgb(24, 40, 56)
        return AndroidColor.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
    }

    private fun boostAmbient(rgb: Int): Long {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(rgb, hsv)
        hsv[1] = (hsv[1] * 1.35f).coerceIn(0.22f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.24f, 0.62f)
        val boosted = AndroidColor.HSVToColor(255, hsv)
        return boosted.toLong() and 0xFFFFFFFFL
    }

    private fun releaseRetrieverInternal() {
        retriever?.let {
            try {
                it.release()
            } catch (_: Exception) {
            }
        }
        retriever = null
    }
}

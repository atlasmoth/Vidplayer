package ebuka.vidplayer.core.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualIndexDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

data class SampledKeyframe(
    val timestampMs: Long,
    val bitmap: Bitmap,
)

class KeyframeSampler(
    private val context: Context,
) {
    fun computeSampleTimestampsMs(
        durationMs: Long,
        density: VisualIndexDensity,
    ): List<Long> {
        if (durationMs <= 0L) return listOf(1_000L)
        val baseCount = when {
            durationMs < 30_000L -> 3
            durationMs < 180_000L -> 5
            durationMs < 900_000L -> 10
            durationMs < 3_600_000L -> 20
            else -> 32
        }
        val maxCap = when (density) {
            VisualIndexDensity.FAST -> 12
            VisualIndexDensity.BALANCED -> 36
            VisualIndexDensity.DEEP -> 60
        }
        val minFloor = if (durationMs < 10_000L) 1 else 2
        val count = (baseCount * density.scaleFactor).roundToInt().coerceIn(minFloor, maxCap)
        if (count == 1) return listOf((durationMs * 0.25).toLong().coerceAtLeast(0L))

        val startMs = (durationMs * 0.05).toLong()
        val endMs = (durationMs * 0.95).toLong().coerceAtLeast(startMs + 1L)
        val span = (endMs - startMs).coerceAtLeast(1L)
        return List(count) { idx ->
            startMs + (span * idx) / (count - 1)
        }.distinct()
    }

    suspend fun sampleFrames(
        video: VideoItem,
        density: VisualIndexDensity,
        onFrame: suspend (SampledKeyframe) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val scheme = runCatching { Uri.parse(video.uri).scheme?.lowercase() }.getOrNull()
        val isLocal = scheme == "file" || scheme == "content"
        if (!isLocal) {
            return@withContext sampleFromThumbnailFallback(video, onFrame)
        }

        val retriever = MediaMetadataRetriever()
        var extractedCount = 0
        try {
            val uri = Uri.parse(video.uri)
            if (scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }

            val resolvedDuration = video.durationMs.takeIf { it > 0L }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: 0L

            val timestamps = computeSampleTimestampsMs(resolvedDuration, density)
            for (tsMs in timestamps) {
                val bmp = decodeScaledFrame(retriever, tsMs) ?: continue
                try {
                    onFrame(SampledKeyframe(timestampMs = tsMs, bitmap = bmp))
                    extractedCount++
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        if (extractedCount == 0) {
            extractedCount = sampleFromThumbnailFallback(video, onFrame)
        }
        extractedCount
    }

    suspend fun extractSingleFrame(uriString: String, positionMs: Long): Bitmap? = withContext(Dispatchers.IO) {
        val scheme = runCatching { Uri.parse(uriString).scheme?.lowercase() }.getOrNull()
        if (scheme != "file" && scheme != "content") return@withContext null
        val retriever = MediaMetadataRetriever()
        try {
            val uri = Uri.parse(uriString)
            if (scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            decodeScaledFrame(retriever, positionMs.coerceAtLeast(0L))
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun sampleFromThumbnailFallback(
        video: VideoItem,
        onFrame: suspend (SampledKeyframe) -> Unit,
    ): Int {
        val path = video.thumbnailPath ?: return 0
        if (path.startsWith("http://") || path.startsWith("https://")) return 0
        val file = File(path)
        if (!file.exists()) return 0
        val bmp = try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        } ?: return 0
        return try {
            onFrame(SampledKeyframe(timestampMs = 0L, bitmap = bmp))
            1
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun decodeScaledFrame(retriever: MediaMetadataRetriever, positionMs: Long): Bitmap? {
        val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    FRAME_TARGET_DIM,
                    FRAME_TARGET_DIM,
                )
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val FRAME_TARGET_DIM = 384
    }
}

package ebuka.vidplayer.core.search

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualIndexDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

class KeyframeSampler(
    private val context: Context,
) {
    fun computeSampleTimestampsMs(
        durationMs: Long,
        density: VisualIndexDensity,
    ): List<Long> {
        if (durationMs <= 0L) return listOf(1_000L)
        val count = when (density) {
            VisualIndexDensity.FAST -> when {
                durationMs < 180_000L -> 2
                durationMs < 900_000L -> 3
                else -> 4
            }
            VisualIndexDensity.BALANCED -> when {
                durationMs < 30_000L -> 3
                durationMs < 180_000L -> 4
                durationMs < 900_000L -> 6
                else -> 8
            }
            VisualIndexDensity.DEEP -> when {
                durationMs < 30_000L -> 4
                durationMs < 180_000L -> 8
                durationMs < 900_000L -> 12
                else -> 16
            }
        }
        if (count <= 1) return listOf((durationMs * 0.25).toLong().coerceAtLeast(0L))

        val startMs = (durationMs * 0.08).toLong()
        val endMs = (durationMs * 0.92).toLong().coerceAtLeast(startMs + 1L)
        val span = (endMs - startMs).coerceAtLeast(1L)
        return List(count) { idx ->
            startMs + (span * idx) / (count - 1)
        }.distinct()
    }

    suspend fun readCachedThumbnailBytes(video: VideoItem): ByteArray? = withContext(Dispatchers.IO) {
        val path = video.thumbnailPath ?: return@withContext null
        if (path.startsWith("http://") || path.startsWith("https://")) return@withContext null
        val file = File(path)
        if (!file.exists() || file.length() <= 0L || file.length() > MAX_CACHED_THUMB_BYTES) {
            return@withContext null
        }
        runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    suspend fun extractSingleFrameBytes(video: VideoItem): ByteArray? = withContext(Dispatchers.IO) {
        val scheme = runCatching { Uri.parse(video.uri).scheme?.lowercase() }.getOrNull()
        if (scheme != "file" && scheme != "content") return@withContext null
        val retriever = MediaMetadataRetriever()
        try {
            val uri = Uri.parse(video.uri)
            if (scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val duration = video.durationMs.takeIf { it > 0L }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: 5_000L
            val targetMs = (duration * 0.20).toLong().coerceAtLeast(500L)
            val bmp = decodeScaledFrame(retriever, targetMs) ?: return@withContext null
            try {
                encodeJpegBytes(bmp)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun extractFramesToJpegBytes(
        video: VideoItem,
        density: VisualIndexDensity,
    ): List<Pair<Long, ByteArray>> = withContext(Dispatchers.IO) {
        val scheme = runCatching { Uri.parse(video.uri).scheme?.lowercase() }.getOrNull()
        val isLocal = scheme == "file" || scheme == "content"
        if (!isLocal) {
            val thumb = readCachedThumbnailBytes(video)
            return@withContext if (thumb != null) listOf(0L to thumb) else emptyList()
        }

        val retriever = MediaMetadataRetriever()
        val frames = ArrayList<Pair<Long, ByteArray>>()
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
                val bytes = try {
                    encodeJpegBytes(bmp)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
                if (bytes != null && bytes.isNotEmpty()) {
                    frames += tsMs to bytes
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        if (frames.isEmpty()) {
            val thumb = readCachedThumbnailBytes(video)
            if (thumb != null) {
                frames += 0L to thumb
            }
        }
        frames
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

    private fun encodeJpegBytes(bitmap: Bitmap): ByteArray? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val scaled = if (w > FRAME_TARGET_DIM || h > FRAME_TARGET_DIM) {
                val ratio = minOf(FRAME_TARGET_DIM.toFloat() / w, FRAME_TARGET_DIM.toFloat() / h)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (w * ratio).toInt().coerceAtLeast(32),
                    (h * ratio).toInt().coerceAtLeast(32),
                    true,
                )
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream(16 * 1024)
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            if (scaled !== bitmap) scaled.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val FRAME_TARGET_DIM = 320
        private const val JPEG_QUALITY = 82
        private const val MAX_CACHED_THUMB_BYTES = 2 * 1024 * 1024L
    }
}

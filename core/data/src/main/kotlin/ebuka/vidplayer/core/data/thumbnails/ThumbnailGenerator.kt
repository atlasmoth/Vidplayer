package ebuka.vidplayer.core.data.thumbnails

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.frame.FrameExtractor
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

data class ExtractedMediaMeta(
    val thumbnailPath: String?,
    val durationMs: Long,
)

class ThumbnailGenerator(private val context: Context) {

    private val cacheDir: File by lazy {
        File(context.cacheDir, "vidplayer_thumbs").apply { mkdirs() }
    }

    private val concurrencyGate = Semaphore(permits = 2)

    // FrameExtractor requires single-thread access per instance.
    private val extractorDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "vidplayer-frame-extractor").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    fun cacheSizeBytes(): Long =
        cacheDir.listFiles()?.sumOf { it.length() } ?: 0L

    fun clearCache(): Long {
        val files = cacheDir.listFiles() ?: return 0L
        var freed = 0L
        for (file in files) {
            freed += file.length()
            file.delete()
        }
        return freed
    }

    suspend fun generateIfNeeded(video: VideoItem): ExtractedMediaMeta = withContext(Dispatchers.IO) {
        if (video.uri.startsWith("http://") || video.uri.startsWith("https://")) {
            return@withContext ExtractedMediaMeta(video.thumbnailPath, video.durationMs)
        }

        val targetFile = File(cacheDir, "${video.id}_${video.modifiedAtMs}.jpg")
        if (targetFile.exists() && targetFile.length() > 0L && video.durationMs > 0L) {
            return@withContext ExtractedMediaMeta(targetFile.absolutePath, video.durationMs)
        }

        concurrencyGate.withPermit {
            val existingThumb = if (targetFile.exists() && targetFile.length() > 0L) {
                targetFile.absolutePath
            } else {
                null
            }

            val duration = if (video.durationMs > 0L) video.durationMs else extractDuration(video.uri)
            if (existingThumb != null) {
                return@withPermit ExtractedMediaMeta(existingThumb, duration)
            }

            val savedPath = extractAndSaveWithMedia3(video.uri, targetFile)
                ?: extractAndSaveWithRetriever(video.uri, duration, targetFile)

            ExtractedMediaMeta(savedPath, duration)
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun extractAndSaveWithMedia3(uriString: String, targetFile: File): String? =
        withContext(extractorDispatcher) {
            runCatching {
                val mediaItem = MediaItem.fromUri(Uri.parse(uriString))
                FrameExtractor.Builder(context, mediaItem).build().use { extractor ->
                    val frame = extractor.thumbnail.await()
                    val bmp = frame.bitmap
                    if (bmp.isRecycled) return@use null
                    val scaled = scaleDown(bmp, maxDimension = 640)
                    try {
                        writeJpeg(scaled, targetFile)
                        targetFile.absolutePath
                    } finally {
                        if (scaled !== bmp && !scaled.isRecycled) scaled.recycle()
                    }
                }
            }.getOrNull()
        }

    private suspend fun extractAndSaveWithRetriever(
        uriString: String,
        durationMs: Long,
        targetFile: File,
    ): String? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uriString))
            val sampleUs = if (durationMs > 10_000L) (durationMs * 150L) else 1_000_000L
            val bmp = retriever.getFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return@withContext null
            if (bmp.isRecycled) return@withContext null
            val scaled = scaleDown(bmp, maxDimension = 640)
            try {
                writeJpeg(scaled, targetFile)
                targetFile.absolutePath
            } finally {
                if (scaled !== bmp && !scaled.isRecycled) scaled.recycle()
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

    private suspend fun extractDuration(uriString: String): Long = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uriString))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun scaleDown(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDimension) return bitmap
        val ratio = maxDimension.toFloat() / maxSide.toFloat()
        val width = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun writeJpeg(bitmap: Bitmap, destination: File) {
        val tmp = File(destination.parentFile, "${destination.name}.tmp")
        FileOutputStream(tmp).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
        tmp.renameTo(destination)
    }
}

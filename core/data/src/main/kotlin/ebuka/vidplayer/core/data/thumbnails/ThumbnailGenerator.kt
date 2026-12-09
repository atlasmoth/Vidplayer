package ebuka.vidplayer.core.data.thumbnails

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Point
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.frame.FrameExtractor
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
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

    private val concurrencyGate = Semaphore(permits = 4)
    private val activeVisibleRequests = AtomicInteger(0)

    // FrameExtractor requires single-thread access per instance.
    private val media3Dispatcher = Executors.newSingleThreadExecutor { runnable ->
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

    fun findExistingCachedPath(videoId: String, modifiedAtMs: Long): String? {
        val primary = targetFileFor(videoId, modifiedAtMs)
        if (primary.exists() && primary.length() > 0L) return primary.absolutePath
        val legacyJpg = File(cacheDir, "${videoId}_${modifiedAtMs}.jpg")
        if (legacyJpg.exists() && legacyJpg.length() > 0L) return legacyJpg.absolutePath
        return null
    }

    suspend fun generateIfNeeded(
        video: VideoItem,
        isBackgroundPreload: Boolean = false,
    ): ExtractedMediaMeta = withContext(Dispatchers.IO) {
        if (video.uri.startsWith("http://") || video.uri.startsWith("https://")) {
            return@withContext ExtractedMediaMeta(video.thumbnailPath, video.durationMs)
        }

        val existing = findExistingCachedPath(video.id, video.modifiedAtMs)
        if (existing != null && video.durationMs > 0L) {
            return@withContext ExtractedMediaMeta(existing, video.durationMs)
        }

        if (isBackgroundPreload) {
            while (activeVisibleRequests.get() > 0) {
                delay(80L)
            }
        } else {
            activeVisibleRequests.incrementAndGet()
        }

        try {
            var lastDuration = video.durationMs
            for (attempt in 0 until MAX_RETRIES) {
                if (attempt > 0) {
                    delay(RETRY_BACKOFF_MS[attempt - 1])
                }

                val outcome = concurrencyGate.withPermit {
                    extractOnce(video, lastDuration)
                }

                if (outcome.meta.durationMs > 0L) {
                    lastDuration = outcome.meta.durationMs
                }
                if (outcome.meta.thumbnailPath != null || !outcome.retryable) {
                    return@withContext outcome.meta
                }
            }
            ExtractedMediaMeta(null, lastDuration)
        } finally {
            if (!isBackgroundPreload) {
                activeVisibleRequests.decrementAndGet()
            }
        }
    }

    private data class AttemptOutcome(
        val meta: ExtractedMediaMeta,
        val retryable: Boolean,
    )

    private suspend fun extractOnce(video: VideoItem, knownDurationMs: Long): AttemptOutcome {
        val rechecked = findExistingCachedPath(video.id, video.modifiedAtMs)
        if (rechecked != null && knownDurationMs > 0L) {
            return AttemptOutcome(ExtractedMediaMeta(rechecked, knownDurationMs), retryable = false)
        }

        val targetFile = targetFileFor(video.id, video.modifiedAtMs)
        val uri = Uri.parse(video.uri)

        if (rechecked != null) {
            val dur = extractDurationOnly(uri)
            return AttemptOutcome(ExtractedMediaMeta(rechecked, dur), retryable = false)
        }

        val retrieverOutcome = extractFastWithRetriever(uri, knownDurationMs, targetFile)
        if (retrieverOutcome.meta.thumbnailPath != null || !retrieverOutcome.retryable) {
            return retrieverOutcome
        }

        val docThumbPath = extractWithDocumentsProvider(uri, targetFile)
        if (docThumbPath != null) {
            return AttemptOutcome(
                ExtractedMediaMeta(docThumbPath, retrieverOutcome.meta.durationMs),
                retryable = false,
            )
        }

        val media3Path = extractAndSaveWithMedia3(uri, targetFile)
        return AttemptOutcome(
            ExtractedMediaMeta(media3Path, retrieverOutcome.meta.durationMs),
            retryable = media3Path == null,
        )
    }

    private fun extractFastWithRetriever(
        uri: Uri,
        knownDurationMs: Long,
        targetFile: File,
    ): AttemptOutcome {
        val retriever = MediaMetadataRetriever()
        var duration = knownDurationMs
        try {
            setDataSourceCompat(retriever, uri)
            if (duration <= 0L) {
                duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            }
            val sampleUs = when {
                duration > 20_000L -> (duration * 120L).coerceAtMost(60_000_000L)
                duration > 4_000L -> duration * 250L
                else -> 500_000L
            }
            val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    sampleUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    THUMB_MAX_WIDTH,
                    THUMB_MAX_HEIGHT,
                ) ?: retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    THUMB_MAX_WIDTH,
                    THUMB_MAX_HEIGHT,
                )
            } else {
                retriever.getFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            }

            if (bmp == null || bmp.isRecycled) {
                return AttemptOutcome(ExtractedMediaMeta(null, duration), retryable = true)
            }

            val savedPath = saveScaled(bmp, targetFile, recycleSource = true)
            return AttemptOutcome(ExtractedMediaMeta(savedPath, duration), retryable = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: FileNotFoundException) {
            return AttemptOutcome(ExtractedMediaMeta(null, duration), retryable = false)
        } catch (_: SecurityException) {
            return AttemptOutcome(ExtractedMediaMeta(null, duration), retryable = false)
        } catch (_: Exception) {
            return AttemptOutcome(ExtractedMediaMeta(null, duration), retryable = true)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun setDataSourceCompat(retriever: MediaMetadataRetriever, uri: Uri) {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            retriever.setDataSource(uri.path)
        } else {
            retriever.setDataSource(context, uri)
        }
    }

    private fun extractWithDocumentsProvider(uri: Uri, targetFile: File): String? {
        if (uri.scheme != "content") return null
        return try {
            val bmp = DocumentsContract.getDocumentThumbnail(
                context.contentResolver,
                uri,
                Point(THUMB_MAX_WIDTH, THUMB_MAX_HEIGHT),
                null,
            ) ?: return null
            if (bmp.isRecycled) return null
            saveScaled(bmp, targetFile, recycleSource = true)
        } catch (_: Exception) {
            null
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun extractAndSaveWithMedia3(uri: Uri, targetFile: File): String? =
        withContext(media3Dispatcher) {
            runCatching {
                val mediaItem = MediaItem.fromUri(uri)
                FrameExtractor.Builder(context, mediaItem).build().use { extractor ->
                    val bmp = extractor.thumbnail.await().bitmap
                    if (bmp.isRecycled) return@use null
                    saveScaled(bmp, targetFile, recycleSource = false)
                }
            }.getOrNull()
        }

    private fun extractDurationOnly(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            setDataSourceCompat(retriever, uri)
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

    private fun saveScaled(bitmap: Bitmap, targetFile: File, recycleSource: Boolean): String {
        val scaled = scaleDown(bitmap, THUMB_MAX_WIDTH)
        return try {
            writeCompressed(scaled, targetFile)
            targetFile.absolutePath
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
            if (recycleSource && !bitmap.isRecycled) bitmap.recycle()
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

    private fun writeCompressed(bitmap: Bitmap, destination: File) {
        val tmp = File(destination.parentFile, "${destination.name}.tmp")
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.JPEG
        }
        FileOutputStream(tmp).use { out ->
            bitmap.compress(format, 76, out)
        }
        tmp.renameTo(destination)
    }

    private fun targetFileFor(videoId: String, modifiedAtMs: Long): File {
        val ext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "webp" else "jpg"
        return File(cacheDir, "${videoId}_${modifiedAtMs}.$ext")
    }

    companion object {
        private const val THUMB_MAX_WIDTH = 480
        private const val THUMB_MAX_HEIGHT = 270
        private const val MAX_RETRIES = 3
        private val RETRY_BACKOFF_MS = longArrayOf(180L, 480L)
    }
}

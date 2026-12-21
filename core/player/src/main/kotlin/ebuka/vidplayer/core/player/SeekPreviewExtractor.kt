package ebuka.vidplayer.core.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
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

class SeekPreviewExtractor(private val context: Context) {

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "vidplayer-seek-preview").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val requests = MutableSharedFlow<Long>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val frameCache = LruCache<Long, Bitmap>(64)
    private var retriever: MediaMetadataRetriever? = null
    private var boundUri: String? = null
    private var lastExtractedBucket: Long = Long.MIN_VALUE

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    init {
        scope.launch {
            requests.collect { positionMs ->
                val bucket = positionMs / 500L
                if (bucket == lastExtractedBucket && _previewBitmap.value != null) return@collect
                lastExtractedBucket = bucket
                val cached = frameCache.get(bucket)
                if (cached != null && !cached.isRecycled) {
                    _previewBitmap.value = cached
                    return@collect
                }
                val bmp = decodeFrame(positionMs)
                if (bmp != null) {
                    frameCache.put(bucket, bmp)
                    _previewBitmap.value = bmp
                }
            }
        }
    }

    fun bind(uriString: String) {
        if (boundUri == uriString) return
        scope.launch {
            releaseRetrieverInternal()
            frameCache.evictAll()
            boundUri = uriString
            lastExtractedBucket = Long.MIN_VALUE
            _previewBitmap.value = null
            if (uriString.startsWith("http://") || uriString.startsWith("https://")) return@launch
            val r = MediaMetadataRetriever()
            try {
                val uri = Uri.parse(uriString)
                if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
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

    fun requestFrameAt(positionMs: Long) {
        requests.tryEmit(positionMs.coerceAtLeast(0L))
    }

    fun clearPreview() {
        lastExtractedBucket = Long.MIN_VALUE
        _previewBitmap.value = null
    }

    fun release() {
        scope.launch {
            releaseRetrieverInternal()
            frameCache.evictAll()
            boundUri = null
            _previewBitmap.value = null
        }
    }

    private fun decodeFrame(positionMs: Long): Bitmap? {
        val r = retriever ?: return null
        val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                r.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    416,
                    234,
                )
            } else {
                r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Exception) {
            null
        }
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

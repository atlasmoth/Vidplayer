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

data class FilmstripFrame(
    val positionMs: Long,
    val bitmap: Bitmap?,
    val isCenter: Boolean,
)

class FilmstripExtractor(private val context: Context) {

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "vidplayer-filmstrip").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val requests = MutableSharedFlow<Pair<Long, Long>>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val frameCache = LruCache<Long, Bitmap>(40)
    private var retriever: MediaMetadataRetriever? = null
    private var boundUri: String? = null

    private val _frames = MutableStateFlow<List<FilmstripFrame>>(emptyList())
    val frames: StateFlow<List<FilmstripFrame>> = _frames.asStateFlow()

    init {
        scope.launch {
            requests.collect { (centerMs, durationMs) ->
                val dur = durationMs.coerceAtLeast(1L)
                val step = (dur / 40L).coerceIn(2_000L, 12_000L)
                val slots = listOf(-2, -1, 0, 1, 2).map { offset ->
                    val ts = (centerMs + offset * step).coerceIn(0L, dur)
                    ts to (offset == 0)
                }

                // Publish cached frames immediately for instant visual feedback
                val initial = slots.map { (ts, isCenter) ->
                    FilmstripFrame(ts, frameCache.get(ts / 1_000L), isCenter)
                }
                _frames.value = initial

                // Decode missing frames prioritizing center first, then neighbors
                val decodeOrder = listOf(2, 1, 3, 0, 4)
                val mutable = initial.toMutableList()
                for (idx in decodeOrder) {
                    val slot = mutable[idx]
                    if (slot.bitmap != null) continue
                    val bucket = slot.positionMs / 1_000L
                    val decoded = frameCache.get(bucket) ?: decodeScaled(slot.positionMs)?.also {
                        frameCache.put(bucket, it)
                    }
                    if (decoded != null) {
                        mutable[idx] = slot.copy(bitmap = decoded)
                        _frames.value = mutable.toList()
                    }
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
            _frames.value = emptyList()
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

    fun requestFilmstrip(centerMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        requests.tryEmit(centerMs.coerceAtLeast(0L) to durationMs)
    }

    fun clear() {
        _frames.value = emptyList()
    }

    fun release() {
        scope.launch {
            releaseRetrieverInternal()
            frameCache.evictAll()
            boundUri = null
            _frames.value = emptyList()
        }
    }

    private fun decodeScaled(positionMs: Long): Bitmap? {
        val r = retriever ?: return null
        val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                r.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    192,
                    108,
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

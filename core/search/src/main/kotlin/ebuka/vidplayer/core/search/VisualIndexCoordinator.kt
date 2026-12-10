package ebuka.vidplayer.core.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.db.VideoEmbeddingDao
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.model.VisualIndexProgress
import ebuka.vidplayer.core.model.VisualModelState
import ebuka.vidplayer.core.model.VisualSearchHit
import ebuka.vidplayer.core.search.work.VisualIndexWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PendingVisualFrameQuery(
    val label: String,
    val bitmap: Bitmap,
    val excludeVideoId: String? = null,
)

class VisualIndexCoordinator(
    private val context: Context,
    private val videoDao: VideoDao,
    private val embeddingDao: VideoEmbeddingDao,
    private val preferencesRepository: PreferencesRepository,
    val modelManager: VisualModelManager,
    private val embeddingClient: LiteRtEmbeddingClient,
    private val keyframeSampler: KeyframeSampler,
    private val vectorIndexStore: VectorIndexStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private data class WorkerRuntimeState(
        val isRunning: Boolean = false,
        val currentVideoTitle: String? = null,
        val pausedForPlayback: Boolean = false,
        val lastError: String? = null,
    )

    private val workerState = MutableStateFlow(WorkerRuntimeState())

    private val _pendingFrameQuery = MutableStateFlow<PendingVisualFrameQuery?>(null)
    val pendingFrameQuery: StateFlow<PendingVisualFrameQuery?> = _pendingFrameQuery.asStateFlow()

    val modelState: StateFlow<VisualModelState> = modelManager.state

    val indexProgress: StateFlow<VisualIndexProgress> = combine(
        workerState,
        embeddingDao.observeIndexedVideoCount(VisualModelManager.MODEL_VERSION),
        videoDao.observeTotalCount(),
        embeddingDao.observeTotalEmbeddingCount(VisualModelManager.MODEL_VERSION),
    ) { runtime, indexed, total, embeddings ->
        VisualIndexProgress(
            isRunning = runtime.isRunning,
            indexedVideos = indexed.coerceAtMost(total),
            totalVideos = total,
            totalEmbeddings = embeddings,
            currentVideoTitle = runtime.currentVideoTitle,
            pausedForPlayback = runtime.pausedForPlayback,
            lastError = runtime.lastError,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = VisualIndexProgress(),
    )

    fun activeBackendLabel(): String = embeddingClient.activeBackend()

    fun downloadModelAndStartIndexing() {
        modelManager.startDownload {
            scope.launch {
                preferencesRepository.setVisualSearchEnabled(true)
                scheduleIndexing(forceReindex = false, ignoreChargingConstraint = true)
            }
        }
    }

    fun cancelModelDownload() {
        modelManager.cancelDownload()
    }

    fun deleteModelAndIndex() {
        pauseIndexing()
        scope.launch {
            embeddingClient.release()
            modelManager.deleteModel()
            embeddingDao.deleteAll()
            vectorIndexStore.clear()
            preferencesRepository.setVisualSearchEnabled(false)
        }
    }

    fun scheduleIndexing(
        forceReindex: Boolean = false,
        ignoreChargingConstraint: Boolean = false,
    ) {
        if (!modelManager.isModelReady()) return
        scope.launch {
            val prefs = preferencesRepository.preferences.first()
            val requireCharging = prefs.visualIndexChargingOnly && !ignoreChargingConstraint
            val constraints = Constraints.Builder()
                .setRequiresCharging(requireCharging)
                .build()
            val request = OneTimeWorkRequestBuilder<VisualIndexWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(VisualIndexWorker.KEY_FORCE_REINDEX to forceReindex))
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                VisualIndexWorker.WORK_NAME,
                if (forceReindex) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
            workerState.update {
                it.copy(
                    isRunning = true,
                    pausedForPlayback = false,
                    lastError = null,
                )
            }
        }
    }

    fun pauseIndexing() {
        WorkManager.getInstance(context).cancelUniqueWork(VisualIndexWorker.WORK_NAME)
        workerState.update {
            it.copy(isRunning = false, currentVideoTitle = null, pausedForPlayback = false)
        }
    }

    fun clearIndexOnly() {
        pauseIndexing()
        scope.launch {
            embeddingDao.deleteAll()
            vectorIndexStore.clear()
        }
    }

    fun submitFrameSearchFromPlayer(label: String, bitmap: Bitmap, excludeVideoId: String? = null) {
        _pendingFrameQuery.value = PendingVisualFrameQuery(
            label = label,
            bitmap = bitmap,
            excludeVideoId = excludeVideoId,
        )
    }

    fun consumePendingFrameQuery(): PendingVisualFrameQuery? {
        val current = _pendingFrameQuery.value
        _pendingFrameQuery.value = null
        return current
    }

    suspend fun extractFrameForSimilarSearch(uriString: String, positionMs: Long): Bitmap? =
        keyframeSampler.extractSingleFrame(uriString, positionMs)

    suspend fun searchByText(
        query: String,
        activeSourceId: String?,
        lockedSourceIds: Set<String>,
    ): List<VisualSearchHit> {
        if (!modelManager.isModelReady()) return emptyList()
        val vec = embeddingClient.embedQueryText(query) ?: return emptyList()
        return vectorIndexStore.search(
            queryVector = vec,
            activeSourceId = activeSourceId,
            lockedSourceIds = lockedSourceIds,
            minScore = TEXT_SEARCH_MIN_SCORE,
        )
    }

    suspend fun searchByImageUri(
        imageUri: Uri,
        activeSourceId: String?,
        lockedSourceIds: Set<String>,
    ): List<VisualSearchHit> {
        if (!modelManager.isModelReady()) return emptyList()
        val bitmap = decodeScaledUriBitmap(imageUri) ?: return emptyList()
        return try {
            val vec = embeddingClient.embedBitmap(bitmap) ?: return emptyList()
            vectorIndexStore.search(
                queryVector = vec,
                activeSourceId = activeSourceId,
                lockedSourceIds = lockedSourceIds,
                minScore = IMAGE_SEARCH_MIN_SCORE,
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    suspend fun searchByBitmap(
        bitmap: Bitmap,
        activeSourceId: String?,
        lockedSourceIds: Set<String>,
        excludeVideoId: String? = null,
    ): List<VisualSearchHit> {
        if (!modelManager.isModelReady()) return emptyList()
        val vec = embeddingClient.embedBitmap(bitmap) ?: return emptyList()
        return vectorIndexStore.search(
            queryVector = vec,
            activeSourceId = activeSourceId,
            lockedSourceIds = lockedSourceIds,
            excludeVideoId = excludeVideoId,
            minScore = IMAGE_SEARCH_MIN_SCORE,
        )
    }

    suspend fun searchSimilarToVideo(
        videoId: String,
        fallbackThumbnailPath: String?,
        activeSourceId: String?,
        lockedSourceIds: Set<String>,
    ): List<VisualSearchHit> {
        if (!modelManager.isModelReady()) return emptyList()
        var queryVec = vectorIndexStore.averageVisualEmbedding(videoId)
        if (queryVec == null && fallbackThumbnailPath != null && !fallbackThumbnailPath.startsWith("http")) {
            val file = File(fallbackThumbnailPath)
            if (file.exists()) {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                }
                if (bmp != null) {
                    try {
                        queryVec = embeddingClient.embedBitmap(bmp)
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            }
        }
        val vec = queryVec ?: return emptyList()
        return vectorIndexStore.search(
            queryVector = vec,
            activeSourceId = activeSourceId,
            lockedSourceIds = lockedSourceIds,
            excludeVideoId = videoId,
            minScore = IMAGE_SEARCH_MIN_SCORE,
        )
    }

    internal fun markWorkerStarted(totalVideos: Int, initialIndexed: Int) {
        workerState.update {
            it.copy(
                isRunning = true,
                pausedForPlayback = false,
                lastError = null,
            )
        }
    }

    internal fun markPausedForPlayback(paused: Boolean, currentTitle: String?) {
        workerState.update {
            it.copy(
                isRunning = true,
                pausedForPlayback = paused,
                currentVideoTitle = currentTitle,
            )
        }
    }

    internal fun markWorkerFinished(error: String? = null) {
        workerState.update {
            it.copy(
                isRunning = false,
                currentVideoTitle = null,
                pausedForPlayback = false,
                lastError = error,
            )
        }
    }

    private suspend fun decodeScaledUriBitmap(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / (sample * 2) >= 384) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val TEXT_SEARCH_MIN_SCORE = 0.22f
        private const val IMAGE_SEARCH_MIN_SCORE = 0.30f
    }
}

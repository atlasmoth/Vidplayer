package ebuka.vidplayer.core.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.model.ChapterMarker
import ebuka.vidplayer.core.model.VisualIndexProgress
import ebuka.vidplayer.core.model.VisualModelState
import ebuka.vidplayer.core.model.VisualSearchHit
import ebuka.vidplayer.core.search.work.VisualIndexWorker
import ebuka.vidplayer.core.search.work.VisualModelDownloadWorker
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
import java.util.concurrent.TimeUnit

data class PendingVisualFrameQuery(
    val label: String,
    val bitmap: Bitmap,
    val excludeVideoId: String? = null,
)

data class PendingVisualImageUriQuery(
    val uri: Uri,
    val label: String = "Image search",
)

class VisualIndexCoordinator(
    private val context: Context,
    private val videoDao: VideoDao,
    private val libraryRepository: LibraryRepository,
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

    private val _pendingImageUriQuery = MutableStateFlow<PendingVisualImageUriQuery?>(null)
    val pendingImageUriQuery: StateFlow<PendingVisualImageUriQuery?> = _pendingImageUriQuery.asStateFlow()

    val modelState: StateFlow<VisualModelState> = modelManager.state

    val indexProgress: StateFlow<VisualIndexProgress> = combine(
        workerState,
        vectorIndexStore.stats,
        videoDao.observeTotalCount(),
    ) { runtime, stats, total ->
        VisualIndexProgress(
            isRunning = runtime.isRunning,
            indexedVideos = stats.indexedVideos.coerceAtMost(total),
            totalVideos = total,
            totalEmbeddings = stats.totalEmbeddings,
            currentVideoTitle = runtime.currentVideoTitle,
            pausedForPlayback = runtime.pausedForPlayback,
            lastError = runtime.lastError,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = VisualIndexProgress(),
    )

    init {
        val wm = WorkManager.getInstance(context)
        scope.launch {
            combine(
                wm.getWorkInfosForUniqueWorkFlow(VisualIndexWorker.WORK_NAME),
                wm.getWorkInfosForUniqueWorkFlow(VisualModelDownloadWorker.WORK_NAME),
            ) { indexInfos, downloadChainInfos ->
                indexInfos to downloadChainInfos
            }.collect { (indexInfos, downloadChainInfos) ->
                val downloadActive = downloadChainInfos.any { info ->
                    info.tags.any { it.endsWith("VisualModelDownloadWorker") } &&
                        (info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.RUNNING)
                }
                if (downloadActive) {
                    modelManager.markDownloadEnqueued()
                } else {
                    modelManager.refreshState()
                }

                val indexActive = indexInfos.any {
                    it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
                } || downloadChainInfos.any { info ->
                    info.tags.any { it.endsWith("VisualIndexWorker") } &&
                        info.state == WorkInfo.State.RUNNING
                }
                workerState.update { current ->
                    if (indexActive && !current.isRunning) {
                        current.copy(isRunning = true, lastError = null)
                    } else if (!indexActive && current.isRunning) {
                        current.copy(isRunning = false, currentVideoTitle = null, pausedForPlayback = false)
                    } else {
                        current
                    }
                }
            }
        }
        scope.launch {
            libraryRepository.newlySyncedVideos.collect { added ->
                if (added > 0 && modelManager.isModelReady()) {
                    val prefs = preferencesRepository.preferences.first()
                    if (prefs.visualSearchEnabled) {
                        scheduleIndexing(forceReindex = false, ignoreChargingConstraint = false)
                    }
                }
            }
        }
    }

    fun activeBackendLabel(): String = embeddingClient.activeBackend()

    fun downloadModelAndStartIndexing() {
        if (modelManager.isModelReady()) {
            scope.launch {
                preferencesRepository.setVisualSearchEnabled(true)
                scheduleIndexing(forceReindex = false, ignoreChargingConstraint = true)
            }
            return
        }

        modelManager.markDownloadEnqueued()

        val downloadConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val downloadRequest = OneTimeWorkRequestBuilder<VisualModelDownloadWorker>()
            .setConstraints(downloadConstraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
            .build()

        val indexRequest = OneTimeWorkRequestBuilder<VisualIndexWorker>()
            .setInputData(workDataOf(VisualIndexWorker.KEY_FORCE_REINDEX to false))
            .build()

        WorkManager.getInstance(context)
            .beginUniqueWork(
                VisualModelDownloadWorker.WORK_NAME,
                ExistingWorkPolicy.KEEP,
                downloadRequest,
            )
            .then(indexRequest)
            .enqueue()
    }

    fun cancelModelDownload() {
        WorkManager.getInstance(context).cancelUniqueWork(VisualModelDownloadWorker.WORK_NAME)
        modelManager.markCancelled()
    }

    fun deleteModelAndIndex() {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(VisualModelDownloadWorker.WORK_NAME)
        wm.cancelUniqueWork(VisualIndexWorker.WORK_NAME)
        workerState.update {
            it.copy(isRunning = false, currentVideoTitle = null, pausedForPlayback = false)
        }
        scope.launch {
            embeddingClient.release()
            modelManager.deleteModel()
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

    fun scheduleStage2OnCharger() {
        if (!modelManager.isModelReady()) return
        val constraints = Constraints.Builder()
            .setRequiresCharging(true)
            .build()
        val request = OneTimeWorkRequestBuilder<VisualIndexWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(VisualIndexWorker.KEY_FORCE_REINDEX to false))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            STAGE2_CHARGER_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun pauseIndexing() {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(VisualIndexWorker.WORK_NAME)
        wm.cancelUniqueWork(STAGE2_CHARGER_WORK_NAME)
        if (modelManager.isModelReady()) {
            wm.cancelUniqueWork(VisualModelDownloadWorker.WORK_NAME)
        }
        workerState.update {
            it.copy(isRunning = false, currentVideoTitle = null, pausedForPlayback = false)
        }
    }

    fun clearIndexOnly() {
        pauseIndexing()
        scope.launch {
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

    fun submitExternalImageSearch(uri: Uri, label: String = "Image search") {
        // Cache a local copy immediately while the caller's temporary read URI grant is active.
        val cachedUri = cacheExternalImageUri(uri) ?: uri
        _pendingImageUriQuery.value = PendingVisualImageUriQuery(
            uri = cachedUri,
            label = label,
        )
    }

    fun consumePendingImageUriQuery(): PendingVisualImageUriQuery? {
        val current = _pendingImageUriQuery.value
        _pendingImageUriQuery.value = null
        return current
    }

    private fun cacheExternalImageUri(uri: Uri): Uri? {
        return try {
            val dir = File(context.cacheDir, "external_image_queries").apply { mkdirs() }
            dir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 60 * 60 * 1000L) {
                    old.delete()
                }
            }
            val outFile = File(dir, "query_${System.currentTimeMillis()}.img")
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (outFile.length() > 0L) Uri.fromFile(outFile) else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun extractFrameForSimilarSearch(uriString: String, positionMs: Long): Bitmap? =
        keyframeSampler.extractSingleFrame(uriString, positionMs)

    suspend fun extractVisualSceneChapters(
        videoId: String,
        durationMs: Long,
    ): List<ChapterMarker> = vectorIndexStore.extractVisualSceneChapters(videoId, durationMs)

    suspend fun findPerceptualDuplicates(
        validVideoIds: Set<String>,
        minSimilarity: Float = 0.96f,
    ): List<Pair<List<String>, Float>> = vectorIndexStore.findPerceptualDuplicateGroups(validVideoIds, minSimilarity)

    suspend fun removeVectorsForVideos(videoIds: Set<String>) {
        vectorIndexStore.deleteVectorsForVideos(videoIds)
    }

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
        private const val STAGE2_CHARGER_WORK_NAME = "vidplayer_visual_index_stage2_charger"
    }
}

package ebuka.vidplayer.core.search.work

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualIndexDensity
import ebuka.vidplayer.core.search.ContentFingerprint
import ebuka.vidplayer.core.search.KeyframeSampler
import ebuka.vidplayer.core.search.LiteRtEmbeddingClient
import ebuka.vidplayer.core.search.PlaybackYieldSignal
import ebuka.vidplayer.core.search.VectorIndexStore
import ebuka.vidplayer.core.search.VectorMath
import ebuka.vidplayer.core.search.VisualIndexCoordinator
import ebuka.vidplayer.core.search.VisualModelManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

class VisualIndexWorker(
    appContext: Context,
    params: WorkerParameters,
    private val videoDao: VideoDao,
    private val preferencesRepository: PreferencesRepository,
    private val modelManager: VisualModelManager,
    private val embeddingClient: LiteRtEmbeddingClient,
    private val keyframeSampler: KeyframeSampler,
    private val vectorIndexStore: VectorIndexStore,
    private val playbackYieldSignal: PlaybackYieldSignal,
    private val coordinator: VisualIndexCoordinator,
) : CoroutineWorker(appContext, params) {

    private data class DecodedVideoFrames(
        val video: VideoItem,
        val contentKey: String,
        val frames: List<Pair<Long, ByteArray>>,
    )

    private var lastForegroundUpdateAt = 0L

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val stats = vectorIndexStore.stats.value
        return VisualWorkNotifications.indexForegroundInfo(
            context = applicationContext,
            workId = id,
            stageLabel = "Indexing library",
            completed = stats.indexedVideos,
            total = stats.indexedVideos,
            currentTitle = null,
            pausedForPlayback = playbackYieldSignal.isMainPlayerActive.value,
        )
    }

    override suspend fun doWork(): Result {
        if (!modelManager.isModelReady()) {
            coordinator.markWorkerFinished(error = "Download the EmbeddingGemma 2 model first")
            return Result.success()
        }
        if (!activeIndexMutex.tryLock()) {
            return Result.success()
        }

        val forceReindex = inputData.getBoolean(KEY_FORCE_REINDEX, false)
        val prefs = preferencesRepository.preferences.first()
        val density = prefs.visualIndexDensity

        try {
            promoteForeground(
                stageLabel = "Preparing",
                completed = 0,
                total = 0,
                currentTitle = null,
                pausedForPlayback = false,
                force = true,
            )

            vectorIndexStore.deleteStaleModels(VisualModelManager.MODEL_VERSION)
            if (forceReindex) {
                vectorIndexStore.clear()
            }

            val allVideos = videoDao.getAll()
                .map { it.toDomain() }
                .filter { !it.uri.startsWith("http://") && !it.uri.startsWith("https://") }
            if (allVideos.isEmpty()) {
                coordinator.markWorkerFinished()
                return Result.success()
            }

            // Compute fast 3-point partial SHA-256 content keys (<1ms/file), bind all active videos,
            // and migrate legacy videoId-keyed vectors in-place with ZERO re-indexing!
            val contentKeys = withContext(Dispatchers.IO) {
                val map = HashMap<String, String>(allVideos.size)
                for (video in allVideos) {
                    map[video.id] = ContentFingerprint.computeContentKey(applicationContext, video)
                }
                map
            }
            vectorIndexStore.bindAndMigrateInPlace(allVideos, contentKeys)

            val passLevelsByKey = if (forceReindex) {
                emptyMap()
            } else {
                vectorIndexStore.getPassLevelByContentKey(VisualModelManager.MODEL_VERSION)
            }

            // Deduplicate pending indexing work by contentKey so identical videos across
            // multiple sources are decoded and embedded only ONCE.
            val seenStage1Keys = HashSet<String>()
            val stage1Pending = ArrayList<Pair<VideoItem, String>>()
            val seenStage2Keys = HashSet<String>()
            val stage2Pending = ArrayList<Pair<VideoItem, String>>()
            for (video in allVideos) {
                val key = contentKeys[video.id] ?: video.id
                val level = passLevelsByKey[key] ?: 0
                if (level < VideoVectorEntity.PASS_FAST && seenStage1Keys.add(key)) {
                    stage1Pending += video to key
                }
                if (level < VideoVectorEntity.PASS_DEEP && seenStage2Keys.add(key)) {
                    stage2Pending += video to key
                }
            }

            if (stage1Pending.isEmpty() && stage2Pending.isEmpty()) {
                coordinator.markWorkerFinished()
                return Result.success()
            }

            val uniqueContentCount = contentKeys.values.toSet().size
            coordinator.markWorkerStarted(totalVideos = uniqueContentCount, initialIndexed = passLevelsByKey.size)

            if (stage1Pending.isNotEmpty()) {
                val initialFastDone = (uniqueContentCount - stage1Pending.size).coerceAtLeast(0)
                runStage1FastThumbnailPass(
                    pending = stage1Pending,
                    initialCompleted = initialFastDone,
                    totalVideos = uniqueContentCount,
                )
            }

            if (stage2Pending.isNotEmpty()) {
                val deferStage2 = prefs.visualIndexStage2ChargingOnly && !forceReindex && !isDeviceCharging()
                if (deferStage2) {
                    coordinator.scheduleStage2OnCharger()
                } else {
                    val initialDeepDone = (uniqueContentCount - stage2Pending.size).coerceAtLeast(0)
                    runStage2PipelinedDeepPass(
                        pending = stage2Pending,
                        density = density,
                        initialCompleted = initialDeepDone,
                        totalVideos = uniqueContentCount,
                    )
                }
            }

            coordinator.markWorkerFinished()
            return Result.success()
        } catch (ce: CancellationException) {
            coordinator.markWorkerFinished()
            throw ce
        } catch (e: Exception) {
            coordinator.markWorkerFinished(error = e.message ?: "Visual indexing failed")
            return Result.failure()
        } finally {
            embeddingClient.release()
            if (activeIndexMutex.isLocked) {
                activeIndexMutex.unlock()
            }
        }
    }

    private suspend fun runStage1FastThumbnailPass(
        pending: List<Pair<VideoItem, String>>,
        initialCompleted: Int,
        totalVideos: Int,
    ) = coroutineScope {
        var completed = initialCompleted
        val chunks = pending.chunked(STAGE1_BATCH_SIZE)
        for (chunk in chunks) {
            if (isStopped) throw CancellationException()
            yieldWhilePlaying(
                stageLabel = "Fast pass",
                completed = completed,
                total = totalVideos,
                currentTitle = chunk.first().first.title,
            )

            val thumbBytesList = chunk.map { (video, _) ->
                async(Dispatchers.IO) {
                    keyframeSampler.readCachedThumbnailBytes(video)
                        ?: keyframeSampler.extractSingleFrameBytes(video)
                }
            }.awaitAll()

            if (isStopped) throw CancellationException()
            yieldWhilePlaying(
                stageLabel = "Fast pass",
                completed = completed,
                total = totalVideos,
                currentTitle = chunk.first().first.title,
            )

            val imageInputs = ArrayList<ByteArray>(chunk.size)
            val imageVideoIndices = ArrayList<Int>(chunk.size)
            for (i in chunk.indices) {
                val bytes = thumbBytesList[i] ?: continue
                imageInputs += bytes
                imageVideoIndices += i
            }

            val imageEmbeddings = if (imageInputs.isNotEmpty()) {
                embeddingClient.embedImageBytesBatch(imageInputs)
            } else {
                emptyList()
            }

            val titleEmbeddings = embeddingClient.embedVideoMetadataBatch(
                chunk.map { (video, _) -> video.title to video.folderPath },
            )

            val imageByIndex = HashMap<Int, FloatArray>(imageVideoIndices.size)
            for (j in imageVideoIndices.indices) {
                val emb = imageEmbeddings.getOrNull(j) ?: continue
                imageByIndex[imageVideoIndices[j]] = emb
            }

            val nowMs = System.currentTimeMillis()
            val batchToStore = LinkedHashMap<String, List<VideoVectorEntity>>(chunk.size)
            for (i in chunk.indices) {
                val (_, contentKey) = chunk[i]
                val entities = ArrayList<VideoVectorEntity>(2)
                imageByIndex[i]?.let { vec ->
                    entities += VideoVectorEntity(
                        0L,
                        contentKey,
                        VectorIndexStore.SHARED_CONTENT_SOURCE,
                        VideoVectorEntity.TIMESTAMP_THUMBNAIL,
                        VideoVectorEntity.PASS_FAST,
                        VisualModelManager.MODEL_VERSION,
                        nowMs,
                        vec,
                    )
                }
                titleEmbeddings.getOrNull(i)?.let { vec ->
                    entities += VideoVectorEntity(
                        0L,
                        contentKey,
                        VectorIndexStore.SHARED_CONTENT_SOURCE,
                        VideoVectorEntity.TIMESTAMP_TITLE,
                        VideoVectorEntity.PASS_FAST,
                        VisualModelManager.MODEL_VERSION,
                        nowMs,
                        vec,
                    )
                }
                if (entities.isNotEmpty()) {
                    batchToStore[contentKey] = entities
                }
            }

            if (batchToStore.isNotEmpty()) {
                vectorIndexStore.upsertVideoVectorsBatch(batchToStore)
            }
            completed += chunk.size
            coordinator.markPausedForPlayback(false, "Fast pass · ${chunk.last().first.title}")
            promoteForeground(
                stageLabel = "Fast pass",
                completed = completed,
                total = totalVideos,
                currentTitle = chunk.last().first.title,
                pausedForPlayback = false,
            )
        }
    }

    private suspend fun runStage2PipelinedDeepPass(
        pending: List<Pair<VideoItem, String>>,
        density: VisualIndexDensity,
        initialCompleted: Int,
        totalVideos: Int,
    ) = coroutineScope {
        var completed = initialCompleted
        val workQueue = Channel<Pair<VideoItem, String>>(capacity = Channel.UNLIMITED)
        for (item in pending) {
            workQueue.send(item)
        }
        workQueue.close()

        val decodedChannel = Channel<DecodedVideoFrames>(capacity = PIPELINE_BUFFER_CAPACITY)

        val decoderGate = kotlinx.coroutines.sync.Semaphore(1)
        val producers = List(DECODER_WORKERS) {
            launch(Dispatchers.IO) {
                for ((video, contentKey) in workQueue) {
                    if (isStopped) throw CancellationException()
                    while (
                        playbackYieldSignal.isMainPlayerActive.value ||
                        playbackYieldSignal.isSearchQueryActive.value ||
                        currentThermalStatus() >= THERMAL_SEVERE
                    ) {
                        if (isStopped) throw CancellationException()
                        delay(if (currentThermalStatus() >= THERMAL_SEVERE) 4_000L else 300L)
                    }
                    val frames = if (currentThermalStatus() >= THERMAL_MODERATE) {
                        decoderGate.acquire()
                        try {
                            keyframeSampler.extractFramesToJpegBytes(video, density)
                        } finally {
                            decoderGate.release()
                        }
                    } else {
                        keyframeSampler.extractFramesToJpegBytes(video, density)
                    }
                    decodedChannel.send(DecodedVideoFrames(video = video, contentKey = contentKey, frames = frames))
                }
            }
        }

        val closer = launch {
            try {
                producers.joinAll()
            } finally {
                decodedChannel.close()
            }
        }

        try {
            for (decoded in decodedChannel) {
                if (isStopped) throw CancellationException()
                val video = decoded.video
                val contentKey = decoded.contentKey
                yieldWhilePlaying(
                    stageLabel = "Deep scenes",
                    completed = completed,
                    total = totalVideos,
                    currentTitle = video.title,
                )

                val nowMs = System.currentTimeMillis()
                val collected = ArrayList<VideoVectorEntity>(decoded.frames.size + 1)

                if (decoded.frames.isNotEmpty()) {
                    val embeddings = embeddingClient.embedImageBytesBatch(decoded.frames.map { it.second })
                    var lastAcceptedVisual: FloatArray? = null
                    for (i in decoded.frames.indices) {
                        val emb = embeddings.getOrNull(i) ?: continue
                        val prev = lastAcceptedVisual
                        if (prev != null && VectorMath.cosineFloat(prev, emb) > DEDUP_COSINE_THRESHOLD) {
                            continue
                        }
                        lastAcceptedVisual = emb
                        collected += VideoVectorEntity(
                            0L,
                            contentKey,
                            VectorIndexStore.SHARED_CONTENT_SOURCE,
                            decoded.frames[i].first,
                            VideoVectorEntity.PASS_DEEP,
                            VisualModelManager.MODEL_VERSION,
                            nowMs,
                            emb,
                        )
                    }
                }

                val titleVec = vectorIndexStore.getTitleEmbeddingForContentKey(contentKey, VisualModelManager.MODEL_VERSION)
                    ?: embeddingClient.embedVideoMetadata(video.title, video.folderPath)
                if (titleVec != null) {
                    collected += VideoVectorEntity(
                        0L,
                        contentKey,
                        VectorIndexStore.SHARED_CONTENT_SOURCE,
                        VideoVectorEntity.TIMESTAMP_TITLE,
                        VideoVectorEntity.PASS_DEEP,
                        VisualModelManager.MODEL_VERSION,
                        nowMs,
                        titleVec,
                    )
                }

                if (collected.isNotEmpty()) {
                    vectorIndexStore.upsertVideoVectors(contentKey, collected)
                }
                completed++
                promoteForeground(
                    stageLabel = "Deep scenes",
                    completed = completed,
                    total = totalVideos,
                    currentTitle = video.title,
                    pausedForPlayback = false,
                )
                if (currentThermalStatus() >= THERMAL_MODERATE) {
                    delay(THERMAL_MODERATE_BREATH_MS)
                }
            }
            closer.join()
        } finally {
            for (p in producers) p.cancel()
            closer.cancel()
            workQueue.close()
            decodedChannel.close()
        }
    }

    private suspend fun yieldWhilePlaying(
        stageLabel: String,
        completed: Int,
        total: Int,
        currentTitle: String,
    ) {
        val label = "$stageLabel · $currentTitle"
        var notifiedPaused = false
        while (
            playbackYieldSignal.isMainPlayerActive.value ||
            playbackYieldSignal.isSearchQueryActive.value ||
            currentThermalStatus() >= THERMAL_SEVERE
        ) {
            if (isStopped) throw CancellationException()
            val thermalHot = currentThermalStatus() >= THERMAL_SEVERE
            when {
                playbackYieldSignal.isMainPlayerActive.value -> {
                    coordinator.markPausedForPlayback(true, label)
                    if (!notifiedPaused) {
                        notifiedPaused = true
                        promoteForeground(
                            stageLabel = stageLabel,
                            completed = completed,
                            total = total,
                            currentTitle = currentTitle,
                            pausedForPlayback = true,
                            force = true,
                        )
                    }
                    delay(1_200L)
                }
                thermalHot -> {
                    coordinator.markPausedForPlayback(true, "Cooling down · $currentTitle")
                    if (!notifiedPaused) {
                        notifiedPaused = true
                        promoteForeground(
                            stageLabel = "Cooling down",
                            completed = completed,
                            total = total,
                            currentTitle = "Pausing briefly so device stays cool",
                            pausedForPlayback = false,
                            force = true,
                        )
                    }
                    delay(THERMAL_COOLDOWN_POLL_MS)
                }
                else -> {
                    delay(250L)
                }
            }
        }
        coordinator.markPausedForPlayback(false, label)
        if (notifiedPaused) {
            promoteForeground(
                stageLabel = stageLabel,
                completed = completed,
                total = total,
                currentTitle = currentTitle,
                pausedForPlayback = false,
                force = true,
            )
        }
    }

    private suspend fun promoteForeground(
        stageLabel: String,
        completed: Int,
        total: Int,
        currentTitle: String?,
        pausedForPlayback: Boolean,
        force: Boolean = false,
    ) {
        val now = System.currentTimeMillis()
        if (!force && now - lastForegroundUpdateAt < FOREGROUND_UPDATE_INTERVAL_MS) return
        lastForegroundUpdateAt = now
        runCatching {
            setForeground(
                VisualWorkNotifications.indexForegroundInfo(
                    context = applicationContext,
                    workId = id,
                    stageLabel = stageLabel,
                    completed = completed,
                    total = total,
                    currentTitle = currentTitle,
                    pausedForPlayback = pausedForPlayback,
                ),
            )
        }
    }

    private fun currentThermalStatus(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return 0
        return runCatching { pm.currentThermalStatus }.getOrDefault(0)
    }

    private fun isDeviceCharging(): Boolean {
        val bm = applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return false
        return runCatching { bm.isCharging }.getOrDefault(false)
    }

    companion object {
        const val WORK_NAME = "vidplayer_visual_index"
        const val KEY_FORCE_REINDEX = "force_reindex"
        private const val DEDUP_COSINE_THRESHOLD = 0.94f
        private const val STAGE1_BATCH_SIZE = 8
        private const val DECODER_WORKERS = 2
        private const val PIPELINE_BUFFER_CAPACITY = 4
        private const val FOREGROUND_UPDATE_INTERVAL_MS = 600L
        private const val THERMAL_MODERATE = PowerManager.THERMAL_STATUS_MODERATE
        private const val THERMAL_SEVERE = PowerManager.THERMAL_STATUS_SEVERE
        private const val THERMAL_MODERATE_BREATH_MS = 450L
        private const val THERMAL_COOLDOWN_POLL_MS = 8_000L
        private val activeIndexMutex = Mutex()
    }
}

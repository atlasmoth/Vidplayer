package ebuka.vidplayer.core.search.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualIndexDensity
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
        val frames: List<Pair<Long, ByteArray>>,
    )

    override suspend fun doWork(): Result {
        if (!modelManager.isModelReady()) {
            coordinator.markWorkerFinished(error = "Download the EmbeddingGemma 2 model first")
            return Result.success()
        }

        val forceReindex = inputData.getBoolean(KEY_FORCE_REINDEX, false)
        val prefs = preferencesRepository.preferences.first()
        val density = prefs.visualIndexDensity

        try {
            vectorIndexStore.deleteStaleModels(VisualModelManager.MODEL_VERSION)
            if (forceReindex) {
                vectorIndexStore.clear()
            }

            val allVideos = videoDao.getAll().map { it.toDomain() }
            if (allVideos.isEmpty()) {
                coordinator.markWorkerFinished()
                return Result.success()
            }

            val validIds = allVideos.mapTo(HashSet(allVideos.size)) { it.id }
            vectorIndexStore.pruneDeletedVideos(validIds)

            val passLevels = if (forceReindex) {
                emptyMap()
            } else {
                vectorIndexStore.getPassLevelByVideoId(VisualModelManager.MODEL_VERSION)
            }

            val stage1Pending = allVideos.filter { (passLevels[it.id] ?: 0) < VideoVectorEntity.PASS_FAST }
            val stage2Pending = allVideos.filter { (passLevels[it.id] ?: 0) < VideoVectorEntity.PASS_DEEP }

            if (stage1Pending.isEmpty() && stage2Pending.isEmpty()) {
                coordinator.markWorkerFinished()
                return Result.success()
            }

            coordinator.markWorkerStarted(totalVideos = allVideos.size, initialIndexed = passLevels.size)

            if (stage1Pending.isNotEmpty()) {
                runStage1FastThumbnailPass(stage1Pending)
            }

            if (stage2Pending.isNotEmpty()) {
                runStage2PipelinedDeepPass(stage2Pending, density)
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
        }
    }

    private suspend fun runStage1FastThumbnailPass(pending: List<VideoItem>) = coroutineScope {
        val chunks = pending.chunked(STAGE1_BATCH_SIZE)
        for (chunk in chunks) {
            if (isStopped) throw CancellationException()
            yieldWhilePlaying("Fast pass · ${chunk.first().title}")

            val thumbBytesList = chunk.map { video ->
                async(Dispatchers.IO) {
                    keyframeSampler.readCachedThumbnailBytes(video)
                        ?: keyframeSampler.extractSingleFrameBytes(video)
                }
            }.awaitAll()

            if (isStopped) throw CancellationException()
            yieldWhilePlaying("Fast pass · ${chunk.first().title}")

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
                chunk.map { it.title to it.folderPath },
            )

            val imageByIndex = HashMap<Int, FloatArray>(imageVideoIndices.size)
            for (j in imageVideoIndices.indices) {
                val emb = imageEmbeddings.getOrNull(j) ?: continue
                imageByIndex[imageVideoIndices[j]] = emb
            }

            val nowMs = System.currentTimeMillis()
            val batchToStore = LinkedHashMap<String, List<VideoVectorEntity>>(chunk.size)
            for (i in chunk.indices) {
                val video = chunk[i]
                val entities = ArrayList<VideoVectorEntity>(2)
                imageByIndex[i]?.let { vec ->
                    entities += VideoVectorEntity(
                        0L,
                        video.id,
                        video.sourceId,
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
                        video.id,
                        video.sourceId,
                        VideoVectorEntity.TIMESTAMP_TITLE,
                        VideoVectorEntity.PASS_FAST,
                        VisualModelManager.MODEL_VERSION,
                        nowMs,
                        vec,
                    )
                }
                if (entities.isNotEmpty()) {
                    batchToStore[video.id] = entities
                }
            }

            if (batchToStore.isNotEmpty()) {
                vectorIndexStore.upsertVideoVectorsBatch(batchToStore)
            }
            coordinator.markPausedForPlayback(false, "Fast pass · ${chunk.last().title}")
        }
    }

    private suspend fun runStage2PipelinedDeepPass(
        pending: List<VideoItem>,
        density: VisualIndexDensity,
    ) = coroutineScope {
        val workQueue = Channel<VideoItem>(capacity = Channel.UNLIMITED)
        for (video in pending) {
            workQueue.send(video)
        }
        workQueue.close()

        val decodedChannel = Channel<DecodedVideoFrames>(capacity = PIPELINE_BUFFER_CAPACITY)

        val producers = List(DECODER_WORKERS) {
            launch(Dispatchers.IO) {
                for (video in workQueue) {
                    if (isStopped) throw CancellationException()
                    while (playbackYieldSignal.isMainPlayerActive.value) {
                        if (isStopped) throw CancellationException()
                        delay(1_000L)
                    }
                    val frames = keyframeSampler.extractFramesToJpegBytes(video, density)
                    decodedChannel.send(DecodedVideoFrames(video = video, frames = frames))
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
                yieldWhilePlaying("Deep scenes · ${video.title}")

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
                            video.id,
                            video.sourceId,
                            decoded.frames[i].first,
                            VideoVectorEntity.PASS_DEEP,
                            VisualModelManager.MODEL_VERSION,
                            nowMs,
                            emb,
                        )
                    }
                }

                val titleVec = vectorIndexStore.getTitleEmbeddingForVideo(video.id, VisualModelManager.MODEL_VERSION)
                    ?: embeddingClient.embedVideoMetadata(video.title, video.folderPath)
                if (titleVec != null) {
                    collected += VideoVectorEntity(
                        0L,
                        video.id,
                        video.sourceId,
                        VideoVectorEntity.TIMESTAMP_TITLE,
                        VideoVectorEntity.PASS_DEEP,
                        VisualModelManager.MODEL_VERSION,
                        nowMs,
                        titleVec,
                    )
                }

                if (collected.isNotEmpty()) {
                    vectorIndexStore.upsertVideoVectors(video.id, collected)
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

    private suspend fun yieldWhilePlaying(label: String) {
        while (playbackYieldSignal.isMainPlayerActive.value) {
            if (isStopped) throw CancellationException()
            coordinator.markPausedForPlayback(true, label)
            delay(1_200L)
        }
        coordinator.markPausedForPlayback(false, label)
    }

    companion object {
        const val WORK_NAME = "vidplayer_visual_index"
        const val KEY_FORCE_REINDEX = "force_reindex"
        private const val DEDUP_COSINE_THRESHOLD = 0.94f
        private const val STAGE1_BATCH_SIZE = 8
        private const val DECODER_WORKERS = 3
        private const val PIPELINE_BUFFER_CAPACITY = 4
    }
}

package ebuka.vidplayer.core.search.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.db.VideoEmbeddingDao
import ebuka.vidplayer.core.data.local.db.VideoEmbeddingEntity
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.search.KeyframeSampler
import ebuka.vidplayer.core.search.LiteRtEmbeddingClient
import ebuka.vidplayer.core.search.PlaybackYieldSignal
import ebuka.vidplayer.core.search.VectorIndexStore
import ebuka.vidplayer.core.search.VectorMath
import ebuka.vidplayer.core.search.VisualIndexCoordinator
import ebuka.vidplayer.core.search.VisualModelManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

class VisualIndexWorker(
    appContext: Context,
    params: WorkerParameters,
    private val videoDao: VideoDao,
    private val embeddingDao: VideoEmbeddingDao,
    private val preferencesRepository: PreferencesRepository,
    private val modelManager: VisualModelManager,
    private val embeddingClient: LiteRtEmbeddingClient,
    private val keyframeSampler: KeyframeSampler,
    private val vectorIndexStore: VectorIndexStore,
    private val playbackYieldSignal: PlaybackYieldSignal,
    private val coordinator: VisualIndexCoordinator,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!modelManager.isModelReady()) {
            coordinator.markWorkerFinished(error = "Download the EmbeddingGemma 2 model first")
            return Result.success()
        }

        val forceReindex = inputData.getBoolean(KEY_FORCE_REINDEX, false)
        val prefs = preferencesRepository.preferences.first()
        val density = prefs.visualIndexDensity

        try {
            embeddingDao.deleteStaleModels(VisualModelManager.MODEL_VERSION)
            if (forceReindex) {
                embeddingDao.deleteAll()
                vectorIndexStore.clear()
            }

            val allVideos = videoDao.getAll().map { it.toDomain() }
            if (allVideos.isEmpty()) {
                coordinator.markWorkerFinished()
                return Result.success()
            }

            val alreadyIndexed = if (forceReindex) {
                emptySet()
            } else {
                embeddingDao.getIndexedVideoIds(VisualModelManager.MODEL_VERSION).toHashSet()
            }

            val pending = allVideos.filter { it.id !in alreadyIndexed }
            if (pending.isEmpty()) {
                coordinator.markWorkerFinished()
                return Result.success()
            }

            coordinator.markWorkerStarted(totalVideos = allVideos.size, initialIndexed = alreadyIndexed.size)

            for (video in pending) {
                if (isStopped) throw CancellationException()

                while (playbackYieldSignal.isMainPlayerActive.value) {
                    if (isStopped) throw CancellationException()
                    coordinator.markPausedForPlayback(true, video.title)
                    delay(1_200L)
                }
                coordinator.markPausedForPlayback(false, video.title)

                val nowMs = System.currentTimeMillis()
                val collected = ArrayList<VideoEmbeddingEntity>()
                var lastAcceptedVisual: FloatArray? = null

                keyframeSampler.sampleFrames(video, density) { frame ->
                    if (isStopped) throw CancellationException()
                    while (playbackYieldSignal.isMainPlayerActive.value) {
                        if (isStopped) throw CancellationException()
                        coordinator.markPausedForPlayback(true, video.title)
                        delay(1_000L)
                    }
                    coordinator.markPausedForPlayback(false, video.title)

                    val emb = embeddingClient.embedBitmap(frame.bitmap) ?: return@sampleFrames
                    val prev = lastAcceptedVisual
                    if (prev != null && VectorMath.cosineFloat(prev, emb) > DEDUP_COSINE_THRESHOLD) {
                        return@sampleFrames
                    }
                    lastAcceptedVisual = emb
                    val (blob, scale) = VectorMath.quantizeInt8(emb)
                    collected += VideoEmbeddingEntity(
                        videoId = video.id,
                        sourceId = video.sourceId,
                        timestampMs = frame.timestampMs,
                        vectorBlob = blob,
                        vectorScale = scale,
                        modelVersion = VisualModelManager.MODEL_VERSION,
                        indexedAtMs = nowMs,
                    )
                }

                val titleEmb = embeddingClient.embedVideoMetadata(video.title, video.folderPath)
                if (titleEmb != null) {
                    val (blob, scale) = VectorMath.quantizeInt8(titleEmb)
                    collected += VideoEmbeddingEntity(
                        videoId = video.id,
                        sourceId = video.sourceId,
                        timestampMs = -1L,
                        vectorBlob = blob,
                        vectorScale = scale,
                        modelVersion = VisualModelManager.MODEL_VERSION,
                        indexedAtMs = nowMs,
                    )
                }

                if (collected.isNotEmpty()) {
                    embeddingDao.replaceForVideo(video.id, collected)
                    vectorIndexStore.upsertVideoEntries(video.id, collected)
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
        }
    }

    companion object {
        const val WORK_NAME = "vidplayer_visual_index"
        const val KEY_FORCE_REINDEX = "force_reindex"
        private const val DEDUP_COSINE_THRESHOLD = 0.94f
    }
}

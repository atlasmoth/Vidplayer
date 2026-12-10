package ebuka.vidplayer.core.search

import ebuka.vidplayer.core.data.local.db.VideoEmbeddingDao
import ebuka.vidplayer.core.data.local.db.VideoEmbeddingEntity
import ebuka.vidplayer.core.model.VisualSearchHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class VectorIndexStore(
    private val embeddingDao: VideoEmbeddingDao,
) {
    private data class Entry(
        val videoId: String,
        val sourceId: String,
        val timestampMs: Long,
        val vectorBlob: ByteArray,
        val scale: Float,
    )

    private val mutex = Mutex()
    private var loaded = false
    private val entriesByVideo = HashMap<String, List<Entry>>()

    suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return
            val all = withContext(Dispatchers.IO) {
                embeddingDao.getAllForModel(VisualModelManager.MODEL_VERSION)
            }
            entriesByVideo.clear()
            for (entity in all) {
                val entry = Entry(
                    videoId = entity.videoId,
                    sourceId = entity.sourceId,
                    timestampMs = entity.timestampMs,
                    vectorBlob = entity.vectorBlob,
                    scale = entity.vectorScale,
                )
                val existing = entriesByVideo[entity.videoId]
                entriesByVideo[entity.videoId] = if (existing == null) listOf(entry) else existing + entry
            }
            loaded = true
        }
    }

    suspend fun upsertVideoEntries(videoId: String, entities: List<VideoEmbeddingEntity>) {
        mutex.withLock {
            if (!loaded) return
            if (entities.isEmpty()) {
                entriesByVideo.remove(videoId)
            } else {
                entriesByVideo[videoId] = entities.map { e ->
                    Entry(
                        videoId = e.videoId,
                        sourceId = e.sourceId,
                        timestampMs = e.timestampMs,
                        vectorBlob = e.vectorBlob,
                        scale = e.vectorScale,
                    )
                }
            }
        }
    }

    suspend fun clear() {
        mutex.withLock {
            entriesByVideo.clear()
            loaded = true
        }
    }

    suspend fun search(
        queryVector: FloatArray,
        activeSourceId: String?,
        lockedSourceIds: Set<String>,
        excludeVideoId: String? = null,
        minScore: Float = 0.24f,
        maxResults: Int = 80,
    ): List<VisualSearchHit> = withContext(Dispatchers.Default) {
        ensureLoaded()
        val snapshot = mutex.withLock { entriesByVideo.values.toList() }
        if (snapshot.isEmpty()) return@withContext emptyList()

        val hits = ArrayList<VisualSearchHit>(minOf(snapshot.size, maxResults))
        for (videoEntries in snapshot) {
            if (videoEntries.isEmpty()) continue
            val first = videoEntries[0]
            if (first.videoId == excludeVideoId) continue
            if (first.sourceId in lockedSourceIds) continue
            if (activeSourceId != null && first.sourceId != activeSourceId) continue

            var bestVisualScore = Float.NEGATIVE_INFINITY
            var bestTimestampMs = 0L
            var titleScore = Float.NEGATIVE_INFINITY

            for (entry in videoEntries) {
                val score = VectorMath.dotQuantized(queryVector, entry.vectorBlob, entry.scale)
                if (entry.timestampMs < 0L) {
                    if (score > titleScore) titleScore = score
                } else {
                    if (score > bestVisualScore) {
                        bestVisualScore = score
                        bestTimestampMs = entry.timestampMs
                    }
                }
            }

            val hasVisual = bestVisualScore.isFinite()
            val hasTitle = titleScore.isFinite()
            if (!hasVisual && !hasTitle) continue

            val combinedScore = when {
                hasVisual && hasTitle -> maxOf(bestVisualScore, bestVisualScore * 0.82f + titleScore * 0.18f)
                hasVisual -> bestVisualScore
                else -> titleScore * 0.92f
            }

            if (combinedScore >= minScore) {
                hits += VisualSearchHit(
                    videoId = first.videoId,
                    score = combinedScore.coerceIn(0f, 1f),
                    matchedTimestampMs = if (hasVisual) bestTimestampMs else 0L,
                    isVisualMatch = hasVisual,
                )
            }
        }

        hits.sortByDescending { it.score }
        if (hits.size > maxResults) hits.subList(0, maxResults) else hits
    }

    suspend fun averageVisualEmbedding(videoId: String): FloatArray? = withContext(Dispatchers.Default) {
        ensureLoaded()
        val entries = mutex.withLock { entriesByVideo[videoId] } ?: return@withContext null
        val visual = entries.filter { it.timestampMs >= 0L }
        val pool = if (visual.isNotEmpty()) visual else entries
        if (pool.isEmpty()) return@withContext null

        val sum = FloatArray(VectorMath.EMBEDDING_DIM)
        for (entry in pool) {
            VectorMath.dequantizeAdd(sum, entry.vectorBlob, entry.scale)
        }
        VectorMath.l2Normalize(sum)
    }
}

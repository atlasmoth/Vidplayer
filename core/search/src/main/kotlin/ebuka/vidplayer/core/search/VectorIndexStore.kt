package ebuka.vidplayer.core.search

import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity
import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity_
import ebuka.vidplayer.core.model.VisualSearchHit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VectorIndexStats(
    val indexedVideos: Int = 0,
    val deepIndexedVideos: Int = 0,
    val totalEmbeddings: Int = 0,
)

class VectorIndexStore(
    private val storeProvider: ObjectBoxStoreProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _stats = MutableStateFlow(VectorIndexStats())
    val stats: StateFlow<VectorIndexStats> = _stats.asStateFlow()

    init {
        scope.launch { refreshStats() }
    }

    suspend fun refreshStats() = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val entities = box.query(
            VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION),
        ).build().use { it.find() }

        val passByVideo = HashMap<String, Int>(entities.size / 4 + 16)
        for (entity in entities) {
            val vid = entity.videoId ?: continue
            val prev = passByVideo[vid] ?: 0
            if (entity.passLevel > prev) {
                passByVideo[vid] = entity.passLevel
            }
        }
        var deepCount = 0
        for (level in passByVideo.values) {
            if (level >= VideoVectorEntity.PASS_DEEP) deepCount++
        }
        _stats.value = VectorIndexStats(
            indexedVideos = passByVideo.size,
            deepIndexedVideos = deepCount,
            totalEmbeddings = entities.size,
        )
    }

    suspend fun getPassLevelByVideoId(modelVersion: String): Map<String, Int> = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val entities = box.query(
            VideoVectorEntity_.modelVersion.equal(modelVersion),
        ).build().use { it.find() }

        val map = HashMap<String, Int>(entities.size / 4 + 16)
        for (entity in entities) {
            val vid = entity.videoId ?: continue
            val prev = map[vid] ?: 0
            if (entity.passLevel > prev) {
                map[vid] = entity.passLevel
            }
        }
        map
    }

    suspend fun getTitleEmbeddingForVideo(videoId: String, modelVersion: String): FloatArray? =
        withContext(Dispatchers.IO) {
            val box = storeProvider.vectorBox()
            val entity = box.query(
                VideoVectorEntity_.videoId.equal(videoId)
                    .and(VideoVectorEntity_.modelVersion.equal(modelVersion))
                    .and(VideoVectorEntity_.timestampMs.equal(VideoVectorEntity.TIMESTAMP_TITLE)),
            ).build().use { it.findFirst() }
            entity?.embedding
        }

    suspend fun upsertVideoVectors(videoId: String, entities: List<VideoVectorEntity>) =
        withContext(Dispatchers.IO) {
            val store = storeProvider.boxStore()
            val box = storeProvider.vectorBox()
            store.runInTx {
                val existingIds = box.query(
                    VideoVectorEntity_.videoId.equal(videoId),
                ).build().use { it.findIds() }
                if (existingIds.isNotEmpty()) {
                    box.remove(*existingIds)
                }
                if (entities.isNotEmpty()) {
                    box.put(entities)
                }
            }
            refreshStats()
        }

    suspend fun upsertVideoVectorsBatch(batch: Map<String, List<VideoVectorEntity>>) =
        withContext(Dispatchers.IO) {
            if (batch.isEmpty()) return@withContext
            val store = storeProvider.boxStore()
            val box = storeProvider.vectorBox()
            store.runInTx {
                val toInsert = ArrayList<VideoVectorEntity>(batch.size * 2)
                for ((videoId, entities) in batch) {
                    val existingIds = box.query(
                        VideoVectorEntity_.videoId.equal(videoId),
                    ).build().use { it.findIds() }
                    if (existingIds.isNotEmpty()) {
                        box.remove(*existingIds)
                    }
                    toInsert.addAll(entities)
                }
                if (toInsert.isNotEmpty()) {
                    box.put(toInsert)
                }
            }
            refreshStats()
        }

    suspend fun deleteStaleModels(currentModelVersion: String) = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val staleIds = box.query(
            VideoVectorEntity_.modelVersion.notEqual(currentModelVersion),
        ).build().use { it.findIds() }
        if (staleIds.isNotEmpty()) {
            box.remove(*staleIds)
            refreshStats()
        }
    }

    suspend fun pruneDeletedVideos(validVideoIds: Set<String>) = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val all = box.all
        val staleIds = ArrayList<Long>()
        for (entity in all) {
            val vid = entity.videoId
            if (vid == null || vid !in validVideoIds) {
                staleIds += entity.id
            }
        }
        if (staleIds.isNotEmpty()) {
            box.removeByIds(staleIds)
            refreshStats()
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        storeProvider.vectorBox().removeAll()
        _stats.value = VectorIndexStats()
    }

    suspend fun search(
        queryVector: FloatArray,
        activeSourceId: String?,
        lockedSourceIds: Set<String>,
        excludeVideoId: String? = null,
        minScore: Float = 0.24f,
        maxResults: Int = 80,
    ): List<VisualSearchHit> = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val maxCandidates = (maxResults * 14).coerceIn(256, 2_000)

        var condition = VideoVectorEntity_.embedding.nearestNeighbors(queryVector, maxCandidates)
            .and(VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION))
        if (activeSourceId != null) {
            condition = condition.and(VideoVectorEntity_.sourceId.equal(activeSourceId))
        }

        val scored = box.query(condition).build().use { it.findWithScores() }
        if (scored.isEmpty()) return@withContext emptyList()

        class VideoScoreAcc {
            var bestVisualScore: Float = Float.NEGATIVE_INFINITY
            var bestTimestampMs: Long = 0L
            var titleScore: Float = Float.NEGATIVE_INFINITY
        }

        val accByVideo = HashMap<String, VideoScoreAcc>(minOf(scored.size, maxResults * 3))
        for (item in scored) {
            val entity = item.get() ?: continue
            val vid = entity.videoId ?: continue
            val sid = entity.sourceId ?: ""
            if (vid == excludeVideoId) continue
            if (sid in lockedSourceIds) continue
            if (activeSourceId != null && sid != activeSourceId) continue

            // ObjectBox COSINE distance is in [0.0, 2.0] where similarity = 1.0 - distance.
            val similarity = (1.0 - item.score).toFloat().coerceIn(-1f, 1f)
            val acc = accByVideo.getOrPut(vid) { VideoScoreAcc() }
            when {
                entity.timestampMs == VideoVectorEntity.TIMESTAMP_TITLE -> {
                    if (similarity > acc.titleScore) acc.titleScore = similarity
                }
                entity.timestampMs == VideoVectorEntity.TIMESTAMP_THUMBNAIL -> {
                    if (similarity > acc.bestVisualScore) {
                        acc.bestVisualScore = similarity
                        acc.bestTimestampMs = 0L
                    }
                }
                else -> {
                    if (similarity > acc.bestVisualScore) {
                        acc.bestVisualScore = similarity
                        acc.bestTimestampMs = entity.timestampMs.coerceAtLeast(0L)
                    }
                }
            }
        }

        val hits = ArrayList<VisualSearchHit>(accByVideo.size)
        for ((videoId, acc) in accByVideo) {
            val hasVisual = acc.bestVisualScore.isFinite()
            val hasTitle = acc.titleScore.isFinite()
            if (!hasVisual && !hasTitle) continue

            val combinedScore = when {
                hasVisual && hasTitle -> maxOf(acc.bestVisualScore, acc.bestVisualScore * 0.82f + acc.titleScore * 0.18f)
                hasVisual -> acc.bestVisualScore
                else -> acc.titleScore * 0.92f
            }

            if (combinedScore >= minScore) {
                hits += VisualSearchHit(
                    videoId = videoId,
                    score = combinedScore.coerceIn(0f, 1f),
                    matchedTimestampMs = if (hasVisual) acc.bestTimestampMs else 0L,
                    isVisualMatch = hasVisual,
                )
            }
        }

        hits.sortByDescending { it.score }
        if (hits.size > maxResults) hits.subList(0, maxResults) else hits
    }

    suspend fun averageVisualEmbedding(videoId: String): FloatArray? = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val entities = box.query(
            VideoVectorEntity_.videoId.equal(videoId)
                .and(VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION)),
        ).build().use { it.find() }
        if (entities.isEmpty()) return@withContext null

        val visual = entities.filter { it.timestampMs != VideoVectorEntity.TIMESTAMP_TITLE && it.embedding != null }
        val pool = if (visual.isNotEmpty()) visual else entities.filter { it.embedding != null }
        if (pool.isEmpty()) return@withContext null

        val sum = FloatArray(VectorMath.EMBEDDING_DIM)
        for (entity in pool) {
            val vec = entity.embedding ?: continue
            val len = minOf(sum.size, vec.size)
            for (i in 0 until len) {
                sum[i] += vec[i]
            }
        }
        VectorMath.l2Normalize(sum)
    }
}

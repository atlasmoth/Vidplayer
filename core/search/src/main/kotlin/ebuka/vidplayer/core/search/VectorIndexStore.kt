package ebuka.vidplayer.core.search

import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity
import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity_
import ebuka.vidplayer.core.model.ChapterMarker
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

    suspend fun appendVideoVectors(entities: List<VideoVectorEntity>) =
        withContext(Dispatchers.IO) {
            if (entities.isEmpty()) return@withContext
            storeProvider.vectorBox().put(entities)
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

    suspend fun deleteVectorsForVideos(videoIds: Set<String>) = withContext(Dispatchers.IO) {
        if (videoIds.isEmpty()) return@withContext
        val box = storeProvider.vectorBox()
        val toRemove = ArrayList<Long>()
        for (entity in box.all) {
            if (entity.videoId in videoIds) {
                toRemove += entity.id
            }
        }
        if (toRemove.isNotEmpty()) {
            box.removeByIds(toRemove)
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

    suspend fun extractVisualSceneChapters(
        videoId: String,
        durationMs: Long,
    ): List<ChapterMarker> = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val keyframes = box.query(
            VideoVectorEntity_.videoId.equal(videoId)
                .and(VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION))
                .and(VideoVectorEntity_.timestampMs.greaterOrEqual(0L)),
        ).build().use { it.find() }
            .filter { it.embedding != null }
            .sortedBy { it.timestampMs }

        if (keyframes.size < 2) return@withContext emptyList()

        val boundaries = ArrayList<Long>()
        boundaries += 0L
        var prevVec = keyframes.first().embedding!!
        var lastBoundaryMs = 0L

        for (i in 1 until keyframes.size) {
            val cur = keyframes[i]
            val curVec = cur.embedding ?: continue
            val sim = VectorMath.cosineFloat(prevVec, curVec)
            if (sim < SCENE_CUT_COSINE_THRESHOLD && (cur.timestampMs - lastBoundaryMs) >= MIN_SCENE_GAP_MS) {
                boundaries += cur.timestampMs
                lastBoundaryMs = cur.timestampMs
            }
            prevVec = curVec
        }

        if (boundaries.size < 2) return@withContext emptyList()

        val resolvedDuration = durationMs.coerceAtLeast(keyframes.last().timestampMs)
        boundaries.mapIndexed { idx, startMs ->
            val endMs = boundaries.getOrNull(idx + 1) ?: resolvedDuration
            ChapterMarker(
                title = "Scene ${idx + 1}",
                startMs = startMs,
                endMs = endMs.coerceAtLeast(startMs),
                isAiGenerated = true,
            )
        }
    }

    suspend fun findPerceptualDuplicateGroups(
        validVideoIds: Set<String>,
        minSimilarity: Float = 0.96f,
    ): List<Pair<List<String>, Float>> = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val entities = box.query(
            VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION),
        ).build().use { it.find() }

        val byVideo = HashMap<String, MutableList<FloatArray>>()
        for (entity in entities) {
            val vid = entity.videoId ?: continue
            if (vid !in validVideoIds) continue
            if (entity.timestampMs == VideoVectorEntity.TIMESTAMP_TITLE) continue
            val vec = entity.embedding ?: continue
            byVideo.getOrPut(vid) { ArrayList() }.add(vec)
        }
        if (byVideo.size < 2) return@withContext emptyList()

        val avgByVideo = HashMap<String, FloatArray>(byVideo.size)
        for ((vid, vecs) in byVideo) {
            val sum = FloatArray(VectorMath.EMBEDDING_DIM)
            for (v in vecs) {
                val len = minOf(sum.size, v.size)
                for (i in 0 until len) sum[i] += v[i]
            }
            avgByVideo[vid] = VectorMath.l2Normalize(sum)
        }

        val parent = HashMap<String, String>(avgByVideo.size)
        fun find(x: String): String {
            var r = x
            while (parent[r] != null && parent[r] != r) r = parent[r]!!
            var cur = x
            while (cur != r) {
                val next = parent[cur] ?: break
                parent[cur] = r
                cur = next
            }
            return r
        }
        fun union(a: String, b: String) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[ra] = rb
        }

        val bestPairSim = HashMap<String, Float>()
        for ((vid, avgVec) in avgByVideo) {
            val neighbors = box.query(
                VideoVectorEntity_.embedding.nearestNeighbors(avgVec, 12)
                    .and(VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION)),
            ).build().use { it.findWithScores() }

            val seenNeighbors = HashSet<String>()
            for (scored in neighbors) {
                val other = scored.get()?.videoId ?: continue
                if (other == vid || other !in avgByVideo || !seenNeighbors.add(other)) continue
                val otherAvg = avgByVideo[other] ?: continue
                val sim = VectorMath.cosineFloat(avgVec, otherAvg)
                if (sim >= minSimilarity) {
                    union(vid, other)
                    val prevA = bestPairSim[vid] ?: 0f
                    if (sim > prevA) bestPairSim[vid] = sim
                    val prevB = bestPairSim[other] ?: 0f
                    if (sim > prevB) bestPairSim[other] = sim
                }
            }
        }

        val clusters = HashMap<String, MutableList<String>>()
        for (vid in avgByVideo.keys) {
            clusters.getOrPut(find(vid)) { ArrayList() }.add(vid)
        }

        clusters.values
            .filter { it.size >= 2 }
            .map { ids ->
                val avgSim = ids.mapNotNull { bestPairSim[it] }.average().toFloat().coerceIn(minSimilarity, 1f)
                ids to avgSim
            }
            .sortedByDescending { it.second }
    }

    data class ContainedClipMatch(
        val shorterId: String,
        val longerId: String,
        val score: Float,
    )

    suspend fun findContainedClipPairs(
        durationsByVideoId: Map<String, Long>,
        minFrameSimilarity: Float = 0.94f,
        minContainmentFraction: Double = 0.78,
    ): List<ContainedClipMatch> = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val entities = box.query(
            VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION),
        ).build().use { it.find() }

        val framesByVideo = HashMap<String, MutableList<FloatArray>>()
        for (entity in entities) {
            val vid = entity.videoId ?: continue
            if (vid !in durationsByVideoId) continue
            if (entity.timestampMs == VideoVectorEntity.TIMESTAMP_TITLE) continue
            val vec = entity.embedding ?: continue
            framesByVideo.getOrPut(vid) { ArrayList() }.add(vec)
        }
        if (framesByVideo.size < 2) return@withContext emptyList()

        val sortedIds = framesByVideo.keys
            .filter { (durationsByVideoId[it] ?: 0L) >= 5_000L && (framesByVideo[it]?.size ?: 0) >= 2 }
            .sortedBy { durationsByVideoId[it] ?: 0L }

        val matches = ArrayList<ContainedClipMatch>()
        for (i in sortedIds.indices) {
            val shorterId = sortedIds[i]
            val shorterDur = durationsByVideoId[shorterId] ?: continue
            val shorterFrames = framesByVideo[shorterId] ?: continue

            var bestLongerId: String? = null
            var bestScore = 0f

            for (j in i + 1 until sortedIds.size) {
                val longerId = sortedIds[j]
                val longerDur = durationsByVideoId[longerId] ?: continue
                if (longerDur <= (shorterDur * 1.15).toLong()) continue
                val longerFrames = framesByVideo[longerId] ?: continue
                if (longerFrames.size < shorterFrames.size) continue

                var matchedFrames = 0
                var simSum = 0f
                for (sf in shorterFrames) {
                    var bestFrameSim = 0f
                    for (lf in longerFrames) {
                        val s = VectorMath.cosineFloat(sf, lf)
                        if (s > bestFrameSim) bestFrameSim = s
                        if (bestFrameSim >= 0.99f) break
                    }
                    if (bestFrameSim >= minFrameSimilarity) {
                        matchedFrames++
                        simSum += bestFrameSim
                    }
                }
                val containment = matchedFrames.toDouble() / shorterFrames.size.toDouble()
                if (containment >= minContainmentFraction) {
                    val avgSim = if (matchedFrames > 0) simSum / matchedFrames else 0f
                    val combinedScore = ((containment.toFloat() * 0.5f) + (avgSim * 0.5f)).coerceIn(0f, 1f)
                    if (combinedScore > bestScore) {
                        bestScore = combinedScore
                        bestLongerId = longerId
                    }
                }
            }
            if (bestLongerId != null) {
                matches += ContainedClipMatch(shorterId = shorterId, longerId = bestLongerId, score = bestScore)
            }
        }
        matches.sortedByDescending { it.score }
    }

    companion object {
        private const val SCENE_CUT_COSINE_THRESHOLD = 0.78f
        private const val MIN_SCENE_GAP_MS = 8_000L
    }
}

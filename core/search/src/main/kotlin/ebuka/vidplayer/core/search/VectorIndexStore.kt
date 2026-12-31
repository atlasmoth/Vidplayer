package ebuka.vidplayer.core.search

import android.content.Context
import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity
import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity_
import ebuka.vidplayer.core.model.ChapterMarker
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualSearchHit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class VideoVectorBinding(
    val videoId: String,
    val sourceId: String,
    val contentKey: String,
)

data class VectorIndexStats(
    val indexedVideos: Int = 0,
    val deepIndexedVideos: Int = 0,
    val totalEmbeddings: Int = 0,
)

class VectorIndexStore(
    private val context: Context,
    private val storeProvider: ObjectBoxStoreProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val bindingsFile: File
        get() = File(context.filesDir, "vector_bindings.json")

    private val bindingsLock = Any()
    private val bindingsByVideoId = HashMap<String, VideoVectorBinding>()
    private val videoIdsByContentKey = HashMap<String, MutableSet<String>>()

    private val _stats = MutableStateFlow(VectorIndexStats())
    val stats: StateFlow<VectorIndexStats> = _stats.asStateFlow()

    init {
        loadBindingsFromDisk()
        scope.launch { refreshStats() }
    }

    private fun loadBindingsFromDisk() {
        val loaded = runCatching {
            val file = bindingsFile
            if (!file.exists()) return@runCatching emptyList()
            json.decodeFromString<List<VideoVectorBinding>>(file.readText())
        }.getOrDefault(emptyList())

        synchronized(bindingsLock) {
            bindingsByVideoId.clear()
            videoIdsByContentKey.clear()
            for (b in loaded) {
                bindingsByVideoId[b.videoId] = b
                videoIdsByContentKey.getOrPut(b.contentKey) { HashSet() }.add(b.videoId)
            }
        }
    }

    private fun persistBindingsToDiskLocked() {
        val snapshot = ArrayList(bindingsByVideoId.values)
        runCatching {
            val target = bindingsFile
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(json.encodeToString(snapshot))
            if (!tmp.renameTo(target)) {
                target.writeText(json.encodeToString(snapshot))
                tmp.delete()
            }
        }
    }

    fun contentKeyForVideo(videoId: String): String = synchronized(bindingsLock) {
        bindingsByVideoId[videoId]?.contentKey ?: videoId
    }

    /**
     * Binds all active [videos] to their shared [contentKeys], migrates any legacy
     * `videoId`-keyed ObjectBox vectors to `contentKey` in-place (preserving 100%
     * of existing EmbeddingGemma 2 embeddings without re-indexing), removes duplicate
     * rows when identical files were previously indexed twice, and prunes orphaned
     * vectors whose referencing videos have all been deleted.
     */
    suspend fun bindAndMigrateInPlace(
        videos: List<VideoItem>,
        contentKeys: Map<String, String>,
    ) = withContext(Dispatchers.IO) {
        val validVideoIds = HashSet<String>(videos.size)
        val validContentKeys = HashSet<String>(videos.size)

        synchronized(bindingsLock) {
            // 1. Upsert bindings for all currently active videos
            for (video in videos) {
                validVideoIds += video.id
                val key = contentKeys[video.id] ?: video.id
                validContentKeys += key
                val next = VideoVectorBinding(videoId = video.id, sourceId = video.sourceId, contentKey = key)
                val prev = bindingsByVideoId[video.id]
                if (prev != next) {
                    if (prev != null) {
                        videoIdsByContentKey[prev.contentKey]?.remove(video.id)
                        if (videoIdsByContentKey[prev.contentKey]?.isEmpty() == true) {
                            videoIdsByContentKey.remove(prev.contentKey)
                        }
                    }
                    bindingsByVideoId[video.id] = next
                    videoIdsByContentKey.getOrPut(key) { HashSet() }.add(video.id)
                }
            }

            // 2. Remove stale bindings for deleted videos
            val staleVids = bindingsByVideoId.keys.filter { it !in validVideoIds }
            for (vid in staleVids) {
                val removed = bindingsByVideoId.remove(vid) ?: continue
                videoIdsByContentKey[removed.contentKey]?.remove(vid)
                if (videoIdsByContentKey[removed.contentKey]?.isEmpty() == true) {
                    videoIdsByContentKey.remove(removed.contentKey)
                }
            }
            persistBindingsToDiskLocked()
        }

        // 3. Re-key legacy ObjectBox rows in-place & prune duplicates/orphans in one transaction
        val store = storeProvider.boxStore()
        val box = storeProvider.vectorBox()
        store.runInTx {
            val allEntities = box.all
            if (allEntities.isEmpty()) return@runInTx

            // Group existing rows by their stored key (either already a contentKey or a legacy videoId)
            val rowsByStoredKey = HashMap<String, MutableList<VideoVectorEntity>>()
            for (entity in allEntities) {
                val storedKey = entity.videoId ?: continue
                rowsByStoredKey.getOrPut(storedKey) { ArrayList() }.add(entity)
            }

            // Track best passLevel already stored under each canonical contentKey
            val bestPassByContentKey = HashMap<String, Int>()
            for ((storedKey, rows) in rowsByStoredKey) {
                if (storedKey in validContentKeys) {
                    val maxPass = rows.maxOfOrNull { it.passLevel } ?: 0
                    bestPassByContentKey[storedKey] = maxOf(bestPassByContentKey[storedKey] ?: 0, maxPass)
                }
            }

            val toPut = ArrayList<VideoVectorEntity>()
            val toDeleteIds = ArrayList<Long>()

            for ((storedKey, rows) in rowsByStoredKey) {
                if (storedKey in validContentKeys) {
                    // Already stored under a live contentKey -> keep!
                    continue
                }
                val migratedKey = contentKeys[storedKey]
                if (migratedKey != null && migratedKey in validContentKeys) {
                    val legacyMaxPass = rows.maxOfOrNull { it.passLevel } ?: 0
                    val existingPass = bestPassByContentKey[migratedKey] ?: 0
                    if (legacyMaxPass > existingPass) {
                        // Drop any lower-pass rows previously stored under migratedKey
                        rowsByStoredKey[migratedKey]?.forEach { toDeleteIds += it.id }
                        // Re-key legacy rows in-place -> ZERO re-embedding!
                        for (row in rows) {
                            row.videoId = migratedKey
                            row.sourceId = SHARED_CONTENT_SOURCE
                            toPut += row
                        }
                        bestPassByContentKey[migratedKey] = legacyMaxPass
                    } else {
                        // Duplicate copy already indexed at >= passLevel -> remove redundant rows!
                        for (row in rows) {
                            toDeleteIds += row.id
                        }
                    }
                } else {
                    // Orphaned vector with no referencing active video -> prune
                    for (row in rows) {
                        toDeleteIds += row.id
                    }
                }
            }

            if (toDeleteIds.isNotEmpty()) {
                box.removeByIds(toDeleteIds)
            }
            if (toPut.isNotEmpty()) {
                box.put(toPut)
            }
        }
        refreshStats()
    }

    suspend fun refreshStats() = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val entities = box.query(
            VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION),
        ).build().use { it.find() }

        val passByKey = HashMap<String, Int>(entities.size / 4 + 16)
        for (entity in entities) {
            val key = entity.videoId ?: continue
            val prev = passByKey[key] ?: 0
            if (entity.passLevel > prev) {
                passByKey[key] = entity.passLevel
            }
        }

        var indexedVideos = 0
        var deepCount = 0
        synchronized(bindingsLock) {
            if (bindingsByVideoId.isEmpty()) {
                indexedVideos = passByKey.size
                deepCount = passByKey.values.count { it >= VideoVectorEntity.PASS_DEEP }
            } else {
                val countedKeys = HashSet<String>()
                for ((_, binding) in bindingsByVideoId) {
                    val level = passByKey[binding.contentKey] ?: passByKey[binding.videoId] ?: continue
                    indexedVideos++
                    if (level >= VideoVectorEntity.PASS_DEEP) deepCount++
                    countedKeys += binding.contentKey
                    countedKeys += binding.videoId
                }
                // Include any legacy unmigrated rows not yet in bindings
                for ((key, level) in passByKey) {
                    if (key !in countedKeys && !key.startsWith("fp_")) {
                        indexedVideos++
                        if (level >= VideoVectorEntity.PASS_DEEP) deepCount++
                    }
                }
            }
        }

        _stats.value = VectorIndexStats(
            indexedVideos = indexedVideos,
            deepIndexedVideos = deepCount,
            totalEmbeddings = entities.size,
        )
    }

    suspend fun getPassLevelByContentKey(modelVersion: String): Map<String, Int> = withContext(Dispatchers.IO) {
        val box = storeProvider.vectorBox()
        val entities = box.query(
            VideoVectorEntity_.modelVersion.equal(modelVersion),
        ).build().use { it.find() }

        val map = HashMap<String, Int>(entities.size / 4 + 16)
        for (entity in entities) {
            val key = entity.videoId ?: continue
            val prev = map[key] ?: 0
            if (entity.passLevel > prev) {
                map[key] = entity.passLevel
            }
        }
        map
    }

    suspend fun getPassLevelByVideoId(modelVersion: String): Map<String, Int> = withContext(Dispatchers.IO) {
        val byKey = getPassLevelByContentKey(modelVersion)
        synchronized(bindingsLock) {
            if (bindingsByVideoId.isEmpty()) return@withContext byKey
            val out = HashMap<String, Int>(bindingsByVideoId.size)
            for ((vid, binding) in bindingsByVideoId) {
                val lvl = byKey[binding.contentKey] ?: byKey[vid]
                if (lvl != null) out[vid] = lvl
            }
            out
        }
    }

    suspend fun getTitleEmbeddingForVideo(videoId: String, modelVersion: String): FloatArray? =
        getTitleEmbeddingForContentKey(contentKeyForVideo(videoId), modelVersion)

    suspend fun getTitleEmbeddingForContentKey(contentKey: String, modelVersion: String): FloatArray? =
        withContext(Dispatchers.IO) {
            val box = storeProvider.vectorBox()
            val entity = box.query(
                VideoVectorEntity_.videoId.equal(contentKey)
                    .and(VideoVectorEntity_.modelVersion.equal(modelVersion))
                    .and(VideoVectorEntity_.timestampMs.equal(VideoVectorEntity.TIMESTAMP_TITLE)),
            ).build().use { it.findFirst() }
            entity?.embedding
        }

    suspend fun upsertVideoVectors(contentOrVideoKey: String, entities: List<VideoVectorEntity>) =
        withContext(Dispatchers.IO) {
            val store = storeProvider.boxStore()
            val box = storeProvider.vectorBox()
            store.runInTx {
                val existingIds = box.query(
                    VideoVectorEntity_.videoId.equal(contentOrVideoKey),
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
                for ((key, entities) in batch) {
                    val existingIds = box.query(
                        VideoVectorEntity_.videoId.equal(key),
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
        val liveKeys = HashSet<String>()
        synchronized(bindingsLock) {
            val staleVids = bindingsByVideoId.keys.filter { it !in validVideoIds }
            var changed = false
            for (vid in staleVids) {
                val removed = bindingsByVideoId.remove(vid) ?: continue
                videoIdsByContentKey[removed.contentKey]?.remove(vid)
                if (videoIdsByContentKey[removed.contentKey]?.isEmpty() == true) {
                    videoIdsByContentKey.remove(removed.contentKey)
                }
                changed = true
            }
            liveKeys.addAll(videoIdsByContentKey.keys)
            if (changed) persistBindingsToDiskLocked()
        }

        val box = storeProvider.vectorBox()
        val all = box.all
        val staleIds = ArrayList<Long>()
        for (entity in all) {
            val key = entity.videoId
            if (key == null || (key !in liveKeys && key !in validVideoIds)) {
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
        val keysToDelete = HashSet<String>()
        synchronized(bindingsLock) {
            var changed = false
            for (vid in videoIds) {
                val removed = bindingsByVideoId.remove(vid)
                if (removed != null) {
                    val remaining = videoIdsByContentKey[removed.contentKey]
                    remaining?.remove(vid)
                    if (remaining == null || remaining.isEmpty()) {
                        videoIdsByContentKey.remove(removed.contentKey)
                        keysToDelete += removed.contentKey
                    }
                    changed = true
                } else {
                    keysToDelete += vid
                }
            }
            if (changed) persistBindingsToDiskLocked()
        }

        if (keysToDelete.isEmpty()) {
            refreshStats()
            return@withContext
        }
        val box = storeProvider.vectorBox()
        val toRemove = ArrayList<Long>()
        for (entity in box.all) {
            if (entity.videoId in keysToDelete) {
                toRemove += entity.id
            }
        }
        if (toRemove.isNotEmpty()) {
            box.removeByIds(toRemove)
        }
        refreshStats()
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        storeProvider.vectorBox().removeAll()
        synchronized(bindingsLock) {
            bindingsByVideoId.clear()
            videoIdsByContentKey.clear()
            runCatching { bindingsFile.delete() }
        }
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

        val condition = VideoVectorEntity_.embedding.nearestNeighbors(queryVector, maxCandidates)
            .and(VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION))

        val scored = box.query(condition).build().use { it.findWithScores() }
        if (scored.isEmpty()) return@withContext emptyList()

        val excludedContentKey: String?
        val bindingsSnapshot: Map<String, List<VideoVectorBinding>>
        synchronized(bindingsLock) {
            excludedContentKey = excludeVideoId?.let { bindingsByVideoId[it]?.contentKey ?: it }
            bindingsSnapshot = videoIdsByContentKey.mapValues { (_, vids) ->
                vids.mapNotNull { bindingsByVideoId[it] }
            }
        }

        class ContentScoreAcc {
            var bestVisualScore: Float = Float.NEGATIVE_INFINITY
            var bestTimestampMs: Long = 0L
            var titleScore: Float = Float.NEGATIVE_INFINITY
        }

        val accByVideo = HashMap<String, ContentScoreAcc>(minOf(scored.size, maxResults * 3))
        for (item in scored) {
            val entity = item.get() ?: continue
            val storedKey = entity.videoId ?: continue
            if (excludeVideoId != null && (storedKey == excludeVideoId || storedKey == excludedContentKey)) continue

            // Resolve targets via shared contentKey bindings (or legacy fallback if unmigrated)
            val boundTargets = bindingsSnapshot[storedKey]
            val targets: List<VideoVectorBinding> = if (!boundTargets.isNullOrEmpty()) {
                boundTargets
            } else if (!storedKey.startsWith("fp_")) {
                listOf(VideoVectorBinding(videoId = storedKey, sourceId = entity.sourceId ?: "", contentKey = storedKey))
            } else {
                emptyList()
            }

            // ObjectBox COSINE distance is in [0.0, 2.0] where similarity = 1.0 - distance.
            val similarity = (1.0 - item.score).toFloat().coerceIn(-1f, 1f)
            for (target in targets) {
                if (target.videoId == excludeVideoId) continue
                if (target.sourceId in lockedSourceIds) continue
                if (activeSourceId != null && target.sourceId != activeSourceId) continue

                val acc = accByVideo.getOrPut(target.videoId) { ContentScoreAcc() }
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
        val key = contentKeyForVideo(videoId)
        val entities = box.query(
            VideoVectorEntity_.videoId.equal(key)
                .and(VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION)),
        ).build().use { it.find() }
            .ifEmpty {
                if (key == videoId) emptyList()
                else box.query(
                    VideoVectorEntity_.videoId.equal(videoId)
                        .and(VideoVectorEntity_.modelVersion.equal(VisualModelManager.MODEL_VERSION)),
                ).build().use { it.find() }
            }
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
        val key = contentKeyForVideo(videoId)
        val keyframes = box.query(
            VideoVectorEntity_.videoId.equal(key)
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

        val keyToVideos = HashMap<String, MutableList<String>>()
        synchronized(bindingsLock) {
            for (vid in validVideoIds) {
                val key = bindingsByVideoId[vid]?.contentKey ?: vid
                keyToVideos.getOrPut(key) { ArrayList() }.add(vid)
            }
        }

        val byVideo = HashMap<String, MutableList<FloatArray>>()
        for (entity in entities) {
            val storedKey = entity.videoId ?: continue
            if (entity.timestampMs == VideoVectorEntity.TIMESTAMP_TITLE) continue
            val vec = entity.embedding ?: continue
            val targets = keyToVideos[storedKey]
                ?: if (storedKey in validVideoIds) listOf(storedKey) else continue
            for (vid in targets) {
                byVideo.getOrPut(vid) { ArrayList() }.add(vec)
            }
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
                val storedKey = scored.get()?.videoId ?: continue
                val neighborVids = keyToVideos[storedKey]
                    ?: if (storedKey in avgByVideo) listOf(storedKey) else continue
                for (other in neighborVids) {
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

        val keyToVideos = HashMap<String, MutableList<String>>()
        synchronized(bindingsLock) {
            for (vid in durationsByVideoId.keys) {
                val key = bindingsByVideoId[vid]?.contentKey ?: vid
                keyToVideos.getOrPut(key) { ArrayList() }.add(vid)
            }
        }

        val framesByVideo = HashMap<String, MutableList<FloatArray>>()
        for (entity in entities) {
            val storedKey = entity.videoId ?: continue
            if (entity.timestampMs == VideoVectorEntity.TIMESTAMP_TITLE) continue
            val vec = entity.embedding ?: continue
            val targets = keyToVideos[storedKey]
                ?: if (storedKey in durationsByVideoId) listOf(storedKey) else continue
            for (vid in targets) {
                framesByVideo.getOrPut(vid) { ArrayList() }.add(vec)
            }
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
        const val SHARED_CONTENT_SOURCE = "__shared__"
        private const val SCENE_CUT_COSINE_THRESHOLD = 0.78f
        private const val MIN_SCENE_GAP_MS = 8_000L
    }
}

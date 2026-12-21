package ebuka.vidplayer.core.search

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import ebuka.vidplayer.core.model.DuplicateMatchKind
import ebuka.vidplayer.core.model.DuplicateScanProgress
import ebuka.vidplayer.core.model.DuplicateVideoGroup
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class DuplicateFinderEngine(
    private val context: Context,
    private val vectorIndexStore: VectorIndexStore,
) {
    suspend fun scan(
        videos: List<VideoItem>,
        onProgress: (DuplicateScanProgress) -> Unit = {},
    ): List<DuplicateVideoGroup> = withContext(Dispatchers.IO) {
        if (videos.size < 2) {
            onProgress(DuplicateScanProgress(isScanning = false, stageLabel = "Done", processed = videos.size, total = videos.size))
            return@withContext emptyList()
        }

        val byId = videos.associateBy { it.id }
        val results = ArrayList<DuplicateVideoGroup>()
        val claimedIds = HashSet<String>()

        // Tier 1: Exact file copies via size pre-grouping + 3-point partial SHA-256
        onProgress(DuplicateScanProgress(isScanning = true, stageLabel = "Checking exact copies…", processed = 0, total = videos.size))
        val sizeBuckets = videos
            .filter { it.sizeBytes >= MIN_EXACT_SIZE_BYTES }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size >= 2 }

        val hashCandidates = sizeBuckets.sumOf { it.size }
        var hashedCount = 0
        for (bucket in sizeBuckets) {
            val byHash = HashMap<String, MutableList<VideoItem>>()
            for (video in bucket) {
                val digest = partialSha256ForVideo(video)
                hashedCount++
                if (hashedCount % 8 == 0 || hashedCount == hashCandidates) {
                    onProgress(
                        DuplicateScanProgress(
                            isScanning = true,
                            stageLabel = "Hashing exact candidates…",
                            processed = hashedCount,
                            total = max(1, hashCandidates),
                        ),
                    )
                }
                if (digest != null) {
                    byHash.getOrPut(digest) { ArrayList() }.add(video)
                }
            }
            for ((hash, matched) in byHash) {
                if (matched.size < 2) continue
                val ranked = rankBestFirst(matched)
                val keeper = ranked.first()
                results += DuplicateVideoGroup(
                    groupKey = "exact_${hash.take(16)}",
                    sizeBytes = keeper.sizeBytes,
                    durationMs = keeper.durationMs,
                    videos = ranked,
                    kind = DuplicateMatchKind.EXACT,
                    recommendedKeeperId = keeper.id,
                    isVisualMatch = false,
                    similarityPercent = 100,
                )
                ranked.forEach { claimedIds.add(it.id) }
            }
        }

        // Tier 2A: AI visual perceptual clustering (duration-guarded)
        val remainingAfterExact = videos.filter { it.id !in claimedIds }
        val remainingIds = remainingAfterExact.mapTo(HashSet()) { it.id }
        if (remainingIds.size >= 2) {
            onProgress(
                DuplicateScanProgress(
                    isScanning = true,
                    stageLabel = "Analyzing visual re-encodes…",
                    processed = 0,
                    total = remainingIds.size,
                ),
            )
            val aiClusters = vectorIndexStore.findPerceptualDuplicateGroups(
                validVideoIds = remainingIds,
                minSimilarity = AI_REENCODE_MIN_SIMILARITY,
            )
            for ((clusterIds, sim) in aiClusters) {
                val items = clusterIds.mapNotNull { byId[it] }.filter { it.id !in claimedIds }
                if (items.size < 2) continue
                // Partition cluster into duration-compatible sub-groups so clips of different lengths don't merge
                val subGroups = partitionByCompatibleDuration(items)
                for (sub in subGroups) {
                    if (sub.size < 2) continue
                    val ranked = rankBestFirst(sub)
                    val keeper = ranked.first()
                    results += DuplicateVideoGroup(
                        groupKey = "reencode_ai_${keeper.id}",
                        sizeBytes = keeper.sizeBytes,
                        durationMs = keeper.durationMs,
                        videos = ranked,
                        kind = DuplicateMatchKind.REENCODE,
                        recommendedKeeperId = keeper.id,
                        isVisualMatch = true,
                        similarityPercent = (sim * 100f).roundToInt().coerceIn(90, 100),
                    )
                    ranked.forEach { claimedIds.add(it.id) }
                }
            }
        }

        // Tier 2B: Lightweight 3-frame 64-bit dHash fallback for unindexed local videos sharing similar duration
        val dhashPool = videos.filter { v ->
            v.id !in claimedIds && v.durationMs >= 2_000L && isLocalUri(v.uri)
        }
        val dhashCandidates = findDurationPairedCandidates(dhashPool).take(MAX_DHASH_CANDIDATES)
        if (dhashCandidates.size >= 2) {
            onProgress(
                DuplicateScanProgress(
                    isScanning = true,
                    stageLabel = "Fingerprinting re-encodes…",
                    processed = 0,
                    total = dhashCandidates.size,
                ),
            )
            val fingerprints = HashMap<String, List<Long>>(dhashCandidates.size)
            for ((idx, video) in dhashCandidates.withIndex()) {
                val fp = extractThreeFrameFingerprint(video)
                if (fp != null) {
                    fingerprints[video.id] = fp
                }
                if ((idx + 1) % 6 == 0 || idx + 1 == dhashCandidates.size) {
                    onProgress(
                        DuplicateScanProgress(
                            isScanning = true,
                            stageLabel = "Fingerprinting re-encodes…",
                            processed = idx + 1,
                            total = dhashCandidates.size,
                        ),
                    )
                }
            }

            if (fingerprints.size >= 2) {
                val parent = HashMap<String, String>()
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

                val sortedByDur = dhashCandidates
                    .filter { it.id in fingerprints }
                    .sortedBy { it.durationMs }
                val bestSim = HashMap<String, Float>()
                for (i in sortedByDur.indices) {
                    val a = sortedByDur[i]
                    val fpA = fingerprints[a.id] ?: continue
                    for (j in i + 1 until sortedByDur.size) {
                        val b = sortedByDur[j]
                        // Break early once duration gap exceeds max possible tolerance
                        val maxAllowed = max(3_500L, (b.durationMs * 0.05).toLong())
                        if (b.durationMs - a.durationMs > maxAllowed) break
                        if (!durationsAreCompatible(a.durationMs, b.durationMs)) continue
                        val fpB = fingerprints[b.id] ?: continue
                        val sim = fingerprintSimilarity(fpA, fpB)
                        if (sim >= DHASH_REENCODE_MIN_SIMILARITY) {
                            union(a.id, b.id)
                            bestSim[a.id] = max(bestSim[a.id] ?: 0f, sim)
                            bestSim[b.id] = max(bestSim[b.id] ?: 0f, sim)
                        }
                    }
                }

                val dhashClusters = HashMap<String, MutableList<VideoItem>>()
                for (v in sortedByDur) {
                    dhashClusters.getOrPut(find(v.id)) { ArrayList() }.add(v)
                }
                for (cluster in dhashClusters.values) {
                    if (cluster.size < 2) continue
                    val ranked = rankBestFirst(cluster)
                    val keeper = ranked.first()
                    val avgSim = ranked.mapNotNull { bestSim[it.id] }.average().toFloat()
                        .coerceIn(DHASH_REENCODE_MIN_SIMILARITY, 1f)
                    results += DuplicateVideoGroup(
                        groupKey = "reencode_dhash_${keeper.id}",
                        sizeBytes = keeper.sizeBytes,
                        durationMs = keeper.durationMs,
                        videos = ranked,
                        kind = DuplicateMatchKind.REENCODE,
                        recommendedKeeperId = keeper.id,
                        isVisualMatch = true,
                        similarityPercent = (avgSim * 100f).roundToInt().coerceIn(88, 100),
                    )
                    ranked.forEach { claimedIds.add(it.id) }
                }
            }
        }

        // Tier 3: Shorter / trimmed clips contained within longer indexed videos
        val durationsById = videos.associate { it.id to it.durationMs }
        onProgress(
            DuplicateScanProgress(
                isScanning = true,
                stageLabel = "Finding shorter clips…",
                processed = videos.size,
                total = videos.size,
            ),
        )
        val clipMatches = vectorIndexStore.findContainedClipPairs(
            durationsByVideoId = durationsById,
            minFrameSimilarity = 0.94f,
            minContainmentFraction = 0.78,
        )
        val clipsByLonger = HashMap<String, MutableList<Pair<VideoItem, Float>>>()
        for (match in clipMatches) {
            if (match.shorterId in claimedIds) continue
            val shorter = byId[match.shorterId] ?: continue
            val longer = byId[match.longerId] ?: continue
            if (longer.durationMs <= shorter.durationMs) continue
            clipsByLonger.getOrPut(longer.id) { ArrayList() }.add(shorter to match.score)
        }
        for ((longerId, shorters) in clipsByLonger) {
            val longer = byId[longerId] ?: continue
            val distinctShorters = shorters
                .distinctBy { it.first.id }
                .sortedByDescending { it.first.sizeBytes }
            if (distinctShorters.isEmpty()) continue
            val avgScore = distinctShorters.map { it.second }.average().toFloat().coerceIn(0.78f, 1f)
            val allInGroup = listOf(longer) + distinctShorters.map { it.first }
            results += DuplicateVideoGroup(
                groupKey = "clip_${longer.id}",
                sizeBytes = longer.sizeBytes,
                durationMs = longer.durationMs,
                videos = allInGroup,
                kind = DuplicateMatchKind.TRIMMED_CLIP,
                recommendedKeeperId = longer.id,
                isVisualMatch = true,
                similarityPercent = (avgScore * 100f).roundToInt().coerceIn(78, 100),
            )
        }

        onProgress(DuplicateScanProgress(isScanning = false, stageLabel = "Done", processed = videos.size, total = videos.size))
        results.sortedWith(
            compareBy<DuplicateVideoGroup> {
                when (it.kind) {
                    DuplicateMatchKind.EXACT -> 0
                    DuplicateMatchKind.REENCODE -> 1
                    DuplicateMatchKind.TRIMMED_CLIP -> 2
                }
            }.thenByDescending { it.reclaimableBytes },
        )
    }

    private fun partialSha256ForVideo(video: VideoItem): String? {
        val parsed = runCatching { Uri.parse(video.uri) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase()
        if (scheme == "file") {
            val path = parsed.path ?: return null
            return partialSha256(File(path))
        }
        if (scheme != "content") return null
        return try {
            context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { afd ->
                afd.createInputStream().use { fis ->
                    val channel = fis.channel
                    val fileSize = channel.size()
                    if (fileSize <= 0L) return null
                    val md = MessageDigest.getInstance("SHA-256")
                    val sizeBuf = ByteBuffer.allocate(8).putLong(fileSize).array()
                    md.update(sizeBuf)

                    val chunk = ByteBuffer.allocate(PARTIAL_CHUNK_BYTES)
                    if (fileSize <= PARTIAL_CHUNK_BYTES * 3L) {
                        channel.position(0L)
                        while (true) {
                            chunk.clear()
                            val read = channel.read(chunk)
                            if (read <= 0) break
                            md.update(chunk.array(), 0, read)
                        }
                    } else {
                        val offsets = longArrayOf(
                            0L,
                            (fileSize / 2L) - (PARTIAL_CHUNK_BYTES / 2L),
                            fileSize - PARTIAL_CHUNK_BYTES,
                        )
                        for (off in offsets) {
                            channel.position(off.coerceAtLeast(0L))
                            var remaining = PARTIAL_CHUNK_BYTES
                            while (remaining > 0) {
                                chunk.clear()
                                chunk.limit(remaining)
                                val read = channel.read(chunk)
                                if (read <= 0) break
                                md.update(chunk.array(), 0, read)
                                remaining -= read
                            }
                        }
                    }
                    md.digest().toHexString()
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractThreeFrameFingerprint(video: VideoItem): List<Long>? {
        if (video.durationMs < 2_000L) return null
        val parsed = runCatching { Uri.parse(video.uri) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "file" && scheme != "content") return null
        val retriever = MediaMetadataRetriever()
        return try {
            if (scheme == "file" && !parsed.path.isNullOrBlank()) {
                retriever.setDataSource(parsed.path)
            } else {
                retriever.setDataSource(context, parsed)
            }
            val fractions = doubleArrayOf(0.20, 0.50, 0.80)
            val hashes = ArrayList<Long>(3)
            for (f in fractions) {
                val tsUs = (video.durationMs * f).toLong().coerceAtLeast(0L) * 1_000L
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(tsUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 36, 32)
                } else {
                    retriever.getFrameAtTime(tsUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } ?: return null
                try {
                    hashes += computeDHashFromBitmap(bmp)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            if (hashes.size == 3) hashes else null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun computeDHashFromBitmap(bitmap: Bitmap): Long {
        val scaled = if (bitmap.width == 9 && bitmap.height == 8) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        }
        val pixels = IntArray(9 * 8)
        scaled.getPixels(pixels, 0, 9, 0, 0, 9, 8)
        if (scaled !== bitmap && !scaled.isRecycled) {
            scaled.recycle()
        }
        return computeDHash(pixels, 9, 8)
    }

    private fun isLocalUri(uri: String): Boolean {
        val lower = uri.lowercase()
        return lower.startsWith("file://") || lower.startsWith("content://")
    }

    companion object {
        const val MIN_EXACT_SIZE_BYTES = 16L * 1024L
        const val PARTIAL_CHUNK_BYTES = 64 * 1024
        const val AI_REENCODE_MIN_SIMILARITY = 0.94f
        const val DHASH_REENCODE_MIN_SIMILARITY = 0.88f
        private const val MAX_DHASH_CANDIDATES = 240

        fun partialSha256(file: File): String? {
            if (!file.exists() || !file.isFile) return null
            val fileSize = file.length()
            if (fileSize <= 0L) return null
            return try {
                RandomAccessFile(file, "r").use { raf ->
                    val md = MessageDigest.getInstance("SHA-256")
                    val sizeBytes = ByteBuffer.allocate(8).putLong(fileSize).array()
                    md.update(sizeBytes)
                    val buf = ByteArray(PARTIAL_CHUNK_BYTES)
                    if (fileSize <= PARTIAL_CHUNK_BYTES * 3L) {
                        raf.seek(0L)
                        while (true) {
                            val read = raf.read(buf)
                            if (read <= 0) break
                            md.update(buf, 0, read)
                        }
                    } else {
                        val offsets = longArrayOf(
                            0L,
                            (fileSize / 2L) - (PARTIAL_CHUNK_BYTES / 2L),
                            fileSize - PARTIAL_CHUNK_BYTES,
                        )
                        for (off in offsets) {
                            raf.seek(off.coerceAtLeast(0L))
                            var remaining = PARTIAL_CHUNK_BYTES
                            while (remaining > 0) {
                                val read = raf.read(buf, 0, remaining)
                                if (read <= 0) break
                                md.update(buf, 0, read)
                                remaining -= read
                            }
                        }
                    }
                    md.digest().toHexString()
                }
            } catch (_: Exception) {
                null
            }
        }

        fun computeDHash(pixels: IntArray, width: Int, height: Int): Long {
            if (width < 2 || height < 1 || pixels.size < width * height) return 0L
            // Sample onto a 9x8 grid using nearest-neighbor lookup so any input size works cleanly
            val luma = FloatArray(9 * 8)
            for (y in 0 until 8) {
                val srcY = ((y * height) / 8).coerceIn(0, height - 1)
                for (x in 0 until 9) {
                    val srcX = ((x * width) / 9).coerceIn(0, width - 1)
                    val argb = pixels[srcY * width + srcX]
                    val r = (argb ushr 16) and 0xFF
                    val g = (argb ushr 8) and 0xFF
                    val b = argb and 0xFF
                    luma[y * 9 + x] = 0.299f * r + 0.587f * g + 0.114f * b
                }
            }
            var hash = 0L
            var bit = 0
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    if (luma[y * 9 + x] > luma[y * 9 + x + 1]) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
            return hash
        }

        fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

        fun fingerprintSimilarity(a: List<Long>, b: List<Long>): Float {
            if (a.isEmpty() || a.size != b.size) return 0f
            var totalDist = 0
            for (i in a.indices) {
                totalDist += hammingDistance(a[i], b[i])
            }
            val maxBits = a.size * 64f
            return (1f - totalDist.toFloat() / maxBits).coerceIn(0f, 1f)
        }

        fun durationsAreCompatible(aMs: Long, bMs: Long): Boolean {
            if (aMs <= 0L && bMs <= 0L) return true
            if (aMs <= 0L || bMs <= 0L) return false
            val maxDur = max(aMs, bMs)
            val tolerance = max(3_500L, (maxDur * 0.05).toLong())
            return abs(aMs - bMs) <= tolerance
        }

        fun rankBestFirst(videos: List<VideoItem>): List<VideoItem> {
            return videos.sortedWith(
                compareByDescending<VideoItem> { it.sizeBytes }
                    .thenByDescending { it.isFavorite }
                    .thenByDescending { it.durationMs }
                    .thenBy { if (it.createdAtMs > 0L) it.createdAtMs else Long.MAX_VALUE }
                    .thenBy { it.id },
            )
        }

        internal fun partitionByCompatibleDuration(items: List<VideoItem>): List<List<VideoItem>> {
            val sorted = items.sortedBy { it.durationMs }
            val buckets = ArrayList<MutableList<VideoItem>>()
            for (item in sorted) {
                val target = buckets.firstOrNull { bucket ->
                    durationsAreCompatible(bucket.first().durationMs, item.durationMs)
                }
                if (target != null) {
                    target.add(item)
                } else {
                    buckets.add(mutableListOf(item))
                }
            }
            return buckets
        }

        internal fun findDurationPairedCandidates(pool: List<VideoItem>): List<VideoItem> {
            if (pool.size < 2) return emptyList()
            val sorted = pool.sortedBy { it.durationMs }
            val keep = BooleanArray(sorted.size)
            for (i in sorted.indices) {
                if (i > 0 && durationsAreCompatible(sorted[i - 1].durationMs, sorted[i].durationMs)) {
                    keep[i - 1] = true
                    keep[i] = true
                }
                if (i + 1 < sorted.size && durationsAreCompatible(sorted[i].durationMs, sorted[i + 1].durationMs)) {
                    keep[i] = true
                    keep[i + 1] = true
                }
            }
            return sorted.filterIndexed { index, _ -> keep[index] }
        }

        private fun ByteArray.toHexString(): String {
            val sb = StringBuilder(size * 2)
            for (b in this) {
                val v = b.toInt() and 0xFF
                sb.append("0123456789abcdef"[v ushr 4])
                sb.append("0123456789abcdef"[v and 0x0F])
            }
            return sb.toString()
        }
    }
}

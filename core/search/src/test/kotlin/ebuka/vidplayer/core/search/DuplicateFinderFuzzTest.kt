package ebuka.vidplayer.core.search

import ebuka.vidplayer.core.model.DuplicateMatchKind
import ebuka.vidplayer.core.model.DuplicateVideoGroup
import ebuka.vidplayer.core.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

class DuplicateFinderFuzzTest {

    @Test
    fun partialSha256_matchesIdenticalAndRejectsStartMidEndDiffs() {
        val dir = Files.createTempDirectory("vidplayer-dupe-fuzz").toFile()
        try {
            val rng = Random(42)
            val payload = rng.nextBytes(320 * 1024) // > 3 * 64KB so all 3 chunks are exercised

            val fileA = File(dir, "a.mp4").apply { writeBytes(payload) }
            val fileB = File(dir, "b.mp4").apply { writeBytes(payload) }

            val midFlipped = payload.copyOf().also { it[payload.size / 2] = (it[payload.size / 2].toInt() xor 0xFF).toByte() }
            val fileMid = File(dir, "mid.mp4").apply { writeBytes(midFlipped) }

            val endFlipped = payload.copyOf().also { it[payload.size - 1] = (it[payload.size - 1].toInt() xor 0x01).toByte() }
            val fileEnd = File(dir, "end.mp4").apply { writeBytes(endFlipped) }

            val startFlipped = payload.copyOf().also { it[0] = (it[0].toInt() xor 0x80).toByte() }
            val fileStart = File(dir, "start.mp4").apply { writeBytes(startFlipped) }

            val empty = File(dir, "empty.mp4").apply { writeBytes(ByteArray(0)) }
            val missing = File(dir, "missing.mp4")

            val hashA = DuplicateFinderEngine.partialSha256(fileA)
            val hashB = DuplicateFinderEngine.partialSha256(fileB)
            val hashStart = DuplicateFinderEngine.partialSha256(fileStart)
            val hashMid = DuplicateFinderEngine.partialSha256(fileMid)
            val hashEnd = DuplicateFinderEngine.partialSha256(fileEnd)

            assertNotNull(hashA)
            assertEquals(64, hashA!!.length)
            assertEquals(hashA, hashB)
            assertNotEquals(hashA, hashStart)
            assertNotEquals(hashA, hashMid)
            assertNotEquals(hashA, hashEnd)
            assertNull(DuplicateFinderEngine.partialSha256(empty))
            assertNull(DuplicateFinderEngine.partialSha256(missing))
            assertNull(DuplicateFinderEngine.partialSha256(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun partialSha256_handlesSmallFilesUnderThreeChunks() {
        val dir = Files.createTempDirectory("vidplayer-dupe-small").toFile()
        try {
            val data = ByteArray(20 * 1024) { (it * 31).toByte() }
            val a = File(dir, "s1.mp4").apply { writeBytes(data) }
            val b = File(dir, "s2.mp4").apply { writeBytes(data) }
            val c = File(dir, "s3.mp4").apply {
                writeBytes(data.copyOf().also { it[10_000] = (it[10_000].toInt() xor 1).toByte() })
            }
            assertEquals(DuplicateFinderEngine.partialSha256(a), DuplicateFinderEngine.partialSha256(b))
            assertNotEquals(DuplicateFinderEngine.partialSha256(a), DuplicateFinderEngine.partialSha256(c))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun dHash_and_fingerprintSimilarity_satisfyMetricInvariants() {
        val w = 9
        val h = 8
        val descending = IntArray(w * h) { idx ->
            val x = idx % w
            val shade = 255 - x * 25
            (0xFF shl 24) or (shade shl 16) or (shade shl 8) or shade
        }
        val ascending = IntArray(w * h) { idx ->
            val x = idx % w
            val shade = x * 25
            (0xFF shl 24) or (shade shl 16) or (shade shl 8) or shade
        }

        val hDesc = DuplicateFinderEngine.computeDHash(descending, w, h)
        val hAsc = DuplicateFinderEngine.computeDHash(ascending, w, h)

        assertEquals(0, DuplicateFinderEngine.hammingDistance(hDesc, hDesc))
        assertEquals(64, DuplicateFinderEngine.hammingDistance(hDesc, hAsc))
        assertEquals(1f, DuplicateFinderEngine.fingerprintSimilarity(listOf(hDesc, hDesc, hDesc), listOf(hDesc, hDesc, hDesc)), 1e-6f)
        assertEquals(0f, DuplicateFinderEngine.fingerprintSimilarity(listOf(hDesc, hDesc, hDesc), listOf(hAsc, hAsc, hAsc)), 1e-6f)
        assertEquals(0f, DuplicateFinderEngine.fingerprintSimilarity(emptyList(), emptyList()), 1e-6f)
        assertEquals(0f, DuplicateFinderEngine.fingerprintSimilarity(listOf(hDesc), listOf(hDesc, hDesc)), 1e-6f)

        // Adversarial / undersized inputs never crash
        assertEquals(0L, DuplicateFinderEngine.computeDHash(IntArray(0), 0, 0))
        assertEquals(0L, DuplicateFinderEngine.computeDHash(IntArray(4), 9, 8))

        // Fuzz 1,000 random hash triples for symmetry and [0, 1] bounds
        val rng = Random(1337)
        repeat(1_000) {
            val fp1 = listOf(rng.nextLong(), rng.nextLong(), rng.nextLong())
            val fp2 = listOf(rng.nextLong(), rng.nextLong(), rng.nextLong())
            val simAB = DuplicateFinderEngine.fingerprintSimilarity(fp1, fp2)
            val simBA = DuplicateFinderEngine.fingerprintSimilarity(fp2, fp1)
            assertEquals(simAB, simBA, 1e-6f)
            assertTrue(simAB in 0f..1f)
            assertEquals(1f, DuplicateFinderEngine.fingerprintSimilarity(fp1, fp1), 1e-6f)
        }
    }

    @Test
    fun durationsAreCompatible_fuzzSymmetryAndGuardrails() {
        assertTrue(DuplicateFinderEngine.durationsAreCompatible(0L, 0L))
        assertFalse(DuplicateFinderEngine.durationsAreCompatible(0L, 10_000L))
        assertTrue(DuplicateFinderEngine.durationsAreCompatible(120_000L, 122_000L))
        assertFalse(DuplicateFinderEngine.durationsAreCompatible(10_000L, 60_000L))
        assertTrue(DuplicateFinderEngine.durationsAreCompatible(10_000L, 13_000L))
        assertFalse(DuplicateFinderEngine.durationsAreCompatible(10_000L, 14_000L))

        val rng = Random(99)
        repeat(1_000) {
            val a = rng.nextLong(-5_000L, 10_000_000L)
            val b = rng.nextLong(-5_000L, 10_000_000L)
            assertEquals(
                DuplicateFinderEngine.durationsAreCompatible(a, b),
                DuplicateFinderEngine.durationsAreCompatible(b, a),
            )
            if (a > 0L) {
                assertTrue(DuplicateFinderEngine.durationsAreCompatible(a, a))
            }
        }
    }

    @Test
    fun rankBestFirst_prefersHigherSizeThenFavoriteThenDurationAndIsDeterministic() {
        val lowBitrate = makeVideo("low", sizeBytes = 50_000_000L, durationMs = 120_000L, favorite = true)
        val highBitrateFav = makeVideo("high_fav", sizeBytes = 250_000_000L, durationMs = 120_000L, favorite = true)
        val highBitratePlain = makeVideo("high_plain", sizeBytes = 250_000_000L, durationMs = 120_000L, favorite = false)

        val rng = Random(2026)
        repeat(200) {
            val shuffled = listOf(lowBitrate, highBitrateFav, highBitratePlain).shuffled(rng)
            val ranked = DuplicateFinderEngine.rankBestFirst(shuffled)
            assertEquals(listOf("high_fav", "high_plain", "low"), ranked.map { it.id })
        }
    }

    @Test
    fun partitionAndDurationPairing_preserveInvariantsAcrossFuzzInputs() {
        val rng = Random(777)
        repeat(300) {
            val count = rng.nextInt(0, 30)
            val items = (0 until count).map { i ->
                makeVideo("v$i", sizeBytes = rng.nextLong(100_000L, 500_000_000L), durationMs = rng.nextLong(1_000L, 600_000L))
            }
            val partitions = DuplicateFinderEngine.partitionByCompatibleDuration(items)
            val flattened = partitions.flatten().map { it.id }.sorted()
            assertEquals(items.map { it.id }.sorted(), flattened)

            val paired = DuplicateFinderEngine.findDurationPairedCandidates(items)
            assertTrue(paired.size <= items.size)
            assertEquals(paired.size, paired.map { it.id }.distinct().size)
        }
    }

    @Test
    fun duplicateVideoGroup_reclaimableBytesExcludesKeeperAndNeverNegative() {
        val keeper = makeVideo("k", sizeBytes = 400_000_000L, durationMs = 100_000L)
        val extra1 = makeVideo("e1", sizeBytes = 100_000_000L, durationMs = 100_000L)
        val extra2 = makeVideo("e2", sizeBytes = -50L, durationMs = 100_000L)
        val group = DuplicateVideoGroup(
            groupKey = "g1",
            sizeBytes = keeper.sizeBytes,
            durationMs = keeper.durationMs,
            videos = listOf(keeper, extra1, extra2),
            kind = DuplicateMatchKind.REENCODE,
            recommendedKeeperId = keeper.id,
        )
        assertEquals(100_000_000L, group.reclaimableBytes)
        assertFalse(group.isExactByteMatch)
    }

    private fun makeVideo(
        id: String,
        sizeBytes: Long,
        durationMs: Long,
        favorite: Boolean = false,
        createdAtMs: Long = 1_000L,
    ) = VideoItem(
        id = id,
        sourceId = "src1",
        fileName = "$id.mp4",
        title = id,
        uri = "file:///tmp/$id.mp4",
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        createdAtMs = createdAtMs,
        isFavorite = favorite,
    )
}

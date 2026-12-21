package ebuka.vidplayer.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class VideoFormatsFuzzTest {

    @Test
    fun hueForId_alwaysWithinValidHsvRangeIncludingIntMinValueHash() {
        // "polygenelubricants" has String.hashCode() == Int.MIN_VALUE in Java/Kotlin!
        val edgeIds = listOf(
            "",
            "polygenelubricants",
            "GydZG_",
            "DESIGNING WORKHOUSES",
            "\u0000\uFFFF",
            "🎬".repeat(100),
        )
        for (id in edgeIds) {
            val hue = VideoFormats.hueForId(id)
            assertTrue("Hue out of range for '$id': $hue", hue in 0f..359.999f)
        }

        val rng = Random(42)
        repeat(5_000) {
            val len = rng.nextInt(0, 64)
            val s = CharArray(len) { rng.nextInt(0, 0xFFFF).toChar() }.concatToString()
            val hue = VideoFormats.hueForId(s)
            assertTrue("Fuzz hue out of range: $hue", hue in 0f..359.999f)
        }
    }

    @Test
    fun formatters_surviveExtremeAndNegativeBoundaries() {
        val extremeLongs = listOf(
            Long.MIN_VALUE,
            Long.MIN_VALUE + 1,
            -1_000_000L,
            -1L,
            0L,
            1L,
            999L,
            1_000L,
            3_661_000L,
            Long.MAX_VALUE - 1,
            Long.MAX_VALUE,
        )
        for (v in extremeLongs) {
            assertTrue(VideoFormats.formatBytes(v).isNotBlank())
            assertTrue(VideoFormats.formatDurationMs(v).isNotBlank())
            assertTrue(VideoFormats.formatSignedDeltaMs(v).isNotBlank())
            VideoFormats.formatDate(v)
        }
    }

    @Test
    fun fileNameHelpers_handleHiddenMalformedAndUnicodeNames() {
        assertFalse(VideoFormats.isSupportedFileName(".hidden.mp4"))
        assertFalse(VideoFormats.isSupportedFileName(""))
        assertFalse(VideoFormats.isSupportedFileName("noext"))
        assertTrue(VideoFormats.isSupportedFileName("Movie.2026.4K.MKV"))
        assertTrue(VideoFormats.isSupportedFileName("clip.mp4"))

        val weird = listOf("", ".", "...", "   .mp4", "a/b/c.mkv", "🔥  Spaces  .webm")
        for (name in weird) {
            VideoFormats.titleFromFileName(name)
            VideoFormats.extensionFromFileName(name)
        }
    }
}

package ebuka.vidplayer.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class VectorMathFuzzTest {

    @Test
    fun l2Normalize_and_cosine_surviveNanInfZeroAndEmptyVectors() {
        val adversarial = listOf(
            FloatArray(0),
            FloatArray(512) { 0f },
            FloatArray(512) { Float.NaN },
            FloatArray(512) { Float.POSITIVE_INFINITY },
            FloatArray(512) { Float.NEGATIVE_INFINITY },
            FloatArray(512) { if (it == 0) Float.MAX_VALUE else 1f },
            FloatArray(512) { if (it == 100) Float.NaN else 0.5f },
        )

        val unit = VectorMath.l2Normalize(FloatArray(512) { 1f })
        for (vec in adversarial) {
            val norm = VectorMath.l2Normalize(vec)
            assertEquals(vec.size, norm.size)
            assertTrue("Normalized vector contained non-finite float", norm.all { it.isFinite() })

            val cos = VectorMath.cosineFloat(vec, unit)
            assertTrue("Cosine returned non-finite: $cos", cos.isFinite())
        }
    }

    @Test
    fun l2Normalize_producesUnitLengthAcrossRandomFuzzVectors() {
        val rng = Random(1337)
        repeat(1_000) {
            val v = FloatArray(VectorMath.EMBEDDING_DIM) { (rng.nextFloat() - 0.5f) * 100f }
            val norm = VectorMath.l2Normalize(v)
            val selfDot = VectorMath.cosineFloat(norm, norm)
            assertTrue("Expected unit norm, got $selfDot", abs(selfDot - 1f) < 1e-4f)
        }
    }
}

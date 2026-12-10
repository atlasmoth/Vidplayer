package ebuka.vidplayer.core.search

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

object VectorMath {
    const val EMBEDDING_DIM = 512

    fun l2Normalize(vector: FloatArray): FloatArray {
        var sumSq = 0.0
        for (v in vector) {
            sumSq += (v * v).toDouble()
        }
        val norm = sqrt(sumSq).toFloat()
        if (norm <= 1e-12f || !norm.isFinite()) return FloatArray(vector.size)
        val inv = 1f / norm
        return FloatArray(vector.size) { i -> vector[i] * inv }
    }

    fun quantizeInt8(normalized: FloatArray): Pair<ByteArray, Float> {
        var maxAbs = 0f
        for (v in normalized) {
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        val scale = if (maxAbs > 1e-8f) maxAbs / 127f else 1f / 127f
        val invScale = 1f / scale
        val bytes = ByteArray(normalized.size) { i ->
            (normalized[i] * invScale).roundToInt().coerceIn(-127, 127).toByte()
        }
        return bytes to scale
    }

    fun dotQuantized(query: FloatArray, quantized: ByteArray, scale: Float): Float {
        val len = minOf(query.size, quantized.size)
        var acc = 0f
        var i = 0
        while (i < len) {
            acc += query[i] * quantized[i].toInt()
            i++
        }
        return acc * scale
    }

    fun dequantizeAdd(target: FloatArray, quantized: ByteArray, scale: Float) {
        val len = minOf(target.size, quantized.size)
        var i = 0
        while (i < len) {
            target[i] += quantized[i].toInt() * scale
            i++
        }
    }

    fun cosineFloat(a: FloatArray, b: FloatArray): Float {
        val len = minOf(a.size, b.size)
        var dot = 0f
        var i = 0
        while (i < len) {
            dot += a[i] * b[i]
            i++
        }
        return dot
    }
}

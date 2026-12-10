package ebuka.vidplayer.core.search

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

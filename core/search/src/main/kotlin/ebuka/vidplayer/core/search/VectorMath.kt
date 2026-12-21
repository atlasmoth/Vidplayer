package ebuka.vidplayer.core.search

import kotlin.math.sqrt

object VectorMath {
    const val EMBEDDING_DIM = 512

    fun l2Normalize(vector: FloatArray): FloatArray {
        if (vector.isEmpty()) return FloatArray(0)
        var sumSq = 0.0
        for (v in vector) {
            if (!v.isFinite()) return FloatArray(vector.size)
            sumSq += (v * v).toDouble()
        }
        val norm = sqrt(sumSq).toFloat()
        if (norm <= 1e-12f || !norm.isFinite()) return FloatArray(vector.size)
        val inv = 1f / norm
        return FloatArray(vector.size) { i -> vector[i] * inv }
    }

    fun cosineFloat(a: FloatArray, b: FloatArray): Float {
        val len = minOf(a.size, b.size)
        if (len == 0) return 0f
        var dot = 0f
        var i = 0
        while (i < len) {
            val av = a[i]
            val bv = b[i]
            if (!av.isFinite() || !bv.isFinite()) return 0f
            dot += av * bv
            i++
        }
        return if (dot.isFinite()) dot else 0f
    }
}

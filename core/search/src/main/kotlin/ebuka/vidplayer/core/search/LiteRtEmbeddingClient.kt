package ebuka.vidplayer.core.search

import android.graphics.Bitmap
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.EmbeddingEngine
import com.google.ai.edge.litertlm.EmbeddingEngineConfig
import com.google.ai.edge.litertlm.EmbeddingOptions
import com.google.ai.edge.litertlm.InputData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class LiteRtEmbeddingClient(
    private val modelManager: VisualModelManager,
) {
    private val mutex = Mutex()
    private var engine: EmbeddingEngine? = null
    private var activeBackendLabel: String = "Unloaded"

    private val embedOptions = EmbeddingOptions(
        normalize = true,
        insertSpecialTokens = true,
        outputSize = VectorMath.EMBEDDING_DIM,
        visionTokensPerImage = VISION_TOKENS_PER_IMAGE,
    )

    fun activeBackend(): String = activeBackendLabel

    suspend fun embedQueryText(query: String): FloatArray? = withContext(Dispatchers.Default) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext null
        mutex.withLock {
            val eng = ensureEngineLocked() ?: return@withLock null
            runCatching {
                val prompt = "task: search result | query: $trimmed"
                val response = eng.computeEmbedding(listOf(InputData.Text(prompt)), embedOptions)
                normalizeIfValid(response.embedding)
            }.getOrNull()
        }
    }

    suspend fun embedVideoMetadata(title: String, folderPath: String): FloatArray? = withContext(Dispatchers.Default) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return@withContext null
        val content = if (folderPath.isNotBlank()) "$cleanTitle ($folderPath)" else cleanTitle
        mutex.withLock {
            val eng = ensureEngineLocked() ?: return@withLock null
            runCatching {
                val prompt = "title: $cleanTitle | text: $content"
                val response = eng.computeEmbedding(listOf(InputData.Text(prompt)), embedOptions)
                normalizeIfValid(response.embedding)
            }.getOrNull()
        }
    }

    suspend fun embedImageBytes(jpegBytes: ByteArray): FloatArray? = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) return@withContext null
        mutex.withLock {
            val eng = ensureEngineLocked() ?: return@withLock null
            runCatching {
                val response = eng.computeEmbedding(listOf(InputData.Image(jpegBytes)), embedOptions)
                normalizeIfValid(response.embedding)
            }.getOrNull()
        }
    }

    suspend fun embedBitmap(bitmap: Bitmap): FloatArray? = withContext(Dispatchers.Default) {
        val jpegBytes = bitmapToJpegBytes(bitmap) ?: return@withContext null
        embedImageBytes(jpegBytes)
    }

    suspend fun release() = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                engine?.close()
            } catch (_: Exception) {
            }
            engine = null
            activeBackendLabel = "Unloaded"
        }
    }

    private fun ensureEngineLocked(): EmbeddingEngine? {
        engine?.let { if (it.isInitialized()) return it }
        if (!modelManager.isModelReady()) return null
        val modelPath = modelManager.modelFile.absolutePath
        val cacheDirPath = modelManager.cacheDir.absolutePath

        val gpuEngine = tryInitEngine(
            modelPath = modelPath,
            cacheDirPath = cacheDirPath,
            backend = Backend.GPU(),
            visionBackend = Backend.GPU(),
        )
        if (gpuEngine != null) {
            engine = gpuEngine
            activeBackendLabel = "GPU"
            return gpuEngine
        }

        val cpuEngine = tryInitEngine(
            modelPath = modelPath,
            cacheDirPath = cacheDirPath,
            backend = Backend.CPU(),
            visionBackend = Backend.CPU(),
        )
        if (cpuEngine != null) {
            engine = cpuEngine
            activeBackendLabel = "CPU"
            return cpuEngine
        }
        return null
    }

    private fun tryInitEngine(
        modelPath: String,
        cacheDirPath: String,
        backend: Backend,
        visionBackend: Backend,
    ): EmbeddingEngine? {
        return try {
            val config = EmbeddingEngineConfig(
                modelPath = modelPath,
                backend = backend,
                visionBackend = visionBackend,
                cacheDir = cacheDirPath,
                visionTokensPerImage = VISION_TOKENS_PER_IMAGE,
            )
            EmbeddingEngine(config).apply { initialize() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun normalizeIfValid(raw: FloatArray): FloatArray? {
        if (raw.isEmpty()) return null
        for (v in raw) {
            if (!v.isFinite()) return null
        }
        return VectorMath.l2Normalize(raw)
    }

    private fun bitmapToJpegBytes(bitmap: Bitmap): ByteArray? {
        return try {
            val maxDim = 384
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val scaled = if (w > maxDim || h > maxDim) {
                val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (w * ratio).toInt().coerceAtLeast(32),
                    (h * ratio).toInt().coerceAtLeast(32),
                    true,
                )
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            if (scaled !== bitmap) scaled.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val VISION_TOKENS_PER_IMAGE = 70
    }
}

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
    private val yieldSignal: PlaybackYieldSignal,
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
        yieldSignal.withInteractiveSearch {
            mutex.withLock {
                val eng = ensureEngineLocked() ?: return@withLock null
                runCatching {
                    val prompt = "task: search result | query: $trimmed"
                    val response = eng.computeEmbedding(listOf(InputData.Text(prompt)), embedOptions)
                    normalizeIfValid(response.embedding)
                }.getOrNull()
            }
        }
    }

    suspend fun embedVideoMetadata(title: String, folderPath: String): FloatArray? = withContext(Dispatchers.Default) {
        val prompt = buildMetadataPrompt(title, folderPath) ?: return@withContext null
        mutex.withLock {
            val eng = ensureEngineLocked() ?: return@withLock null
            runCatching {
                val response = eng.computeEmbedding(listOf(InputData.Text(prompt)), embedOptions)
                normalizeIfValid(response.embedding)
            }.getOrNull()
        }
    }

    suspend fun embedVideoMetadataBatch(items: List<Pair<String, String>>): List<FloatArray?> =
        withContext(Dispatchers.Default) {
            if (items.isEmpty()) return@withContext emptyList()
            val prompts = items.map { (title, folder) -> buildMetadataPrompt(title, folder) }
            val results = arrayOfNulls<FloatArray>(items.size)
            val validIndices = ArrayList<Int>(items.size)
            val validInputs = ArrayList<List<InputData>>(items.size)
            for (i in prompts.indices) {
                val p = prompts[i] ?: continue
                validIndices += i
                validInputs += listOf(InputData.Text(p))
            }
            if (validInputs.isEmpty()) return@withContext results.toList()

            mutex.withLock {
                val eng = ensureEngineLocked() ?: return@withLock results.toList()
                var offset = 0
                while (offset < validInputs.size) {
                    val end = minOf(offset + MAX_TEXT_BATCH_SIZE, validInputs.size)
                    val chunkInputs = validInputs.subList(offset, end)
                    val batchResp = runCatching {
                        eng.computeEmbeddingBatch(chunkInputs, embedOptions)
                    }.getOrNull()

                    if (batchResp != null && batchResp.size == chunkInputs.size) {
                        for (j in chunkInputs.indices) {
                            results[validIndices[offset + j]] = normalizeIfValid(batchResp[j].embedding)
                        }
                    } else {
                        for (j in chunkInputs.indices) {
                            results[validIndices[offset + j]] = runCatching {
                                normalizeIfValid(eng.computeEmbedding(chunkInputs[j], embedOptions).embedding)
                            }.getOrNull()
                        }
                    }
                    offset = end
                }
            }
            results.toList()
        }

    suspend fun embedImageBytes(jpegBytes: ByteArray): FloatArray? = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) return@withContext null
        yieldSignal.withInteractiveSearch {
            mutex.withLock {
                val eng = ensureEngineLocked() ?: return@withLock null
                runCatching {
                    val response = eng.computeEmbedding(listOf(InputData.Image(jpegBytes)), embedOptions)
                    normalizeIfValid(response.embedding)
                }.getOrNull()
            }
        }
    }

    suspend fun embedImageBytesBatch(jpegs: List<ByteArray>): List<FloatArray?> =
        withContext(Dispatchers.Default) {
            if (jpegs.isEmpty()) return@withContext emptyList()
            val results = arrayOfNulls<FloatArray>(jpegs.size)
            val validIndices = ArrayList<Int>(jpegs.size)
            val validInputs = ArrayList<List<InputData>>(jpegs.size)
            for (i in jpegs.indices) {
                val bytes = jpegs[i]
                if (bytes.isEmpty()) continue
                validIndices += i
                validInputs += listOf(InputData.Image(bytes))
            }
            if (validInputs.isEmpty()) return@withContext results.toList()

            mutex.withLock {
                val eng = ensureEngineLocked() ?: return@withLock results.toList()
                var offset = 0
                while (offset < validInputs.size) {
                    val end = minOf(offset + MAX_IMAGE_BATCH_SIZE, validInputs.size)
                    val chunkInputs = validInputs.subList(offset, end)
                    val batchResp = runCatching {
                        eng.computeEmbeddingBatch(chunkInputs, embedOptions)
                    }.getOrNull()

                    if (batchResp != null && batchResp.size == chunkInputs.size) {
                        for (j in chunkInputs.indices) {
                            results[validIndices[offset + j]] = normalizeIfValid(batchResp[j].embedding)
                        }
                    } else {
                        for (j in chunkInputs.indices) {
                            results[validIndices[offset + j]] = runCatching {
                                normalizeIfValid(eng.computeEmbedding(chunkInputs[j], embedOptions).embedding)
                            }.getOrNull()
                        }
                    }
                    offset = end
                }
            }
            results.toList()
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

    private fun buildMetadataPrompt(title: String, folderPath: String): String? {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return null
        val content = if (folderPath.isNotBlank()) "$cleanTitle ($folderPath)" else cleanTitle
        return "title: $cleanTitle | text: $content"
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
            val maxDim = 320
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
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            if (scaled !== bitmap) scaled.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val VISION_TOKENS_PER_IMAGE = 70
        private const val MAX_IMAGE_BATCH_SIZE = 4
        private const val MAX_TEXT_BATCH_SIZE = 16
    }
}

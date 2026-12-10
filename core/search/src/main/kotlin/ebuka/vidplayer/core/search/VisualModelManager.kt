package ebuka.vidplayer.core.search

import android.content.Context
import ebuka.vidplayer.core.model.VisualModelState
import ebuka.vidplayer.core.model.VisualModelStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class VisualModelManager(
    private val context: Context,
    baseHttpClient: OkHttpClient,
) {
    private val downloadMutex = Mutex()
    private val downloadClient = baseHttpClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val modelDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    val modelFile: File
        get() = File(modelDir, MODEL_FILE_NAME)

    val cacheDir: File
        get() = File(context.cacheDir, "litert_embed_cache").apply { mkdirs() }

    private val partFile: File
        get() = File(modelDir, "$MODEL_FILE_NAME.part")

    private val _state = MutableStateFlow(readInitialState())
    val state: StateFlow<VisualModelState> = _state.asStateFlow()

    fun isModelReady(): Boolean = modelFile.exists() && modelFile.length() >= MIN_VALID_MODEL_BYTES

    fun refreshState() {
        if (downloadMutex.isLocked) return
        _state.value = readInitialState()
    }

    fun markDownloadEnqueued() {
        if (downloadMutex.isLocked) return
        if (isModelReady()) {
            _state.value = readInitialState()
            return
        }
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        _state.value = VisualModelState(
            status = VisualModelStatus.DOWNLOADING,
            downloadedBytes = existingBytes,
            totalBytes = EXPECTED_MODEL_BYTES,
        )
    }

    fun markCancelled() {
        _state.value = readInitialState()
    }

    suspend fun downloadBlocking(
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Boolean = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
            if (isModelReady()) {
                val len = modelFile.length()
                _state.value = VisualModelState(
                    status = VisualModelStatus.READY,
                    downloadedBytes = len,
                    totalBytes = len,
                    modelPath = modelFile.absolutePath,
                )
                return@withLock true
            }

            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            _state.value = VisualModelState(
                status = VisualModelStatus.DOWNLOADING,
                downloadedBytes = existingBytes,
                totalBytes = EXPECTED_MODEL_BYTES,
            )
            onProgress(existingBytes, EXPECTED_MODEL_BYTES)

            try {
                val requestBuilder = Request.Builder().url(MODEL_DOWNLOAD_URL)
                if (existingBytes > 0L) {
                    requestBuilder.addHeader("Range", "bytes=$existingBytes-")
                }

                downloadClient.newCall(requestBuilder.build()).execute().use { response ->
                    val isResume = response.code == 206 && existingBytes > 0L
                    if (!response.isSuccessful && response.code != 206) {
                        if (response.code == 416 && partFile.exists()) {
                            partFile.delete()
                        }
                        throw IllegalStateException("Download failed (HTTP ${response.code})")
                    }

                    val body = response.body
                    val contentLength = body.contentLength()
                    val totalBytes = when {
                        isResume && contentLength > 0L -> existingBytes + contentLength
                        contentLength > 0L -> contentLength
                        else -> EXPECTED_MODEL_BYTES
                    }

                    if (!isResume && partFile.exists()) {
                        partFile.delete()
                    }

                    var written = if (isResume) existingBytes else 0L
                    var lastEmitAt = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(partFile, isResume).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                written += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitAt >= 250L || written >= totalBytes) {
                                    lastEmitAt = now
                                    val clampedTotal = totalBytes.coerceAtLeast(written)
                                    _state.value = VisualModelState(
                                        status = VisualModelStatus.DOWNLOADING,
                                        downloadedBytes = written,
                                        totalBytes = clampedTotal,
                                    )
                                    onProgress(written, clampedTotal)
                                }
                            }
                            output.flush()
                        }
                    }

                    if (partFile.length() < MIN_VALID_MODEL_BYTES) {
                        partFile.delete()
                        throw IllegalStateException("Downloaded model file is incomplete")
                    }

                    if (modelFile.exists()) modelFile.delete()
                    if (!partFile.renameTo(modelFile)) {
                        partFile.copyTo(modelFile, overwrite = true)
                        partFile.delete()
                    }

                    val finalSize = modelFile.length()
                    _state.value = VisualModelState(
                        status = VisualModelStatus.READY,
                        downloadedBytes = finalSize,
                        totalBytes = finalSize,
                        modelPath = modelFile.absolutePath,
                    )
                    onProgress(finalSize, finalSize)
                    true
                }
            } catch (ce: CancellationException) {
                _state.value = readInitialState()
                throw ce
            } catch (e: Exception) {
                _state.value = VisualModelState(
                    status = VisualModelStatus.ERROR,
                    downloadedBytes = if (partFile.exists()) partFile.length() else 0L,
                    totalBytes = EXPECTED_MODEL_BYTES,
                    errorMessage = e.message ?: "Model download failed",
                )
                throw e
            }
        }
    }

    fun deleteModel() {
        runCatching { modelFile.delete() }
        runCatching { partFile.delete() }
        runCatching { cacheDir.deleteRecursively() }
        _state.value = VisualModelState(status = VisualModelStatus.NOT_DOWNLOADED)
    }

    private fun readInitialState(): VisualModelState {
        return if (isModelReady()) {
            val len = modelFile.length()
            VisualModelState(
                status = VisualModelStatus.READY,
                downloadedBytes = len,
                totalBytes = len,
                modelPath = modelFile.absolutePath,
            )
        } else {
            val partial = if (partFile.exists()) partFile.length() else 0L
            VisualModelState(
                status = VisualModelStatus.NOT_DOWNLOADED,
                downloadedBytes = partial,
                totalBytes = EXPECTED_MODEL_BYTES,
            )
        }
    }

    companion object {
        const val MODEL_VERSION = "embeddinggemma2-tv-440m-512d-v1"
        const val MODEL_FILE_NAME = "embeddinggemma-2-text-vision-440m.litertlm"
        const val MODEL_DISPLAY_NAME = "EmbeddingGemma 2 (Text-Vision 440M)"
        const val MODEL_DOWNLOAD_URL =
            "https://huggingface.co/litert-community/embeddinggemma-2-text-vision-440m-litert-lm/resolve/main/embeddinggemma-2-text-vision-440m.litertlm"
        const val EXPECTED_MODEL_BYTES = 387_800_000L
        private const val MIN_VALID_MODEL_BYTES = 200_000_000L
    }
}

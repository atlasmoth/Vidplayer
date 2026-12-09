package ebuka.vidplayer.core.player

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import ebuka.vidplayer.core.model.ClipExportState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class VideoClipExporter(
    private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(ClipExportState())
    val state: StateFlow<ClipExportState> = _state.asStateFlow()

    private var activeTransformer: Transformer? = null
    private var progressJob: Job? = null
    private var tempFile: File? = null

    fun exportClip(
        videoUri: String,
        title: String,
        startMs: Long,
        endMs: Long,
    ) {
        if (endMs <= startMs + 300L) {
            _state.value = ClipExportState(lastResultMessage = "Clip must be at least 0.3s long")
            return
        }

        mainHandler.post {
            cancelInternal()

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeName = title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(36).ifBlank { "clip" }
            val displayName = "${safeName}_clip_${timestamp}.mp4"
            val outputFile = File(context.cacheDir, displayName)
            tempFile = outputFile

            _state.value = ClipExportState(isExporting = true, progressPercent = 0)

            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(videoUri))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs.coerceAtLeast(0L))
                        .setEndPositionMs(endMs)
                        .build()
                )
                .build()

            val editedMediaItem = EditedMediaItem.Builder(mediaItem).build()

            val transformer = Transformer.Builder(context)
                .setLooper(Looper.getMainLooper())
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        progressJob?.cancel()
                        activeTransformer = null
                        scope.launch(Dispatchers.IO) {
                            val saved = saveToMovies(outputFile, displayName)
                            outputFile.delete()
                            _state.value = ClipExportState(
                                isExporting = false,
                                progressPercent = if (saved) 100 else 0,
                                lastResultMessage = if (saved) {
                                    "Clip saved to Movies/Vidplayer/$displayName"
                                } else {
                                    "Failed to save exported clip"
                                },
                            )
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        progressJob?.cancel()
                        activeTransformer = null
                        outputFile.delete()
                        _state.value = ClipExportState(
                            isExporting = false,
                            progressPercent = 0,
                            lastResultMessage = "Clip export failed (${exportException.errorCodeName})",
                        )
                    }
                })
                .build()

            activeTransformer = transformer
            runCatching {
                transformer.start(editedMediaItem, outputFile.absolutePath)
            }.onFailure { err ->
                activeTransformer = null
                outputFile.delete()
                _state.value = ClipExportState(
                    isExporting = false,
                    progressPercent = 0,
                    lastResultMessage = "Could not start export: ${err.message ?: "unsupported format"}",
                )
                return@post
            }

            val holder = ProgressHolder()
            progressJob = scope.launch {
                while (activeTransformer === transformer) {
                    val state = transformer.getProgress(holder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        _state.value = ClipExportState(
                            isExporting = true,
                            progressPercent = holder.progress.coerceIn(0, 99),
                        )
                    }
                    delay(200L)
                }
            }
        }
    }

    fun cancel() {
        mainHandler.post {
            cancelInternal()
            _state.value = ClipExportState(lastResultMessage = "Clip export canceled")
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(lastResultMessage = null)
    }

    private fun cancelInternal() {
        progressJob?.cancel()
        progressJob = null
        try {
            activeTransformer?.cancel()
        } catch (_: Exception) {
        }
        activeTransformer = null
        tempFile?.delete()
        tempFile = null
    }

    private fun saveToMovies(sourceFile: File, displayName: String): Boolean {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Vidplayer")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("Output stream unavailable")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, publish, null, null)
            }
            true
        }.getOrElse {
            resolver.delete(uri, null, null)
            false
        }
    }
}

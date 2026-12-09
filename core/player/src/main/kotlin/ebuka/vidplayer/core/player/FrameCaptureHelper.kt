package ebuka.vidplayer.core.player

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import ebuka.vidplayer.core.model.VideoFormats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class FrameCaptureHelper(private val context: Context) {

    suspend fun captureFrame(
        videoUri: String,
        title: String,
        positionMs: Long,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            val bitmap: Bitmap = try {
                val uri = Uri.parse(videoUri)
                when {
                    uri.scheme == "file" && !uri.path.isNullOrBlank() -> retriever.setDataSource(uri.path)
                    uri.scheme == "http" || uri.scheme == "https" -> retriever.setDataSource(videoUri, emptyMap())
                    else -> retriever.setDataSource(context, uri)
                }
                val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: error("Could not decode frame at ${VideoFormats.formatDurationMs(positionMs)}")
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            try {
                val safeTitle = title.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40).ifBlank { "Frame" }
                val stamp = VideoFormats.formatDurationMs(positionMs).replace(':', '-')
                val fileName = "Vidplayer_${safeTitle}_${stamp}_${System.currentTimeMillis() % 10000}.png"

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Vidplayer")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val destUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Could not create gallery entry")
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    } ?: error("Could not write image stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    context.contentResolver.update(destUri, values, null, null)
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "Vidplayer",
                    ).apply { mkdirs() }
                    FileOutputStream(File(dir, fileName)).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
                fileName
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }
}

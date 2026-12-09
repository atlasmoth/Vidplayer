package ebuka.vidplayer.core.player

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import ebuka.vidplayer.core.model.MediaTechInfo
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class MediaTechInspector(private val context: Context) {

    suspend fun inspect(video: VideoItem): MediaTechInfo = withContext(Dispatchers.IO) {
        var width = 0
        var height = 0
        var videoCodec = "Unknown"
        var frameRate = 0f
        var bitrateKbps = 0
        var durationMs = video.durationMs
        var isHdr = false
        var hdrFormat: String? = null
        val audioSummaries = mutableListOf<String>()
        var subtitleCount = 0

        val uri = Uri.parse(video.uri)
        val scheme = uri.scheme?.lowercase()

        if (scheme in setOf("file", "content", "http", "https")) {
            val extractor = MediaExtractor()
            try {
                when {
                    scheme == "file" && !uri.path.isNullOrBlank() -> extractor.setDataSource(uri.path!!)
                    scheme == "http" || scheme == "https" -> extractor.setDataSource(video.uri, emptyMap())
                    else -> extractor.setDataSource(context, uri, null)
                }

                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    when {
                        mime.startsWith("video/") -> {
                            videoCodec = friendlyVideoCodec(mime)
                            if (format.containsKey(MediaFormat.KEY_WIDTH)) {
                                width = format.getInteger(MediaFormat.KEY_WIDTH)
                            }
                            if (format.containsKey(MediaFormat.KEY_HEIGHT)) {
                                height = format.getInteger(MediaFormat.KEY_HEIGHT)
                            }
                            if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                                frameRate = try {
                                    format.getFloat(MediaFormat.KEY_FRAME_RATE)
                                } catch (_: Exception) {
                                    format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                                }
                            }
                            if (format.containsKey(MediaFormat.KEY_DURATION) && durationMs <= 0L) {
                                durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                            }
                            if (mime.contains("dolby-vision", ignoreCase = true)) {
                                isHdr = true
                                hdrFormat = "Dolby Vision"
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                                format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)
                            ) {
                                when (format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)) {
                                    MediaFormat.COLOR_TRANSFER_ST2084 -> {
                                        isHdr = true
                                        hdrFormat = "HDR10"
                                    }
                                    MediaFormat.COLOR_TRANSFER_HLG -> {
                                        isHdr = true
                                        hdrFormat = "HLG"
                                    }
                                }
                            }
                        }
                        mime.startsWith("audio/") -> {
                            val codec = mime.substringAfter('/').uppercase(Locale.ROOT)
                                .replace("MP4A-LATM", "AAC")
                            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                when (val c = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    1 -> "Mono"
                                    2 -> "Stereo"
                                    6 -> "5.1"
                                    8 -> "7.1"
                                    else -> "${c}ch"
                                }
                            } else ""
                            val lang = format.getString(MediaFormat.KEY_LANGUAGE)
                                ?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
                                ?.uppercase(Locale.ROOT)
                            audioSummaries += listOfNotNull(lang, codec, channels.ifBlank { null })
                                .joinToString(" · ")
                        }
                        mime.startsWith("text/") || mime.contains("subtitle") || mime.contains("cea") ||
                            mime.contains("subrip") || mime.contains("pgs") || mime.contains("vobsub") -> {
                            subtitleCount++
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    extractor.release()
                } catch (_: Exception) {
                }
            }

            val retriever = MediaMetadataRetriever()
            try {
                when {
                    scheme == "file" && !uri.path.isNullOrBlank() -> retriever.setDataSource(uri.path)
                    scheme == "http" || scheme == "https" -> retriever.setDataSource(video.uri, emptyMap())
                    else -> retriever.setDataSource(context, uri)
                }
                if (width <= 0) {
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                }
                if (height <= 0) {
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                }
                if (durationMs <= 0L) {
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                }
                bitrateKbps = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L).div(1000L).toInt()
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

        if (bitrateKbps <= 0 && video.sizeBytes > 0L && durationMs > 0L) {
            bitrateKbps = ((video.sizeBytes * 8L) / durationMs).toInt()
        }

        MediaTechInfo(
            title = video.title,
            fileName = video.fileName,
            uri = video.uri,
            sizeBytes = video.sizeBytes,
            durationMs = durationMs,
            width = width,
            height = height,
            videoCodec = videoCodec,
            frameRate = frameRate,
            bitrateKbps = bitrateKbps,
            isHdr = isHdr,
            hdrFormat = hdrFormat,
            audioTracksSummary = audioSummaries,
            subtitleTrackCount = subtitleCount,
        )
    }

    private fun friendlyVideoCodec(mime: String): String = when (mime.lowercase(Locale.ROOT)) {
        "video/hevc" -> "HEVC (H.265)"
        "video/avc" -> "H.264 (AVC)"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/dolby-vision" -> "Dolby Vision"
        "video/mp4v-es" -> "MPEG-4"
        else -> mime.substringAfter('/').uppercase(Locale.ROOT)
    }
}

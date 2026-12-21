package ebuka.vidplayer.core.model

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object VideoFormats {
    val supportedExtensions: Set<String> = setOf(
        "mp4", "m4v", "mov", "webm", "mkv", "avi", "ts", "3gp", "mpeg", "mpg",
    )

    fun isSupportedFileName(fileName: String): Boolean {
        if (fileName.startsWith(".")) return false
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in supportedExtensions
    }

    fun titleFromFileName(fileName: String): String =
        fileName
            .substringBeforeLast('.')
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifEmpty { fileName }

    fun extensionFromFileName(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun hueForId(id: String): Float {
        var hash = 0
        for (ch in id) {
            hash = hash * 31 + ch.code
        }
        return ((hash and 0x7fffffff) % 360).toFloat()
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024.0 && index < units.lastIndex) {
            value /= 1024.0
            index++
        }
        return if (index == 0) {
            "${bytes} B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[index])
        }
    }

    fun formatDurationMs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatSignedDeltaMs(deltaMs: Long): String {
        val prefix = if (deltaMs >= 0L) "+" else "−"
        val magnitude = if (deltaMs == Long.MIN_VALUE) Long.MAX_VALUE else abs(deltaMs)
        return "$prefix${formatDurationMs(magnitude)}"
    }

    fun formatDate(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))
    }
}

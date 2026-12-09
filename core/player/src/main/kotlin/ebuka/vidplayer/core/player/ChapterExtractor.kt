package ebuka.vidplayer.core.player

import android.content.Context
import android.net.Uri
import ebuka.vidplayer.core.model.ChapterMarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ChapterExtractor(private val context: Context) {

    suspend fun extractChapters(uriString: String, durationMs: Long): List<ChapterMarker> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                if (uri.scheme == "http" || uri.scheme == "https") return@runCatching emptyList()

                val bytes = readHeaderAndTrailer(uri)
                if (bytes.isEmpty()) return@runCatching emptyList()

                val parsed = parseMkvChapters(bytes)
                    .ifEmpty { parseMp4ChplChapters(bytes) }
                    .distinctBy { it.startMs }
                    .sortedBy { it.startMs }

                parsed.mapIndexed { idx, marker ->
                    val nextStart = parsed.getOrNull(idx + 1)?.startMs ?: durationMs
                    marker.copy(endMs = nextStart.coerceAtLeast(marker.startMs))
                }
            }.getOrDefault(emptyList())
        }

    private fun readHeaderAndTrailer(uri: Uri): ByteArray {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val file = File(uri.path!!)
            if (!file.exists() || !file.canRead()) return ByteArray(0)
            val length = file.length()
            RandomAccessFile(file, "r").use { raf ->
                if (length <= MAX_FULL_READ) {
                    val buf = ByteArray(length.toInt())
                    raf.readFully(buf)
                    return buf
                }
                val headSize = SLICE_BYTES
                val tailSize = SLICE_BYTES
                val out = ByteArray(headSize + tailSize)
                raf.readFully(out, 0, headSize)
                raf.seek(length - tailSize)
                raf.readFully(out, headSize, tailSize)
                return out
            }
        }

        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            val len = afd.length
            afd.createInputStream().use { stream ->
                if (len in 1..MAX_FULL_READ) {
                    return stream.readBytes()
                }
                val head = ByteArray(SLICE_BYTES)
                var read = 0
                while (read < head.size) {
                    val n = stream.read(head, read, head.size - read)
                    if (n <= 0) break
                    read += n
                }
                return head.copyOf(read)
            }
        }
        return ByteArray(0)
    }

    private fun parseMkvChapters(data: ByteArray): List<ChapterMarker> {
        // EBML Chapters element ID: 0x10 0x43 0xA7 0x70
        val start = indexOfPattern(data, byteArrayOf(0x10, 0x43, 0xA7.toByte(), 0x70))
        if (start < 0) return emptyList()

        val chapters = mutableListOf<ChapterMarker>()
        var pos = start + 4
        val (_, sizeLen) = readEbmlVint(data, pos) ?: return emptyList()
        pos += sizeLen
        val endLimit = (pos + 256 * 1024).coerceAtMost(data.size)

        while (pos + 3 < endLimit) {
            if (data[pos] == 0xB6.toByte()) {
                pos += 1
                val (atomSize, atomLen) = readEbmlVint(data, pos) ?: break
                pos += atomLen
                val atomEnd = (pos + atomSize.toInt()).coerceAtMost(endLimit)
                var timeStartNs = -1L
                var title: String? = null
                var inner = pos
                while (inner + 2 < atomEnd) {
                    val b = data[inner].toInt() and 0xFF
                    when (b) {
                        0x91 -> {
                            inner += 1
                            val (sz, sl) = readEbmlVint(data, inner) ?: break
                            inner += sl
                            if (sz in 1..8 && inner + sz <= atomEnd) {
                                var v = 0L
                                for (i in 0 until sz.toInt()) {
                                    v = (v shl 8) or (data[inner + i].toLong() and 0xFFL)
                                }
                                timeStartNs = v
                                inner += sz.toInt()
                            } else {
                                break
                            }
                        }
                        0x80 -> {
                            inner += 1
                            val (_, sl) = readEbmlVint(data, inner) ?: break
                            inner += sl
                        }
                        0x85 -> {
                            inner += 1
                            val (sz, sl) = readEbmlVint(data, inner) ?: break
                            inner += sl
                            if (sz in 1..256 && inner + sz <= atomEnd) {
                                title = String(data, inner, sz.toInt(), Charsets.UTF_8).trim()
                                inner += sz.toInt()
                            } else {
                                break
                            }
                        }
                        else -> inner += 1
                    }
                }
                if (timeStartNs >= 0L) {
                    chapters += ChapterMarker(
                        title = title?.ifBlank { null } ?: "Chapter ${chapters.size + 1}",
                        startMs = timeStartNs / 1_000_000L,
                    )
                }
                pos = atomEnd
            } else {
                pos += 1
            }
        }
        return chapters
    }

    private fun parseMp4ChplChapters(data: ByteArray): List<ChapterMarker> {
        val marker = indexOfPattern(data, byteArrayOf('c'.code.toByte(), 'h'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte()))
        if (marker < 4 || marker + 12 >= data.size) return emptyList()

        val boxSize = ByteBuffer.wrap(data, marker - 4, 4).order(ByteOrder.BIG_ENDIAN).int
        if (boxSize <= 12 || marker - 4 + boxSize > data.size) return emptyList()

        val version = data[marker + 4].toInt() and 0xFF
        var pos = marker + 8
        if (version == 1) pos += 4
        if (pos >= data.size) return emptyList()
        val count = data[pos].toInt() and 0xFF
        pos += 1

        val chapters = mutableListOf<ChapterMarker>()
        val limit = (marker - 4 + boxSize).coerceAtMost(data.size)
        for (i in 0 until count) {
            if (pos + 9 > limit) break
            val time100Ns = ByteBuffer.wrap(data, pos, 8).order(ByteOrder.BIG_ENDIAN).long
            pos += 8
            val titleLen = data[pos].toInt() and 0xFF
            pos += 1
            if (pos + titleLen > limit) break
            val title = String(data, pos, titleLen, Charsets.UTF_8).trim()
            pos += titleLen
            chapters += ChapterMarker(
                title = title.ifBlank { "Chapter ${i + 1}" },
                startMs = (time100Ns / 10_000L).coerceAtLeast(0L),
            )
        }
        return chapters
    }

    private fun readEbmlVint(data: ByteArray, offset: Int): Pair<Long, Int>? {
        if (offset >= data.size) return null
        val first = data[offset].toInt() and 0xFF
        if (first == 0) return null
        var mask = 0x80
        var length = 1
        while (length <= 8 && (first and mask) == 0) {
            mask = mask shr 1
            length++
        }
        if (length > 8 || offset + length > data.size) return null
        var value = (first and (mask - 1)).toLong()
        for (i in 1 until length) {
            value = (value shl 8) or (data[offset + i].toLong() and 0xFFL)
        }
        return value to length
    }

    private fun indexOfPattern(data: ByteArray, pattern: ByteArray): Int {
        outer@ for (i in 0..(data.size - pattern.size)) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }

    companion object {
        private const val SLICE_BYTES = 512 * 1024
        private const val MAX_FULL_READ = 2 * 1024 * 1024L
    }
}

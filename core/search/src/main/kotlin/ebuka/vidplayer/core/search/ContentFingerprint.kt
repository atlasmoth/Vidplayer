package ebuka.vidplayer.core.search

import android.content.Context
import android.net.Uri
import ebuka.vidplayer.core.model.VideoItem
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Computes a fast, stable content fingerprint (`fp_<sizeBytes>_<partialSha256>`)
 * by hashing the file length + 3x64 KB chunks (start, middle, end) in <1ms.
 *
 * Allows identical video files imported through multiple sources (or moved
 * across folders) to share a single set of ObjectBox embeddings without
 * re-decoding or running EmbeddingGemma 2 twice.
 */
object ContentFingerprint {
    private const val PARTIAL_CHUNK_BYTES = 64 * 1024

    fun computeContentKey(context: Context, video: VideoItem): String {
        val digest = computePartialSha256(context, video.uri) ?: return video.id
        return "fp_${video.sizeBytes}_$digest"
    }

    fun computePartialSha256(context: Context, uriString: String): String? {
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase()
        if (scheme == "file") {
            val path = parsed.path ?: return null
            return DuplicateFinderEngine.partialSha256(File(path))
        }
        if (scheme != "content") return null
        return try {
            context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { afd ->
                afd.createInputStream().use { fis ->
                    val channel = fis.channel
                    val fileSize = channel.size()
                    if (fileSize <= 0L) return null
                    val md = MessageDigest.getInstance("SHA-256")
                    md.update(ByteBuffer.allocate(8).putLong(fileSize).array())

                    val chunk = ByteBuffer.allocate(PARTIAL_CHUNK_BYTES)
                    if (fileSize <= PARTIAL_CHUNK_BYTES * 3L) {
                        channel.position(0L)
                        while (true) {
                            chunk.clear()
                            val read = channel.read(chunk)
                            if (read <= 0) break
                            md.update(chunk.array(), 0, read)
                        }
                    } else {
                        val offsets = longArrayOf(
                            0L,
                            (fileSize / 2L) - (PARTIAL_CHUNK_BYTES / 2L),
                            fileSize - PARTIAL_CHUNK_BYTES,
                        )
                        for (off in offsets) {
                            channel.position(off.coerceAtLeast(0L))
                            var remaining = PARTIAL_CHUNK_BYTES
                            while (remaining > 0) {
                                chunk.clear()
                                chunk.limit(remaining)
                                val read = channel.read(chunk)
                                if (read <= 0) break
                                md.update(chunk.array(), 0, read)
                                remaining -= read
                            }
                        }
                    }
                    md.digest().joinToString("") { "%02x".format(it) }
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}

package ebuka.vidplayer.core.data.storage

import android.net.Uri
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.model.DuplicateVideoGroup
import ebuka.vidplayer.core.model.StorageAnalysisReport
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class StorageAnalyzer(
    private val videoDao: VideoDao,
) {
    suspend fun analyze(): StorageAnalysisReport = withContext(Dispatchers.IO) {
        val allVideos = videoDao.getAll().map { it.toDomain() }
        val totalBytes = allVideos.sumOf { it.sizeBytes.coerceAtLeast(0L) }

        val broken = mutableListOf<VideoItem>()
        val validForDupes = mutableListOf<VideoItem>()

        for (video in allVideos) {
            val parsed = Uri.parse(video.uri)
            if (parsed.scheme == "file") {
                val path = parsed.path
                val f = path?.let(::File)
                if (f == null || !f.exists() || f.length() == 0L) {
                    broken += video
                    continue
                }
            } else if (video.sizeBytes == 0L && video.durationMs == 0L) {
                broken += video
                continue
            }
            validForDupes += video
        }

        val duplicateGroups = validForDupes
            .filter { it.sizeBytes >= 512L * 1024L }
            .groupBy { video ->
                val durBucket = if (video.durationMs > 0L) video.durationMs / 2_000L else -1L
                "${video.sizeBytes}_$durBucket"
            }
            .entries
            .filter { (_, group) -> group.size >= 2 }
            .map { (key, group) ->
                val sorted = group.sortedBy { it.createdAtMs }
                DuplicateVideoGroup(
                    groupKey = key,
                    sizeBytes = sorted.first().sizeBytes,
                    durationMs = sorted.first().durationMs,
                    videos = sorted,
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        val largest = validForDupes
            .filter { it.sizeBytes > 0L }
            .sortedByDescending { it.sizeBytes }
            .take(15)

        StorageAnalysisReport(
            totalVideos = allVideos.size,
            totalBytes = totalBytes,
            duplicateGroups = duplicateGroups,
            largestVideos = largest,
            brokenVideos = broken,
        )
    }
}

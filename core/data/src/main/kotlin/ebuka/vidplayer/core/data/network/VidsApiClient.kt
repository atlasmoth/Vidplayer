package ebuka.vidplayer.core.data.network

import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.VideoItem
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable

@Serializable
data class VidsHealthResponse(
    val ok: Boolean = true,
    val mediaDir: String = "",
)

@Serializable
data class VidsVideoDto(
    val id: String,
    val fileName: String,
    val title: String,
    val size: Long = 0L,
    val createdAt: Long = 0L,
    val modifiedAt: Long = 0L,
    val extension: String = "",
    val url: String = "",
    val thumbnailUrl: String = "",
)

@Serializable
data class VidsPageDto(
    val items: List<VidsVideoDto> = emptyList(),
    val total: Int = 0,
    val nextCursor: String? = null,
)

@Serializable
data class VidsProgressEntry(
    val videoId: String,
    val positionMs: Long,
    val durationMs: Long = 0L,
    val updatedAtMs: Long = 0L,
)

@Serializable
data class VidsProgressSyncPayload(
    val items: List<VidsProgressEntry> = emptyList(),
)

@Serializable
data class VidsHandoffRequest(
    val videoId: String,
    val positionMs: Long,
    val title: String = "",
)

class VidsApiClient(private val httpClient: HttpClient) {

    fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    suspend fun checkHealth(baseUrl: String): VidsHealthResponse {
        val normalized = normalizeBaseUrl(baseUrl)
        return httpClient.get("$normalized/api/health").body()
    }

    suspend fun fetchAllVideos(source: MediaSource): List<VideoItem> {
        val baseUrl = normalizeBaseUrl(source.uri)
        val collected = ArrayList<VideoItem>()
        var cursor: String? = null

        do {
            val page: VidsPageDto = httpClient.get("$baseUrl/api/videos") {
                parameter("limit", 200)
                if (cursor != null) parameter("cursor", cursor)
            }.body()

            for (dto in page.items) {
                collected += VideoItem(
                    id = "${source.id}_${dto.id}",
                    sourceId = source.id,
                    fileName = dto.fileName,
                    title = dto.title,
                    uri = resolveRelative(baseUrl, dto.url),
                    thumbnailPath = resolveRelative(baseUrl, dto.thumbnailUrl),
                    sizeBytes = dto.size,
                    durationMs = 0L,
                    createdAtMs = dto.createdAt,
                    modifiedAtMs = dto.modifiedAt,
                    extension = dto.extension.removePrefix("."),
                    mimeType = null,
                    relativePath = dto.fileName,
                )
            }
            cursor = page.nextCursor
        } while (cursor != null)

        return collected
    }

    suspend fun handoffToServer(
        baseUrl: String,
        remoteVideoId: String,
        positionMs: Long,
        title: String,
    ): Result<Unit> = runCatching {
        val normalized = normalizeBaseUrl(baseUrl)
        httpClient.post("$normalized/api/handoff") {
            contentType(ContentType.Application.Json)
            setBody(VidsHandoffRequest(videoId = remoteVideoId, positionMs = positionMs, title = title))
        }
        Unit
    }

    suspend fun syncProgressWithServer(
        baseUrl: String,
        localEntries: List<VidsProgressEntry>,
    ): Result<List<VidsProgressEntry>> = runCatching {
        val normalized = normalizeBaseUrl(baseUrl)
        val response: VidsProgressSyncPayload = httpClient.post("$normalized/api/progress/sync") {
            contentType(ContentType.Application.Json)
            setBody(VidsProgressSyncPayload(items = localEntries))
        }.body()
        response.items
    }

    private fun resolveRelative(baseUrl: String, path: String): String =
        if (path.startsWith("http://") || path.startsWith("https://")) path
        else "$baseUrl/${path.trimStart('/')}"
}

package ebuka.vidplayer.core.player

import android.content.Context
import android.net.Uri
import ebuka.vidplayer.core.model.RemoteSubtitleResult
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

class SubtitleSearchService(
    private val context: Context,
    private val httpClient: HttpClient,
    private val json: Json,
) {
    suspend fun search(
        query: String,
        languageCode: String = "eng",
    ): Result<List<RemoteSubtitleResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanQuery = query
                .replace(Regex("[._\\-]+"), " ")
                .replace(Regex("\\b(1080p|2160p|720p|4k|x264|x265|hevc|bluray|webrip|web-dl|hdr)\\b", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleanQuery.isBlank()) return@runCatching emptyList()

            val encoded = URLEncoder.encode(cleanQuery, "UTF-8").replace("+", "%20")
            val lang = languageCode.ifBlank { "eng" }.lowercase()
            val url = "https://rest.opensubtitles.org/search/query-$encoded/sublanguageid-$lang"

            val raw = httpClient.get(url) {
                header("User-Agent", "TemporaryUserAgent")
            }.bodyAsText()

            val array = json.parseToJsonElement(raw) as? JsonArray ?: return@runCatching emptyList()
            array.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val id = obj["IDSubtitleFile"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val fileName = obj["SubFileName"]?.jsonPrimitive?.contentOrNull ?: "Subtitle_$id.srt"
                val downloadUrl = obj["SubDownloadLink"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val langName = obj["LanguageName"]?.jsonPrimitive?.contentOrNull ?: lang.uppercase()
                RemoteSubtitleResult(
                    id = id,
                    fileName = fileName,
                    language = langName,
                    downloadUrl = downloadUrl,
                )
            }.take(15)
        }
    }

    suspend fun download(result: RemoteSubtitleResult): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = httpClient.get(result.downloadUrl) {
                header("User-Agent", "TemporaryUserAgent")
            }.bodyAsBytes()

            val subDir = File(context.cacheDir, "subtitles").apply { mkdirs() }
            val safeName = result.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "${result.id}.srt" }
            val outFile = File(subDir, safeName)

            val payload = if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
                GZIPInputStream(bytes.inputStream()).use { it.readBytes() }
            } else {
                bytes
            }
            outFile.writeBytes(payload)
            Uri.fromFile(outFile)
        }
    }
}

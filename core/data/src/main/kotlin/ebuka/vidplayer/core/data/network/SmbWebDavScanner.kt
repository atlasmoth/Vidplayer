package ebuka.vidplayer.core.data.network

import android.net.Uri
import android.util.Xml
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import ebuka.vidplayer.core.data.saf.SafVideoScanner
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.NetworkCredentials
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

class SmbWebDavScanner(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun scanSmb(
        source: MediaSource,
        credentials: NetworkCredentials?,
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(source.uri)
        val host = uri.host ?: error("Missing SMB host")
        val port = if (uri.port > 0) uri.port else 445
        val segments = uri.pathSegments
        val shareName = segments.firstOrNull() ?: error("Missing SMB share name")
        val basePath = segments.drop(1).joinToString("\\")

        val auth = if (credentials == null || credentials.username.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(credentials.username, credentials.password.toCharArray(), credentials.domain)
        }

        val config = SmbConfig.builder()
            .withTimeout(15, TimeUnit.SECONDS)
            .withSoTimeout(25, TimeUnit.SECONDS)
            .build()

        val results = mutableListOf<VideoItem>()
        SMBClient(config).use { client ->
            client.connect(host, port).use { connection ->
                connection.authenticate(auth).use { session ->
                    val share = session.connectShare(shareName) as? DiskShare
                        ?: error("Share '$shareName' is not a file share")
                    share.use { disk ->
                        walkSmbDirectory(
                            disk = disk,
                            sourceId = source.id,
                            host = host,
                            port = port,
                            shareName = shareName,
                            dirPath = basePath,
                            relativePrefix = "",
                            includeSubfolders = source.includeSubfolders,
                            depth = 0,
                            out = results,
                        )
                    }
                }
            }
        }
        results
    }

    private fun walkSmbDirectory(
        disk: DiskShare,
        sourceId: String,
        host: String,
        port: Int,
        shareName: String,
        dirPath: String,
        relativePrefix: String,
        includeSubfolders: Boolean,
        depth: Int,
        out: MutableList<VideoItem>,
    ) {
        if (depth > 5) return
        val entries = try {
            disk.list(dirPath)
        } catch (_: Exception) {
            return
        }

        for (info in entries) {
            val name = info.fileName ?: continue
            if (name == "." || name == ".." || name.startsWith(".")) continue
            val isDir = EnumWithValue.EnumUtils.isSet(
                info.fileAttributes,
                FileAttributes.FILE_ATTRIBUTE_DIRECTORY,
            )
            val childSmbPath = if (dirPath.isEmpty()) name else "$dirPath\\$name"
            val childRel = if (relativePrefix.isEmpty()) name else "$relativePrefix/$name"

            if (isDir) {
                if (includeSubfolders) {
                    walkSmbDirectory(
                        disk = disk,
                        sourceId = sourceId,
                        host = host,
                        port = port,
                        shareName = shareName,
                        dirPath = childSmbPath,
                        relativePrefix = childRel,
                        includeSubfolders = true,
                        depth = depth + 1,
                        out = out,
                    )
                }
                continue
            }

            if (!VideoFormats.isSupportedFileName(name)) continue
            val uriBuilder = Uri.Builder()
                .scheme("smb")
                .encodedAuthority(if (port != 445) "$host:$port" else host)
                .appendPath(shareName)
            childSmbPath.split('\\').filter { it.isNotEmpty() }.forEach { uriBuilder.appendPath(it) }
            val videoUri = uriBuilder.build().toString()
            val modMs = info.lastWriteTime?.toEpochMillis() ?: 0L
            val createdMs = info.creationTime?.toEpochMillis()?.takeIf { it > 0L } ?: modMs

            out += VideoItem(
                id = SafVideoScanner.stableVideoId(sourceId, videoUri),
                sourceId = sourceId,
                fileName = name,
                title = VideoFormats.titleFromFileName(name),
                uri = videoUri,
                sizeBytes = info.endOfFile,
                createdAtMs = createdMs,
                modifiedAtMs = modMs,
                extension = VideoFormats.extensionFromFileName(name),
                relativePath = childRel,
            )
        }
    }

    suspend fun scanWebDav(
        source: MediaSource,
        credentials: NetworkCredentials?,
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(source.uri)
        val httpScheme = if (parsed.scheme.equals("webdavs", ignoreCase = true)) "https" else "http"
        val davScheme = if (httpScheme == "https") "webdavs" else "webdav"
        val baseHttpUrl = parsed.buildUpon().scheme(httpScheme).build().toString().trimEnd('/') + "/"
        val results = mutableListOf<VideoItem>()
        walkWebDavDirectory(
            dirHttpUrl = baseHttpUrl,
            davScheme = davScheme,
            sourceId = source.id,
            credentials = credentials,
            relativePrefix = "",
            includeSubfolders = source.includeSubfolders,
            depth = 0,
            out = results,
        )
        results
    }

    private fun walkWebDavDirectory(
        dirHttpUrl: String,
        davScheme: String,
        sourceId: String,
        credentials: NetworkCredentials?,
        relativePrefix: String,
        includeSubfolders: Boolean,
        depth: Int,
        out: MutableList<VideoItem>,
    ) {
        if (depth > 4) return
        val propfindXml = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>"""
        val reqBuilder = Request.Builder()
            .url(dirHttpUrl)
            .method("PROPFIND", propfindXml.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", "1")
        if (credentials != null && credentials.username.isNotBlank()) {
            reqBuilder.header("Authorization", Credentials.basic(credentials.username, credentials.password))
        }

        val xmlBody = okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 207) {
                error("WebDAV server returned HTTP ${resp.code}")
            }
            resp.body.string()
        }

        val baseUri = Uri.parse(dirHttpUrl)
        val basePathClean = baseUri.path?.trimEnd('/').orEmpty()
        val entries = parseWebDavMultiStatus(xmlBody)

        for (entry in entries) {
            val hrefPath = Uri.parse(entry.href).path?.trimEnd('/').orEmpty()
            if (hrefPath.equals(basePathClean, ignoreCase = true) || hrefPath.isEmpty()) continue

            val rawName = hrefPath.substringAfterLast('/')
            val decodedName = try {
                URLDecoder.decode(rawName, "UTF-8")
            } catch (_: Exception) {
                rawName
            }
            if (decodedName.isBlank() || decodedName.startsWith(".")) continue

            val childHttpUrl = if (entry.href.startsWith("http://") || entry.href.startsWith("https://")) {
                entry.href
            } else {
                val origin = "${baseUri.scheme}://${baseUri.encodedAuthority}"
                "$origin${if (entry.href.startsWith('/')) entry.href else "/${entry.href}"}"
            }
            val childRel = if (relativePrefix.isEmpty()) decodedName else "$relativePrefix/$decodedName"

            if (entry.isDirectory) {
                if (includeSubfolders) {
                    walkWebDavDirectory(
                        dirHttpUrl = childHttpUrl.trimEnd('/') + "/",
                        davScheme = davScheme,
                        sourceId = sourceId,
                        credentials = credentials,
                        relativePrefix = childRel,
                        includeSubfolders = true,
                        depth = depth + 1,
                        out = out,
                    )
                }
                continue
            }

            if (!VideoFormats.isSupportedFileName(decodedName)) continue
            val davUri = Uri.parse(childHttpUrl).buildUpon().scheme(davScheme).build().toString()
            out += VideoItem(
                id = SafVideoScanner.stableVideoId(sourceId, davUri),
                sourceId = sourceId,
                fileName = decodedName,
                title = VideoFormats.titleFromFileName(decodedName),
                uri = davUri,
                sizeBytes = entry.contentLength,
                createdAtMs = System.currentTimeMillis(),
                modifiedAtMs = System.currentTimeMillis(),
                extension = VideoFormats.extensionFromFileName(decodedName),
                relativePath = childRel,
            )
        }
    }

    private data class DavEntry(
        val href: String,
        val isDirectory: Boolean,
        val contentLength: Long,
    )

    private fun parseWebDavMultiStatus(xml: String): List<DavEntry> {
        val entries = mutableListOf<DavEntry>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(StringReader(xml))

            var inResponse = false
            var currentHref = ""
            var isCollection = false
            var contentLen = 0L
            var currentTag = ""

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name.lowercase()
                        currentTag = name
                        if (name == "response") {
                            inResponse = true
                            currentHref = ""
                            isCollection = false
                            contentLen = 0L
                        } else if (inResponse && name == "collection") {
                            isCollection = true
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inResponse) {
                            val txt = parser.text?.trim().orEmpty()
                            if (txt.isNotEmpty()) {
                                when (currentTag) {
                                    "href" -> currentHref = txt
                                    "getcontentlength" -> contentLen = txt.toLongOrNull() ?: 0L
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("response", ignoreCase = true) && inResponse) {
                            if (currentHref.isNotBlank()) {
                                entries += DavEntry(currentHref, isCollection, contentLen)
                            }
                            inResponse = false
                        }
                        currentTag = ""
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return entries
    }
}

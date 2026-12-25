package ebuka.vidplayer.core.data.network

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import ebuka.vidplayer.core.data.local.db.MediaSourceDao
import ebuka.vidplayer.core.data.local.db.PlaybackProgressDao
import ebuka.vidplayer.core.data.local.db.PlaybackProgressEntity
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.thumbnails.ThumbnailGenerator
import ebuka.vidplayer.core.model.LinkHandoffRequestDto
import ebuka.vidplayer.core.model.LinkHealthDto
import ebuka.vidplayer.core.model.LinkInfoDto
import ebuka.vidplayer.core.model.LinkPairRequestDto
import ebuka.vidplayer.core.model.LinkPairResponseDto
import ebuka.vidplayer.core.model.LinkProgressEntryDto
import ebuka.vidplayer.core.model.LinkProgressSyncDto
import ebuka.vidplayer.core.model.LinkRemoteCommandDto
import ebuka.vidplayer.core.model.LinkRemotePlaybackStateDto
import ebuka.vidplayer.core.model.LinkSearchHitDto
import ebuka.vidplayer.core.model.LinkSearchResponseDto
import ebuka.vidplayer.core.model.LinkSearchTextRequestDto
import ebuka.vidplayer.core.model.LinkVideoDto
import ebuka.vidplayer.core.model.LinkVideoListDto
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VidplayerLinkHostState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class VidplayerLinkHostServer(
    private val context: Context,
    private val sourceDao: MediaSourceDao,
    private val videoDao: VideoDao,
    private val progressDao: PlaybackProgressDao,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val linkBridge: VidplayerLinkBridge,
    private val json: Json,
) {
    interface SearchDelegate {
        suspend fun getAiStats(): Pair<Boolean, Int>
        suspend fun searchText(query: String, limit: Int, excludedSourceIds: Set<String>): List<LinkSearchHitDto>
        suspend fun searchImage(jpegBytes: ByteArray, excludedSourceIds: Set<String>): List<LinkSearchHitDto>
        suspend fun searchSimilar(videoId: String, excludedSourceIds: Set<String>): List<LinkSearchHitDto>
        suspend fun searchInVideo(videoId: String, query: String): List<LinkSearchHitDto>
    }

    @Serializable
    private data class PersistedHostConfig(
        val deviceId: String,
        val pairingPin: String,
        val validTokens: List<String> = emptyList(),
        val includeLockedVault: Boolean = false,
    )

    private val configFile: File
        get() = File(context.filesDir, "vidplayer_link_host.json")

    private var config: PersistedHostConfig = loadOrCreateConfig()
    private var searchDelegate: SearchDelegate? = null

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var pool: ExecutorService? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    private val deviceDisplayName: String =
        Build.MODEL?.takeIf { it.isNotBlank() }?.let { "Android ($it)" } ?: "Android Tablet"

    private val _state = MutableStateFlow(
        VidplayerLinkHostState(
            isRunning = false,
            deviceId = config.deviceId,
            deviceName = deviceDisplayName,
            port = DEFAULT_PORT,
            pairingPin = config.pairingPin,
            includeLockedVault = config.includeLockedVault,
        ),
    )
    val state: StateFlow<VidplayerLinkHostState> = _state.asStateFlow()

    fun setSearchDelegate(delegate: SearchDelegate) {
        searchDelegate = delegate
    }

    @Synchronized
    fun setIncludeLockedVault(include: Boolean) {
        config = config.copy(includeLockedVault = include)
        persistConfig()
        _state.update { it.copy(includeLockedVault = include) }
    }

    @Synchronized
    fun regeneratePin() {
        val next = generatePin()
        config = config.copy(pairingPin = next)
        persistConfig()
        _state.update { it.copy(pairingPin = next) }
    }

    @Synchronized
    fun revokeAllTokens() {
        val next = generatePin()
        config = config.copy(validTokens = emptyList(), pairingPin = next)
        persistConfig()
        _state.update { it.copy(pairingPin = next) }
    }

    fun streamUrlForLocalVideo(videoId: String): String? {
        val cur = _state.value
        val base = cur.primaryUrl ?: return null
        if (!cur.isRunning) return null
        val token = synchronized(this) { config.validTokens.lastOrNull() ?: issueTokenLocked() }
        val encId = URLEncoder.encode(videoId, "UTF-8")
        val encToken = URLEncoder.encode(token, "UTF-8")
        return "$base/api/v1/stream/$encId?token=$encToken"
    }

    @Synchronized
    fun start() {
        if (running.get()) return
        val ips = detectInterfaceIps()
        if (ips.first == null && ips.second == null) {
            _state.update {
                it.copy(
                    isRunning = false,
                    errorMessage = "Connect to Wi-Fi or Tailscale to start Vidplayer Link Host",
                )
            }
            return
        }

        val socket = try {
            ServerSocket(DEFAULT_PORT)
        } catch (_: Exception) {
            try {
                ServerSocket(0)
            } catch (e: Exception) {
                _state.update { it.copy(isRunning = false, errorMessage = e.message) }
                return
            }
        }

        serverSocket = socket
        running.set(true)
        val executor = Executors.newCachedThreadPool()
        pool = executor

        acceptThread = Thread({
            while (running.get() && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                executor.execute { handleClient(client) }
            }
        }, "VidplayerLinkHost").apply {
            isDaemon = true
            start()
        }

        val port = socket.localPort
        registerNsdService(port)

        _state.update {
            it.copy(
                isRunning = true,
                port = port,
                lanUrl = ips.first?.let { ip -> "http://$ip:$port" },
                tailscaleUrl = ips.second?.let { ip -> "http://$ip:$port" },
                errorMessage = null,
            )
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        unregisterNsdService()
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        pool?.shutdownNow()
        pool = null
        _state.update {
            it.copy(
                isRunning = false,
                lanUrl = null,
                tailscaleUrl = null,
                errorMessage = null,
            )
        }
    }

    private fun registerNsdService(port: Int) {
        val manager = runCatching { context.getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull() ?: return
        nsdManager = manager
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = deviceDisplayName
            serviceType = VidplayerLinkClient.SERVICE_TYPE
            setPort(port)
            setAttribute("platform", "android")
            setAttribute("deviceId", config.deviceId)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun unregisterNsdService() {
        val listener = registrationListener
        registrationListener = null
        if (listener != null) {
            runCatching { nsdManager?.unregisterService(listener) }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 30_000
                val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
                val out = client.getOutputStream()

                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val rawTarget = parts[1]
                val path = rawTarget.substringBefore('?')
                val query = rawTarget.substringAfter('?', "")

                val headers = HashMap<String, String>()
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                    }
                }
                val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 12 * 1024 * 1024) ?: 0
                val body = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)

                val queryParams = parseQueryParams(query)

                // 1. Public routes: health & pair
                if (method == "GET" && path == "/api/v1/health") {
                    val dto = LinkHealthDto(
                        ok = true,
                        deviceId = config.deviceId,
                        deviceName = deviceDisplayName,
                        platform = "android",
                    )
                    writeJson(out, "200 OK", json.encodeToString(dto))
                    return
                }

                if (method == "POST" && path == "/api/v1/pair") {
                    val req = runCatching {
                        json.decodeFromString<LinkPairRequestDto>(body.toString(Charsets.UTF_8))
                    }.getOrNull()
                    if (req == null || req.pin.trim() != config.pairingPin) {
                        writeJson(out, "401 Unauthorized", """{"error":"Invalid PIN"}""")
                        return
                    }
                    val token = synchronized(this) { issueTokenLocked() }
                    val resp = LinkPairResponseDto(
                        token = token,
                        deviceId = config.deviceId,
                        deviceName = deviceDisplayName,
                        platform = "android",
                    )
                    writeJson(out, "200 OK", json.encodeToString(resp))
                    return
                }

                // 2. Auth check via Bearer header or ?token=
                val token = headers["authorization"]
                    ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                    ?.substring(7)
                    ?.trim()
                    ?: queryParams["token"]

                val authorized = synchronized(this) {
                    !token.isNullOrBlank() && token in config.validTokens
                }
                if (!authorized) {
                    writeJson(out, "401 Unauthorized", """{"error":"Unauthorized"}""")
                    return
                }

                // 3. Authenticated routes
                when {
                    method == "GET" && path == "/api/v1/info" -> {
                        val videos = runBlocking { exposedLocalVideos() }
                        val (aiReady, indexed) = runBlocking { searchDelegate?.getAiStats() ?: (false to 0) }
                        val info = LinkInfoDto(
                            deviceId = config.deviceId,
                            deviceName = deviceDisplayName,
                            platform = "android",
                            videoCount = videos.size,
                            aiSearchReady = aiReady,
                            indexedVideos = indexed,
                        )
                        writeJson(out, "200 OK", json.encodeToString(info))
                    }

                    method == "GET" && path == "/api/v1/videos" -> {
                        val videos = runBlocking { exposedLocalVideos() }
                        val dtos = videos.map { v ->
                            val enc = URLEncoder.encode(v.id, "UTF-8")
                            LinkVideoDto(
                                id = v.id,
                                sourceId = v.sourceId,
                                fileName = v.fileName,
                                title = v.title,
                                sizeBytes = v.sizeBytes,
                                durationMs = v.durationMs,
                                createdAtMs = v.createdAtMs,
                                modifiedAtMs = v.modifiedAtMs,
                                fileExtension = v.extension,
                                relativePath = v.relativePath,
                                isFavorite = v.isFavorite,
                                streamPath = "/api/v1/stream/$enc",
                                thumbnailPath = "/api/v1/thumb/$enc",
                                subtitlePath = "/api/v1/subtitles/$enc",
                            )
                        }
                        writeJson(out, "200 OK", json.encodeToString(LinkVideoListDto(items = dtos)))
                    }

                    (method == "GET" || method == "HEAD") && path.startsWith("/api/v1/stream/") -> {
                        val rawId = path.removePrefix("/api/v1/stream/")
                        val videoId = runCatching { URLDecoder.decode(rawId, "UTF-8") }.getOrDefault(rawId)
                        serveVideoStream(out, videoId, headers["range"], method == "HEAD")
                    }

                    method == "GET" && path.startsWith("/api/v1/thumb/") -> {
                        val rawId = path.removePrefix("/api/v1/thumb/")
                        val videoId = runCatching { URLDecoder.decode(rawId, "UTF-8") }.getOrDefault(rawId)
                        serveThumbnail(out, videoId)
                    }

                    method == "GET" && path.startsWith("/api/v1/subtitles/") -> {
                        val rawId = path.removePrefix("/api/v1/subtitles/")
                        val videoId = runCatching { URLDecoder.decode(rawId, "UTF-8") }.getOrDefault(rawId)
                        serveSubtitle(out, videoId)
                    }

                    method == "POST" && path == "/api/v1/search/text" -> {
                        val req = runCatching {
                            json.decodeFromString<LinkSearchTextRequestDto>(body.toString(Charsets.UTF_8))
                        }.getOrDefault(LinkSearchTextRequestDto(query = ""))
                        val hits = runBlocking {
                            val excluded = excludedSourceIds()
                            val aiHits = searchDelegate?.searchText(req.query, req.limit, excluded).orEmpty()
                            val qLower = req.query.trim().lowercase()
                            if (qLower.isEmpty()) {
                                aiHits
                            } else {
                                val existing = aiHits.mapTo(HashSet()) { it.videoId }
                                val merged = aiHits.toMutableList()
                                for (v in exposedLocalVideos()) {
                                    if (v.id !in existing && (v.title.lowercase().contains(qLower) || v.fileName.lowercase().contains(qLower))) {
                                        merged += LinkSearchHitDto(videoId = v.id, score = 0.72f, matchedTimestampMs = 0L, kind = "title")
                                        if (merged.size >= req.limit) break
                                    }
                                }
                                merged.take(req.limit)
                            }
                        }
                        writeJson(out, "200 OK", json.encodeToString(LinkSearchResponseDto(hits = hits)))
                    }

                    method == "POST" && path == "/api/v1/search/image" -> {
                        val hits = runBlocking {
                            searchDelegate?.searchImage(body, excludedSourceIds()).orEmpty()
                        }
                        writeJson(out, "200 OK", json.encodeToString(LinkSearchResponseDto(hits = hits)))
                    }

                    method == "POST" && path.startsWith("/api/v1/search/similar/") -> {
                        val rawId = path.removePrefix("/api/v1/search/similar/")
                        val videoId = runCatching { URLDecoder.decode(rawId, "UTF-8") }.getOrDefault(rawId)
                        val hits = runBlocking {
                            searchDelegate?.searchSimilar(videoId, excludedSourceIds()).orEmpty()
                        }
                        writeJson(out, "200 OK", json.encodeToString(LinkSearchResponseDto(hits = hits)))
                    }

                    method == "POST" && path.startsWith("/api/v1/search/in-video/") -> {
                        val rawId = path.removePrefix("/api/v1/search/in-video/")
                        val videoId = runCatching { URLDecoder.decode(rawId, "UTF-8") }.getOrDefault(rawId)
                        val req = runCatching {
                            json.decodeFromString<LinkSearchTextRequestDto>(body.toString(Charsets.UTF_8))
                        }.getOrDefault(LinkSearchTextRequestDto(query = ""))
                        val hits = runBlocking {
                            searchDelegate?.searchInVideo(videoId, req.query).orEmpty()
                        }
                        writeJson(out, "200 OK", json.encodeToString(LinkSearchResponseDto(hits = hits)))
                    }

                    method == "POST" && path == "/api/v1/progress/sync" -> {
                        val incoming = runCatching {
                            json.decodeFromString<LinkProgressSyncDto>(body.toString(Charsets.UTF_8)).items
                        }.getOrDefault(emptyList())
                        val merged = runBlocking { mergeProgress(incoming) }
                        writeJson(out, "200 OK", json.encodeToString(LinkProgressSyncDto(items = merged)))
                    }

                    method == "POST" && path == "/api/v1/handoff" -> {
                        val req = runCatching {
                            json.decodeFromString<LinkHandoffRequestDto>(body.toString(Charsets.UTF_8))
                        }.getOrNull()
                        if (req == null) {
                            writeJson(out, "400 Bad Request", """{"error":"Invalid handoff"}""")
                        } else {
                            val ok = linkBridge.dispatchHandoff(req)
                            writeJson(out, "200 OK", """{"ok":$ok}""")
                        }
                    }

                    method == "GET" && path == "/api/v1/remote/state" -> {
                        val st = linkBridge.getRemotePlaybackState()
                        writeJson(out, "200 OK", json.encodeToString(st))
                    }

                    method == "POST" && path == "/api/v1/remote/command" -> {
                        val cmd = runCatching {
                            json.decodeFromString<LinkRemoteCommandDto>(body.toString(Charsets.UTF_8))
                        }.getOrNull()
                        if (cmd == null) {
                            writeJson(out, "400 Bad Request", """{"error":"Invalid command"}""")
                        } else {
                            val st = linkBridge.handleRemoteCommand(cmd)
                            writeJson(out, "200 OK", json.encodeToString(st))
                        }
                    }

                    else -> writeJson(out, "404 Not Found", """{"error":"Not found"}""")
                }
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun excludedSourceIds(): Set<String> {
        val includeLocked = synchronized(this) { config.includeLockedVault }
        return sourceDao.getAll()
            .filter { it.type == MediaSourceType.VIDS_SERVER.name || (!includeLocked && it.isLocked) }
            .mapTo(HashSet()) { it.id }
    }

    private suspend fun exposedLocalVideos(): List<VideoItem> {
        val excluded = excludedSourceIds()
        return videoDao.getAll()
            .filter { it.sourceId !in excluded }
            .map { it.toDomain() }
    }

    private suspend fun mergeProgress(incoming: List<LinkProgressEntryDto>): List<LinkProgressEntryDto> {
        val existing = progressDao.getAll().associateBy { it.videoId }.toMutableMap()
        val toUpsert = ArrayList<PlaybackProgressEntity>()
        for (entry in incoming) {
            val cur = existing[entry.videoId]
            if (cur == null || entry.updatedAtMs > cur.updatedAtMs) {
                val entity = PlaybackProgressEntity(
                    videoId = entry.videoId,
                    positionMs = entry.positionMs,
                    durationMs = entry.durationMs.coerceAtLeast(0L),
                    updatedAtMs = entry.updatedAtMs,
                )
                toUpsert += entity
                existing[entry.videoId] = entity
            }
        }
        if (toUpsert.isNotEmpty()) {
            progressDao.upsertAll(toUpsert)
        }
        return existing.values.map {
            LinkProgressEntryDto(
                videoId = it.videoId,
                positionMs = it.positionMs,
                durationMs = it.durationMs,
                updatedAtMs = it.updatedAtMs,
            )
        }
    }

    private fun serveThumbnail(out: OutputStream, videoId: String) {
        val video = runBlocking { exposedLocalVideos().firstOrNull { it.id == videoId } }
        if (video == null) {
            writeBytes(out, "404 Not Found", "text/plain", "Not found".toByteArray())
            return
        }
        var thumbPath = video.thumbnailPath
        if (thumbPath.isNullOrBlank() || !File(thumbPath).exists()) {
            val gen = runBlocking { thumbnailGenerator.generateIfNeeded(video) }
            thumbPath = gen.thumbnailPath
        }
        val file = thumbPath?.let { File(it) }
        if (file == null || !file.exists()) {
            writeBytes(out, "404 Not Found", "text/plain", "No thumbnail".toByteArray())
            return
        }
        writeBytes(out, "200 OK", "image/jpeg", file.readBytes())
    }

    private fun serveSubtitle(out: OutputStream, videoId: String) {
        val video = runBlocking { exposedLocalVideos().firstOrNull { it.id == videoId } }
        val uri = video?.uri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (uri?.scheme != "file" || uri.path.isNullOrBlank()) {
            writeBytes(out, "404 Not Found", "text/plain", "No subtitle".toByteArray())
            return
        }
        val vidFile = File(uri.path!!)
        val stem = vidFile.nameWithoutExtension
        val parent = vidFile.parentFile
        for (ext in listOf("srt", "vtt", "ass")) {
            val sub = File(parent, "$stem.$ext")
            if (sub.exists() && sub.isFile) {
                val mime = if (ext == "vtt") "text/vtt; charset=utf-8" else "text/plain; charset=utf-8"
                writeBytes(out, "200 OK", mime, sub.readBytes())
                return
            }
        }
        writeBytes(out, "404 Not Found", "text/plain", "No subtitle".toByteArray())
    }

    private fun serveVideoStream(out: OutputStream, videoId: String, rangeHeader: String?, headOnly: Boolean) {
        val video = runBlocking { exposedLocalVideos().firstOrNull { it.id == videoId } }
        if (video == null) {
            writeBytes(out, "404 Not Found", "text/plain", "Not found".toByteArray())
            return
        }
        val uri = Uri.parse(video.uri)
        val mime = mimeTypeFor(video.extension)

        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val file = File(uri.path!!)
            if (!file.exists()) {
                writeBytes(out, "404 Not Found", "text/plain", "Missing file".toByteArray())
                return
            }
            streamSeekable(out, file.length(), mime, rangeHeader, headOnly) { start ->
                FileInputStream(file).also { fis ->
                    if (start > 0L) fis.channel.position(start)
                }
            }
        } else {
            val afd = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
            if (afd == null) {
                writeBytes(out, "404 Not Found", "text/plain", "Unavailable".toByteArray())
                return
            }
            afd.use { descriptor ->
                val totalLen = descriptor.length.takeIf { it > 0L } ?: video.sizeBytes.coerceAtLeast(1L)
                streamSeekable(out, totalLen, mime, rangeHeader, headOnly) { start ->
                    descriptor.createInputStream().also { fis ->
                        if (start > 0L) {
                            var skipped = 0L
                            while (skipped < start) {
                                val s = fis.skip(start - skipped)
                                if (s <= 0L) break
                                skipped += s
                            }
                        }
                    }
                }
            }
        }
    }

    private fun streamSeekable(
        out: OutputStream,
        totalLength: Long,
        mime: String,
        rangeHeader: String?,
        headOnly: Boolean,
        openAt: (Long) -> InputStream,
    ) {
        var start = 0L
        var end = (totalLength - 1L).coerceAtLeast(0L)
        var partial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
            val spec = rangeHeader.substring(6).substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val sStr = spec.substring(0, dash).trim()
                val eStr = spec.substring(dash + 1).trim()
                if (sStr.isNotEmpty()) {
                    start = sStr.toLongOrNull()?.coerceIn(0L, totalLength - 1L) ?: 0L
                    if (eStr.isNotEmpty()) {
                        end = eStr.toLongOrNull()?.coerceIn(start, totalLength - 1L) ?: (totalLength - 1L)
                    }
                    partial = true
                } else if (eStr.isNotEmpty()) {
                    val suffix = eStr.toLongOrNull() ?: 0L
                    start = (totalLength - suffix).coerceAtLeast(0L)
                    partial = true
                }
            }
        }

        val length = (end - start + 1L).coerceAtLeast(0L)
        val headers = buildString {
            append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $length\r\n")
            if (partial) {
                append("Content-Range: bytes $start-$end/$totalLength\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        if (headOnly) {
            out.flush()
            return
        }

        openAt(start).use { stream ->
            val buf = ByteArray(128 * 1024)
            var remaining = length
            while (remaining > 0L) {
                val read = stream.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
            out.flush()
        }
    }

    private fun writeJson(out: OutputStream, status: String, body: String) {
        writeBytes(out, status, "application/json; charset=utf-8", body.toByteArray(Charsets.UTF_8))
    }

    private fun writeBytes(out: OutputStream, status: String, contentType: String, body: ByteArray) {
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private fun readAsciiLine(input: InputStream): String? {
        val out = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString("UTF-8")
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == count) buf else buf.copyOf(offset)
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        val map = HashMap<String, String>()
        for (part in query.split('&')) {
            val eq = part.indexOf('=')
            if (eq > 0) {
                val k = part.substring(0, eq)
                val v = runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrDefault("")
                map[k] = v
            }
        }
        return map
    }

    private fun issueTokenLocked(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        val tokens = (config.validTokens + token).takeLast(12)
        config = config.copy(validTokens = tokens)
        persistConfig()
        return token
    }

    private fun loadOrCreateConfig(): PersistedHostConfig {
        val existing = runCatching {
            if (configFile.exists()) json.decodeFromString<PersistedHostConfig>(configFile.readText()) else null
        }.getOrNull()
        if (existing != null) return existing
        val created = PersistedHostConfig(
            deviceId = UUID.randomUUID().toString().replace("-", "").take(12).lowercase(),
            pairingPin = generatePin(),
        )
        runCatching { configFile.writeText(json.encodeToString(created)) }
        return created
    }

    private fun persistConfig() {
        runCatching { configFile.writeText(json.encodeToString(config)) }
    }

    private fun generatePin(): String = (100_000 + SecureRandom().nextInt(900_000)).toString()

    private fun detectInterfaceIps(): Pair<String?, String?> {
        var lan: String? = null
        var tailscale: String? = null
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null to null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("100.")) {
                            if (tailscale == null) tailscale = ip
                        } else if (!ip.startsWith("169.254.") && lan == null) {
                            lan = ip
                        }
                    }
                }
            }
        }
        return lan to tailscale
    }

    private fun mimeTypeFor(ext: String): String = when (ext.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "ts", "m2ts" -> "video/mp2t"
        else -> "application/octet-stream"
    }

    companion object {
        const val DEFAULT_PORT = 48921
    }
}

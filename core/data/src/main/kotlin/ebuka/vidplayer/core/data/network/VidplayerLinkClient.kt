package ebuka.vidplayer.core.data.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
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
import ebuka.vidplayer.core.model.LinkVideoListDto
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VidplayerLinkDiscoveredDevice
import ebuka.vidplayer.core.model.VidplayerLinkPeer
import ebuka.vidplayer.core.model.VisualSearchHit
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URLEncoder

class VidplayerLinkClient(
    private val context: Context,
    private val httpClient: HttpClient,
    private val json: Json,
) {
    private val peersFile: File
        get() = File(context.filesDir, "vidplayer_link_peers.json")

    private val _pairedPeers = MutableStateFlow(loadPeersFromDisk())
    val pairedPeers: StateFlow<List<VidplayerLinkPeer>> = _pairedPeers.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<VidplayerLinkDiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<VidplayerLinkDiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun peerForSource(sourceId: String?): VidplayerLinkPeer? {
        if (sourceId.isNullOrBlank()) return null
        return _pairedPeers.value.firstOrNull { it.id == sourceId }
    }

    fun remoteVideoId(localVideoId: String, sourceId: String): String {
        val prefix = "${sourceId}_"
        return if (localVideoId.startsWith(prefix)) localVideoId.removePrefix(prefix) else localVideoId
    }

    fun normalizeBaseUrl(rawUrl: String): String {
        var trimmed = rawUrl.trim().trimEnd('/')
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed = "http://$trimmed"
        }
        val afterScheme = trimmed.substringAfter("://")
        if (trimmed.startsWith("http://", ignoreCase = true) && !afterScheme.substringBefore('/').contains(':')) {
            trimmed = "$trimmed:${VidplayerLinkHostServer.DEFAULT_PORT}"
        }
        return trimmed
    }

    @Suppress("DEPRECATION")
    fun startDiscovery() {
        stopDiscovery()
        val manager = runCatching { context.getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull() ?: return
        nsdManager = manager
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isDiscovering.value = true
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_vidplayer")) return
                runCatching {
                    manager.resolveService(
                        service,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                val host = resolved.host?.hostAddress ?: return
                                val port = resolved.port
                                if (port <= 0 || host.startsWith("127.")) return
                                val platform = resolved.attributes["platform"]
                                    ?.let { runCatching { String(it, Charsets.UTF_8) }.getOrNull() }
                                    ?: "unknown"
                                val device = VidplayerLinkDiscoveredDevice(
                                    id = "$host:$port",
                                    name = resolved.serviceName,
                                    host = host,
                                    port = port,
                                    platform = platform,
                                )
                                _discoveredDevices.update { current ->
                                    (current.filterNot { it.id == device.id || (it.host == host && it.port == port) } + device)
                                        .sortedBy { it.name.lowercase() }
                                }
                            }
                        },
                    )
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _discoveredDevices.update { list -> list.filterNot { it.name == service.serviceName } }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isDiscovering.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stopDiscovery() {
        val listener = discoveryListener
        discoveryListener = null
        if (listener != null) {
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        _isDiscovering.value = false
    }

    suspend fun fetchHealth(rawUrl: String): Result<LinkHealthDto> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(rawUrl)
            httpClient.get("$base/api/v1/health").body()
        }
    }

    suspend fun pair(rawUrl: String, pin: String): Result<VidplayerLinkPeer> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(rawUrl)
            val clientName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
            val response: HttpResponse = httpClient.post("$base/api/v1/pair") {
                contentType(ContentType.Application.Json)
                setBody(LinkPairRequestDto(pin = pin.trim(), clientName = clientName))
            }
            if (response.status.value == 401) {
                throw IllegalArgumentException("Incorrect 6-digit pairing PIN")
            }
            if (!response.status.isSuccess()) {
                throw IllegalStateException("Pairing failed (HTTP ${response.status.value})")
            }
            val parsed: LinkPairResponseDto = response.body()
            val peer = VidplayerLinkPeer(
                id = VidplayerLinkPeer.sourceIdForDevice(parsed.deviceId),
                deviceId = parsed.deviceId,
                name = parsed.deviceName,
                platform = parsed.platform,
                baseUrl = base,
                token = parsed.token,
                lastConnectedAtMs = System.currentTimeMillis(),
            )
            upsertPeer(peer)
            peer
        }
    }

    fun upsertPeer(peer: VidplayerLinkPeer) {
        _pairedPeers.update { current ->
            val updated = listOf(peer) + current.filterNot { it.id == peer.id || it.deviceId == peer.deviceId }
            persistPeers(updated)
            updated
        }
    }

    fun removePeer(sourceId: String) {
        _pairedPeers.update { current ->
            val updated = current.filterNot { it.id == sourceId }
            persistPeers(updated)
            updated
        }
    }

    suspend fun fetchInfo(peer: VidplayerLinkPeer): Result<LinkInfoDto> = withContext(Dispatchers.IO) {
        runCatching {
            val base = peer.baseUrl.trimEnd('/')
            httpClient.get("$base/api/v1/info") {
                header(HttpHeaders.Authorization, "Bearer ${peer.token}")
            }.body()
        }
    }

    suspend fun fetchVideos(peer: VidplayerLinkPeer): List<VideoItem> = withContext(Dispatchers.IO) {
        val base = peer.baseUrl.trimEnd('/')
        val encodedToken = URLEncoder.encode(peer.token, "UTF-8")
        val response: LinkVideoListDto = httpClient.get("$base/api/v1/videos") {
            header(HttpHeaders.Authorization, "Bearer ${peer.token}")
        }.body()

        response.items.map { dto ->
            val streamUri = resolveWithToken(base, dto.streamPath, encodedToken)
            val thumbUri = resolveWithToken(base, dto.thumbnailPath, encodedToken)
            VideoItem(
                id = "${peer.id}_${dto.id}",
                sourceId = peer.id,
                fileName = dto.fileName,
                title = dto.title,
                uri = streamUri,
                thumbnailPath = thumbUri,
                sizeBytes = dto.sizeBytes,
                durationMs = dto.durationMs,
                createdAtMs = dto.createdAtMs,
                modifiedAtMs = dto.modifiedAtMs,
                extension = dto.fileExtension.removePrefix("."),
                mimeType = null,
                relativePath = dto.relativePath,
                isFavorite = dto.isFavorite,
            )
        }
    }

    suspend fun searchText(peer: VidplayerLinkPeer, query: String, limit: Int = 60): List<VisualSearchHit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = peer.baseUrl.trimEnd('/')
                val resp: LinkSearchResponseDto = httpClient.post("$base/api/v1/search/text") {
                    header(HttpHeaders.Authorization, "Bearer ${peer.token}")
                    contentType(ContentType.Application.Json)
                    setBody(LinkSearchTextRequestDto(query = query, limit = limit))
                }.body()
                mapHits(resp.hits, peer.id)
            }.getOrDefault(emptyList())
        }

    suspend fun searchImage(peer: VidplayerLinkPeer, jpegBytes: ByteArray): List<VisualSearchHit> =
        withContext(Dispatchers.IO) {
            if (jpegBytes.isEmpty()) return@withContext emptyList()
            runCatching {
                val base = peer.baseUrl.trimEnd('/')
                val resp: LinkSearchResponseDto = httpClient.post("$base/api/v1/search/image") {
                    header(HttpHeaders.Authorization, "Bearer ${peer.token}")
                    contentType(ContentType.Image.JPEG)
                    setBody(jpegBytes)
                }.body()
                mapHits(resp.hits, peer.id)
            }.getOrDefault(emptyList())
        }

    suspend fun searchSimilar(peer: VidplayerLinkPeer, localVideoId: String): List<VisualSearchHit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = peer.baseUrl.trimEnd('/')
                val remoteId = URLEncoder.encode(remoteVideoId(localVideoId, peer.id), "UTF-8")
                val resp: LinkSearchResponseDto = httpClient.post("$base/api/v1/search/similar/$remoteId") {
                    header(HttpHeaders.Authorization, "Bearer ${peer.token}")
                }.body()
                mapHits(resp.hits, peer.id)
            }.getOrDefault(emptyList())
        }

    suspend fun searchInVideo(peer: VidplayerLinkPeer, localVideoId: String, query: String): List<VisualSearchHit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = peer.baseUrl.trimEnd('/')
                val remoteId = URLEncoder.encode(remoteVideoId(localVideoId, peer.id), "UTF-8")
                val resp: LinkSearchResponseDto = httpClient.post("$base/api/v1/search/in-video/$remoteId") {
                    header(HttpHeaders.Authorization, "Bearer ${peer.token}")
                    contentType(ContentType.Application.Json)
                    setBody(LinkSearchTextRequestDto(query = query, limit = 20))
                }.body()
                mapHits(resp.hits, peer.id)
            }.getOrDefault(emptyList())
        }

    suspend fun syncProgress(peer: VidplayerLinkPeer, localEntries: List<LinkProgressEntryDto>): List<LinkProgressEntryDto> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = peer.baseUrl.trimEnd('/')
                val resp: LinkProgressSyncDto = httpClient.post("$base/api/v1/progress/sync") {
                    header(HttpHeaders.Authorization, "Bearer ${peer.token}")
                    contentType(ContentType.Application.Json)
                    setBody(LinkProgressSyncDto(items = localEntries))
                }.body()
                resp.items
            }.getOrDefault(emptyList())
        }

    suspend fun sendHandoff(peer: VidplayerLinkPeer, request: LinkHandoffRequestDto): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = peer.baseUrl.trimEnd('/')
                val resp: HttpResponse = httpClient.post("$base/api/v1/handoff") {
                    header(HttpHeaders.Authorization, "Bearer ${peer.token}")
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
                resp.status.isSuccess()
            }.getOrDefault(false)
        }

    suspend fun fetchRemoteState(peer: VidplayerLinkPeer): LinkRemotePlaybackStateDto? =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = peer.baseUrl.trimEnd('/')
                httpClient.get("$base/api/v1/remote/state") {
                    header(HttpHeaders.Authorization, "Bearer ${peer.token}")
                }.body<LinkRemotePlaybackStateDto>()
            }.getOrNull()
        }

    suspend fun sendRemoteCommand(
        peer: VidplayerLinkPeer,
        action: String,
        value: Double? = null,
    ): LinkRemotePlaybackStateDto? = withContext(Dispatchers.IO) {
        runCatching {
            val base = peer.baseUrl.trimEnd('/')
            httpClient.post("$base/api/v1/remote/command") {
                header(HttpHeaders.Authorization, "Bearer ${peer.token}")
                contentType(ContentType.Application.Json)
                setBody(LinkRemoteCommandDto(action = action, value = value))
            }.body<LinkRemotePlaybackStateDto>()
        }.getOrNull()
    }

    private fun mapHits(dtos: List<LinkSearchHitDto>, sourceId: String): List<VisualSearchHit> =
        dtos.map { dto ->
            VisualSearchHit(
                videoId = "${sourceId}_${dto.videoId}",
                score = dto.score,
                matchedTimestampMs = dto.matchedTimestampMs,
                isVisualMatch = dto.kind.lowercase() != "title",
            )
        }

    private fun resolveWithToken(base: String, path: String, encodedToken: String): String {
        val full = if (path.startsWith("http://") || path.startsWith("https://")) {
            path
        } else {
            "$base/${path.trimStart('/')}"
        }
        val sep = if (full.contains('?')) "&" else "?"
        return "$full${sep}token=$encodedToken"
    }

    private fun loadPeersFromDisk(): List<VidplayerLinkPeer> {
        return runCatching {
            if (!peersFile.exists()) return emptyList()
            json.decodeFromString<List<VidplayerLinkPeer>>(peersFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun persistPeers(peers: List<VidplayerLinkPeer>) {
        runCatching {
            peersFile.writeText(json.encodeToString(peers))
        }
    }

    companion object {
        const val SERVICE_TYPE = "_vidplayer._tcp."
    }
}

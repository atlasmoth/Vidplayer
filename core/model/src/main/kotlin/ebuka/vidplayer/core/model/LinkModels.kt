package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
data class VidplayerLinkPeer(
    val id: String,
    val deviceId: String,
    val name: String,
    val platform: String, // "macos" or "android"
    val baseUrl: String,
    val token: String,
    val lastConnectedAtMs: Long = 0L,
) {
    companion object {
        fun sourceIdForDevice(deviceId: String): String = "link_$deviceId"
    }
}

data class VidplayerLinkDiscoveredDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val platform: String = "unknown",
) {
    val baseUrl: String get() = "http://$host:$port"
}

data class VidplayerLinkHostState(
    val isRunning: Boolean = false,
    val deviceId: String = "",
    val deviceName: String = "",
    val lanUrl: String? = null,
    val tailscaleUrl: String? = null,
    val port: Int = 48921,
    val pairingPin: String = "",
    val includeLockedVault: Boolean = false,
    val errorMessage: String? = null,
) {
    val primaryUrl: String? get() = lanUrl ?: tailscaleUrl

    val qrPayload: String?
        get() {
            val url = primaryUrl ?: return null
            val encodedUrl = java.net.URLEncoder.encode(url, "UTF-8")
            val encodedName = java.net.URLEncoder.encode(deviceName, "UTF-8")
            val tsPart = tailscaleUrl?.let { "&ts=${java.net.URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
            return "vidplayerlink://pair?url=$encodedUrl&pin=$pairingPin&name=$encodedName$tsPart"
        }
}

// MARK: - Wire DTOs (1:1 JSON match with macOS VidplayerModels/LinkModels.swift)

@Serializable
data class LinkHealthDto(
    val ok: Boolean = true,
    val deviceId: String = "",
    val deviceName: String = "",
    val platform: String = "",
    val protocolVersion: Int = 1,
    val requiresPairing: Boolean = true,
)

@Serializable
data class LinkPairRequestDto(
    val pin: String,
    val clientName: String,
)

@Serializable
data class LinkPairResponseDto(
    val token: String,
    val deviceId: String,
    val deviceName: String,
    val platform: String,
)

@Serializable
data class LinkInfoDto(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val videoCount: Int,
    val aiSearchReady: Boolean,
    val indexedVideos: Int,
)

@Serializable
data class LinkVideoDto(
    val id: String,
    val sourceId: String,
    val fileName: String,
    val title: String,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val createdAtMs: Long = 0L,
    val modifiedAtMs: Long = 0L,
    val fileExtension: String = "mp4",
    val relativePath: String = "",
    val isFavorite: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val streamPath: String,
    val thumbnailPath: String,
    val subtitlePath: String = "",
)

@Serializable
data class LinkVideoListDto(
    val items: List<LinkVideoDto> = emptyList(),
)

@Serializable
data class LinkSearchTextRequestDto(
    val query: String,
    val limit: Int = 60,
)

@Serializable
data class LinkSearchHitDto(
    val videoId: String,
    val score: Float,
    val matchedTimestampMs: Long = 0L,
    val kind: String = "visual", // "visual", "spoken", "title"
)

@Serializable
data class LinkSearchResponseDto(
    val hits: List<LinkSearchHitDto> = emptyList(),
)

@Serializable
data class LinkProgressEntryDto(
    val videoId: String,
    val positionMs: Long,
    val durationMs: Long = 0L,
    val updatedAtMs: Long = 0L,
)

@Serializable
data class LinkProgressSyncDto(
    val items: List<LinkProgressEntryDto> = emptyList(),
)

@Serializable
data class LinkHandoffRequestDto(
    val videoId: String? = null,
    val title: String = "",
    val positionMs: Long = 0L,
    val streamUrl: String? = null,
)

@Serializable
data class LinkRemotePlaybackStateDto(
    val isActive: Boolean = false,
    val videoId: String? = null,
    val title: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Double = 1.0,
    val muted: Boolean = false,
    val playbackSpeed: Double = 1.0,
)

@Serializable
data class LinkRemoteCommandDto(
    val action: String,
    val value: Double? = null,
)

object VidplayerLinkPairingParser {
    data class ParsedLink(
        val url: String,
        val pin: String,
        val name: String? = null,
        val tailscaleUrl: String? = null,
    )

    fun parse(raw: String): ParsedLink? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("vidplayerlink://", ignoreCase = true)) return null
        val query = trimmed.substringAfter('?', "")
        if (query.isEmpty()) return null
        val params = query.split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val k = pair.substring(0, idx)
                val v = runCatching { java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                k to v
            }.toMap()
        val url = params["url"]?.takeIf { it.isNotBlank() } ?: return null
        val pin = params["pin"]?.takeIf { it.isNotBlank() } ?: return null
        return ParsedLink(
            url = url,
            pin = pin,
            name = params["name"]?.takeIf { it.isNotBlank() },
            tailscaleUrl = params["ts"]?.takeIf { it.isNotBlank() },
        )
    }
}

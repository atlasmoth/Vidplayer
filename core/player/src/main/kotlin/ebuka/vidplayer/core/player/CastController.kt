package ebuka.vidplayer.core.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import ebuka.vidplayer.core.model.CastDeviceOption
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@OptIn(UnstableApi::class)
class CastController(
    private val context: Context,
    private val localCastHttpServer: LocalCastHttpServer,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _castDevices = MutableStateFlow<List<CastDeviceOption>>(emptyList())
    val castDevices: StateFlow<List<CastDeviceOption>> = _castDevices.asStateFlow()

    private val _isCasting = MutableStateFlow(false)
    val isCasting: StateFlow<Boolean> = _isCasting.asStateFlow()

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    private var remoteCastPlayer: RemoteCastPlayer? = null
    private var pendingMediaItem: Pair<MediaItem, Long>? = null
    private var callbackRegistered = false

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            refreshRoutes()
            if (!route.isDefault) {
                _connectedDeviceName.value = route.name
                _isCasting.value = true
                _statusMessage.value = "Connected to ${route.name}"
                dispatchPendingMedia()
            }
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            refreshRoutes()
            _isCasting.value = false
            _connectedDeviceName.value = null
            localCastHttpServer.stop()
        }
    }

    private val castPlayerListener = object : Player.Listener {
        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            if (pendingMediaItem != null) {
                dispatchPendingMedia()
            }
        }
    }

    fun startDiscovery() {
        mainHandler.post {
            try {
                ensureRouterInitialized()
                val router = mediaRouter ?: return@post
                val selector = routeSelector ?: return@post
                if (callbackRegistered) {
                    router.removeCallback(routerCallback)
                }
                router.addCallback(
                    selector,
                    routerCallback,
                    MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
                )
                callbackRegistered = true
                refreshRoutes()
            } catch (_: Exception) {
                _castDevices.value = emptyList()
            }
        }
    }

    fun stopDiscovery() {
        mainHandler.post {
            try {
                val router = mediaRouter ?: return@post
                val selector = routeSelector ?: return@post
                if (callbackRegistered) {
                    router.removeCallback(routerCallback)
                    if (_isCasting.value) {
                        router.addCallback(selector, routerCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
                    } else {
                        callbackRegistered = false
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun castToDevice(routeId: String, video: VideoItem, positionMs: Long) {
        mainHandler.post {
            try {
                ensureRouterInitialized()
                val router = mediaRouter ?: return@post
                val route = router.routes.firstOrNull { it.id == routeId } ?: return@post

                val mimeType = mimeTypeForExtension(video.extension)
                val streamUrl = if (video.uri.startsWith("http://") || video.uri.startsWith("https://")) {
                    video.uri
                } else {
                    localCastHttpServer.startServing(Uri.parse(video.uri), mimeType)
                }

                if (streamUrl == null) {
                    _statusMessage.value = "Connect to Wi-Fi to cast local videos"
                    return@post
                }

                val mediaItem = MediaItem.Builder()
                    .setUri(streamUrl)
                    .setMimeType(mimeType)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(video.title)
                            .build(),
                    )
                    .build()

                ensureCastPlayerInitialized()
                pendingMediaItem = mediaItem to positionMs.coerceAtLeast(0L)

                if (router.selectedRoute.id == route.id) {
                    _connectedDeviceName.value = route.name
                    _isCasting.value = true
                    dispatchPendingMedia()
                } else {
                    _statusMessage.value = "Connecting to ${route.name}..."
                    router.selectRoute(route)
                }
            } catch (e: Exception) {
                _statusMessage.value = "Cast unavailable: ${e.message ?: "check Google Play services"}"
            }
        }
    }

    fun syncPlayPause(play: Boolean) {
        mainHandler.post {
            val player = remoteCastPlayer ?: return@post
            if (!_isCasting.value) return@post
            try {
                if (play) player.play() else player.pause()
            } catch (_: Exception) {
            }
        }
    }

    fun syncSeek(positionMs: Long) {
        mainHandler.post {
            val player = remoteCastPlayer ?: return@post
            if (!_isCasting.value) return@post
            try {
                player.seekTo(positionMs.coerceAtLeast(0L))
            } catch (_: Exception) {
            }
        }
    }

    fun disconnect() {
        mainHandler.post {
            try {
                pendingMediaItem = null
                remoteCastPlayer?.stop()
                mediaRouter?.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
            } catch (_: Exception) {
            }
            localCastHttpServer.stop()
            _isCasting.value = false
            _connectedDeviceName.value = null
            _statusMessage.value = "Disconnected from Cast device"
            refreshRoutes()
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    fun release() {
        mainHandler.post {
            try {
                if (callbackRegistered) {
                    mediaRouter?.removeCallback(routerCallback)
                    callbackRegistered = false
                }
                remoteCastPlayer?.removeListener(castPlayerListener)
                remoteCastPlayer?.release()
                remoteCastPlayer = null
            } catch (_: Exception) {
            }
            localCastHttpServer.stop()
            _isCasting.value = false
            _connectedDeviceName.value = null
        }
    }

    private fun ensureRouterInitialized() {
        if (mediaRouter != null && routeSelector != null) return
        mediaRouter = MediaRouter.getInstance(context)
        routeSelector = MediaRouteSelector.Builder()
            .addControlCategory(
                CastMediaControlIntent.categoryForCast(
                    CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID,
                ),
            )
            .build()
    }

    private fun ensureCastPlayerInitialized() {
        if (remoteCastPlayer != null) return
        remoteCastPlayer = RemoteCastPlayer.Builder(context)
            .build()
            .apply { addListener(castPlayerListener) }
    }

    private fun dispatchPendingMedia() {
        val pending = pendingMediaItem ?: return
        val castPlayer = remoteCastPlayer ?: return
        try {
            castPlayer.setMediaItem(pending.first, pending.second)
            castPlayer.prepare()
            castPlayer.play()
            pendingMediaItem = null
        } catch (_: Exception) {
        }
    }

    private fun refreshRoutes() {
        val router = mediaRouter ?: return
        val selector = routeSelector ?: return
        val selectedId = router.selectedRoute.id
        val devices = router.routes
            .filter { route ->
                !route.isDefault && route.isEnabled && route.matchesSelector(selector)
            }
            .map { route ->
                CastDeviceOption(
                    id = route.id,
                    name = route.name,
                    description = route.description?.takeIf { it.isNotBlank() } ?: "Cast receiver",
                    isSelected = route.id == selectedId,
                )
            }
            .sortedBy { it.name.lowercase() }
        _castDevices.value = devices
    }

    private fun mimeTypeForExtension(ext: String): String = when (ext.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "ts", "m2ts" -> "video/mp2t"
        else -> "video/mp4"
    }
}

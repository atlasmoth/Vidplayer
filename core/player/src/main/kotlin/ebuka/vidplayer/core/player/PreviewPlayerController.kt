package ebuka.vidplayer.core.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PreviewState(
    val activeVideoId: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isScrubbing: Boolean = false,
    val isReady: Boolean = false,
    val hasError: Boolean = false,
)

class PreviewPlayerController(
    private val mediaFactory: VidplayerMediaFactory,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var tickJob: Job? = null
    private var activeStartPositionMs: Long = 0L

    private val _state = MutableStateFlow(PreviewState())
    val state: StateFlow<PreviewState> = _state.asStateFlow()

    val activePlayer: Player?
        get() = player

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val exo = player ?: return
            if (playbackState == Player.STATE_READY) {
                _state.update {
                    it.copy(
                        durationMs = exo.duration.coerceAtLeast(0L),
                        isReady = true,
                        hasError = false,
                    )
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(hasError = true, isReady = false) }
        }
    }

    fun startPreview(videoId: String, uri: String, startPositionMs: Long = 0L) {
        val startPos = startPositionMs.coerceAtLeast(0L)
        if (
            _state.value.activeVideoId == videoId &&
            activeStartPositionMs == startPos &&
            player != null &&
            !_state.value.hasError
        ) {
            return
        }
        val exo = player ?: mediaFactory.createPreviewPlayer().also {
            it.addListener(listener)
            player = it
        }
        activeStartPositionMs = startPos
        _state.value = PreviewState(activeVideoId = videoId, positionMs = startPos)
        exo.stop()
        exo.clearMediaItems()
        exo.setMediaItem(MediaItem.fromUri(Uri.parse(uri)), startPos)
        exo.volume = 0f
        exo.repeatMode = Player.REPEAT_MODE_ONE
        exo.playWhenReady = true
        exo.prepare()
        startTicker()
    }

    fun beginScrub() {
        val exo = player ?: return
        _state.update { it.copy(isScrubbing = true) }
        exo.playWhenReady = false
    }

    fun scrubTo(positionMs: Long) {
        val exo = player ?: return
        val duration = _state.value.durationMs
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        _state.update { it.copy(positionMs = clamped) }
        exo.seekTo(clamped)
    }

    fun endScrub() {
        val exo = player ?: return
        _state.update { it.copy(isScrubbing = false) }
        exo.playWhenReady = true
    }

    fun stopPreview() {
        val hadActive = _state.value.activeVideoId != null || tickJob != null
        tickJob?.cancel()
        tickJob = null
        if (!hadActive) return
        player?.let { exo ->
            exo.playWhenReady = false
            exo.stop()
            exo.clearMediaItems()
        }
        activeStartPositionMs = 0L
        _state.value = PreviewState()
    }

    fun release() {
        tickJob?.cancel()
        tickJob = null
        player?.let { exo ->
            exo.removeListener(listener)
            exo.release()
        }
        player = null
        activeStartPositionMs = 0L
        _state.value = PreviewState()
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                val exo = player
                val current = _state.value
                if (exo != null && current.activeVideoId != null && !current.isScrubbing) {
                    val dur = exo.duration.coerceAtLeast(0L)
                    val pos = exo.currentPosition.coerceAtLeast(0L)
                    if (dur != current.durationMs || pos != current.positionMs) {
                        _state.update { it.copy(positionMs = pos, durationMs = dur) }
                    }
                }
                delay(120L)
            }
        }
    }
}

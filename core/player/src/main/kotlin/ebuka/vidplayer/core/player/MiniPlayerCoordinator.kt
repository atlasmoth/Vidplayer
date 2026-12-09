package ebuka.vidplayer.core.player

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MiniPlayerState(
    val video: VideoItem? = null,
    val isPlaying: Boolean = false,
) {
    val isActive: Boolean
        get() = video != null
}

class MiniPlayerCoordinator {

    private var activePlayer: ExoPlayer? = null
    private val _state = MutableStateFlow(MiniPlayerState())
    val state: StateFlow<MiniPlayerState> = _state.asStateFlow()

    val player: ExoPlayer?
        get() = activePlayer

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }
    }

    fun minimize(player: ExoPlayer, video: VideoItem) {
        if (activePlayer != null && activePlayer !== player) {
            close()
        }
        activePlayer = player
        player.addListener(listener)
        _state.value = MiniPlayerState(video = video, isPlaying = player.isPlaying)
    }

    fun claimPlayerForVideo(videoId: String): ExoPlayer? {
        val current = activePlayer ?: return null
        if (_state.value.video?.id != videoId) {
            close()
            return null
        }
        current.removeListener(listener)
        activePlayer = null
        _state.value = MiniPlayerState()
        return current
    }

    fun togglePlayPause() {
        val p = activePlayer ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun close() {
        val p = activePlayer
        activePlayer = null
        _state.value = MiniPlayerState()
        if (p != null) {
            p.removeListener(listener)
            try {
                p.release()
            } catch (_: Exception) {
            }
        }
    }
}

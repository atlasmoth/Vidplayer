package ebuka.vidplayer.core.data.network

import ebuka.vidplayer.core.model.LinkHandoffRequestDto
import ebuka.vidplayer.core.model.LinkRemoteCommandDto
import ebuka.vidplayer.core.model.LinkRemotePlaybackStateDto
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicReference

/**
 * Process-wide bridge between [VidplayerLinkHostServer] (in :core:data),
 * [MainActivity] (in :app) for incoming handoffs, and the active [PlayerViewModel]
 * (in :feature:player:impl) for live remote playback state & commands.
 */
class VidplayerLinkBridge {

    interface RemotePlayerController {
        fun getRemotePlaybackState(): LinkRemotePlaybackStateDto
        fun handleRemoteCommand(command: LinkRemoteCommandDto): LinkRemotePlaybackStateDto
    }

    private val activePlayerRef = AtomicReference<RemotePlayerController?>(null)
    private val hostServiceToggleRef = AtomicReference<((Boolean) -> Unit)?>(null)

    private val _incomingHandoffs = MutableSharedFlow<LinkHandoffRequestDto>(extraBufferCapacity = 4)
    val incomingHandoffs: SharedFlow<LinkHandoffRequestDto> = _incomingHandoffs.asSharedFlow()

    fun registerActivePlayer(controller: RemotePlayerController) {
        activePlayerRef.set(controller)
    }

    fun unregisterActivePlayer(controller: RemotePlayerController) {
        activePlayerRef.compareAndSet(controller, null)
    }

    fun registerHostServiceLauncher(launcher: (Boolean) -> Unit) {
        hostServiceToggleRef.set(launcher)
    }

    fun requestHostRunning(running: Boolean): Boolean {
        val launcher = hostServiceToggleRef.get() ?: return false
        launcher(running)
        return true
    }

    fun dispatchHandoff(request: LinkHandoffRequestDto): Boolean {
        return _incomingHandoffs.tryEmit(request)
    }

    fun getRemotePlaybackState(): LinkRemotePlaybackStateDto {
        return activePlayerRef.get()?.getRemotePlaybackState() ?: LinkRemotePlaybackStateDto(isActive = false)
    }

    fun handleRemoteCommand(command: LinkRemoteCommandDto): LinkRemotePlaybackStateDto {
        return activePlayerRef.get()?.handleRemoteCommand(command) ?: LinkRemotePlaybackStateDto(isActive = false)
    }
}

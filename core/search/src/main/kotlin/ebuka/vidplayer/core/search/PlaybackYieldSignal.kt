package ebuka.vidplayer.core.search

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlaybackYieldSignal {
    private val _isMainPlayerActive = MutableStateFlow(false)
    val isMainPlayerActive: StateFlow<Boolean> = _isMainPlayerActive.asStateFlow()

    fun setMainPlayerActive(active: Boolean) {
        _isMainPlayerActive.value = active
    }
}

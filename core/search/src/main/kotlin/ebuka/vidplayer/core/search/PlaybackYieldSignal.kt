package ebuka.vidplayer.core.search

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

class PlaybackYieldSignal {
    private val _isMainPlayerActive = MutableStateFlow(false)
    val isMainPlayerActive: StateFlow<Boolean> = _isMainPlayerActive.asStateFlow()

    private val interactiveSearchCounter = AtomicInteger(0)
    private val _isSearchQueryActive = MutableStateFlow(false)
    val isSearchQueryActive: StateFlow<Boolean> = _isSearchQueryActive.asStateFlow()

    fun setMainPlayerActive(active: Boolean) {
        _isMainPlayerActive.value = active
    }

    suspend inline fun <T> withInteractiveSearch(block: () -> T): T {
        beginInteractiveSearch()
        return try {
            block()
        } finally {
            endInteractiveSearch()
        }
    }

    fun beginInteractiveSearch() {
        if (interactiveSearchCounter.incrementAndGet() > 0) {
            _isSearchQueryActive.value = true
        }
    }

    fun endInteractiveSearch() {
        if (interactiveSearchCounter.decrementAndGet() <= 0) {
            interactiveSearchCounter.set(0)
            _isSearchQueryActive.value = false
        }
    }
}

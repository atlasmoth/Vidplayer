package ebuka.vidplayer.feature.sources.impl

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.data.work.WorkScheduler
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.PlayerPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SourcesUiState(
    val sources: List<MediaSource> = emptyList(),
    val preferences: PlayerPreferences = PlayerPreferences(),
    val syncingSourceIds: Set<String> = emptySet(),
    val isConnectingServer: Boolean = false,
    val includeSubfolders: Boolean = true,
    val thumbnailCacheBytes: Long = 0L,
    val snackbarMessage: String? = null,
)

private data class SourcesLocalState(
    val syncingSourceIds: Set<String> = emptySet(),
    val isConnectingServer: Boolean = false,
    val includeSubfolders: Boolean = true,
    val thumbnailCacheBytes: Long = 0L,
    val snackbarMessage: String? = null,
)

class SourcesViewModel(
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val workScheduler: WorkScheduler,
) : ViewModel() {

    private val localState = MutableStateFlow(SourcesLocalState())

    val uiState: StateFlow<SourcesUiState> = combine(
        libraryRepository.observeSources(),
        preferencesRepository.preferences,
        localState,
    ) { sources, prefs, local ->
        SourcesUiState(
            sources = sources,
            preferences = prefs,
            syncingSourceIds = local.syncingSourceIds,
            isConnectingServer = local.isConnectingServer,
            includeSubfolders = local.includeSubfolders,
            thumbnailCacheBytes = local.thumbnailCacheBytes,
            snackbarMessage = local.snackbarMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SourcesUiState(),
    )

    init {
        refreshCacheSize()
    }

    fun setIncludeSubfolders(include: Boolean) {
        localState.update { it.copy(includeSubfolders = include) }
    }

    fun onFolderPicked(treeUri: Uri) {
        val includeSubfolders = localState.value.includeSubfolders
        viewModelScope.launch {
            localState.update { it.copy(snackbarMessage = "Scanning folder…") }
            val result = libraryRepository.addSafFolder(treeUri, includeSubfolders)
            result.fold(
                onSuccess = { source ->
                    localState.update {
                        it.copy(snackbarMessage = "Added ${source.name} (${source.videoCount} videos)")
                    }
                    refreshCacheSize()
                },
                onFailure = { error ->
                    localState.update {
                        it.copy(snackbarMessage = error.message ?: "Could not add folder")
                    }
                },
            )
        }
    }

    fun onAddVidsServer(url: String, displayName: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            localState.update { it.copy(isConnectingServer = true) }
            val result = libraryRepository.addVidsServer(url, displayName.ifBlank { null })
            result.fold(
                onSuccess = { source ->
                    localState.update {
                        it.copy(
                            isConnectingServer = false,
                            snackbarMessage = "Connected to ${source.name} (${source.videoCount} videos)",
                        )
                    }
                },
                onFailure = { error ->
                    localState.update {
                        it.copy(
                            isConnectingServer = false,
                            snackbarMessage = "Server unreachable: ${error.message ?: "check URL"}",
                        )
                    }
                },
            )
        }
    }

    fun selectSource(sourceId: String?) {
        viewModelScope.launch {
            preferencesRepository.setActiveSourceId(sourceId)
        }
    }

    fun syncSource(sourceId: String) {
        viewModelScope.launch {
            localState.update { it.copy(syncingSourceIds = it.syncingSourceIds + sourceId) }
            val result = libraryRepository.syncSource(sourceId)
            localState.update { state ->
                state.copy(
                    syncingSourceIds = state.syncingSourceIds - sourceId,
                    snackbarMessage = result.fold(
                        onSuccess = { count -> "Synced $count videos" },
                        onFailure = { it.message ?: "Sync failed" },
                    ),
                )
            }
            refreshCacheSize()
        }
    }

    fun scheduleBackgroundSync() {
        workScheduler.enqueueSourceSync()
        localState.update { it.copy(snackbarMessage = "Background sync scheduled") }
    }

    fun removeSource(sourceId: String) {
        viewModelScope.launch {
            val activeId = uiState.value.preferences.activeSourceId
            libraryRepository.removeSource(sourceId)
            if (activeId == sourceId) {
                preferencesRepository.setActiveSourceId(null)
            }
            localState.update { it.copy(snackbarMessage = "Source removed") }
            refreshCacheSize()
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            val freed = libraryRepository.clearThumbnailCache()
            refreshCacheSize()
            localState.update {
                it.copy(snackbarMessage = "Cleared ${ebuka.vidplayer.core.model.VideoFormats.formatBytes(freed)}")
            }
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDynamicColor(enabled) }
    }

    fun setAutoPlayNext(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoPlayNext(enabled) }
    }

    fun setTheaterDefault(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setTheaterMode(enabled) }
    }

    fun setSeekStep(seconds: Int) {
        viewModelScope.launch { preferencesRepository.setSeekStepSeconds(seconds) }
    }

    fun consumeSnackbar() {
        localState.update { it.copy(snackbarMessage = null) }
    }

    private fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val size = libraryRepository.thumbnailCacheSizeBytes()
            localState.update { it.copy(thumbnailCacheBytes = size) }
        }
    }
}

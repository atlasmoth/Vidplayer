package ebuka.vidplayer.feature.library.impl

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import ebuka.vidplayer.core.data.fs.FilesystemVideoScanner
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.player.PreviewPlayerController
import ebuka.vidplayer.core.player.PreviewState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections

data class LibraryUiState(
    val sources: List<MediaSource> = emptyList(),
    val activeSource: MediaSource? = null,
    val activeSourceId: String? = null,
    val videos: List<VideoItem> = emptyList(),
    val progressMap: Map<String, PlaybackProgress> = emptyMap(),
    val query: String = "",
    val sortField: SortField = SortField.CREATED_AT,
    val sortDirection: SortDirection = SortDirection.DESC,
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
    val previewState: PreviewState = PreviewState(),
)

private data class QueryParams(
    val sourceId: String?,
    val query: String,
    val sortField: SortField,
    val sortDirection: SortDirection,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val filesystemScanner: FilesystemVideoScanner,
    private val previewController: PreviewPlayerController,
) : ViewModel() {

    private val rawQuery = MutableStateFlow("")
    private val isSyncing = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val inFlightThumbnails = Collections.synchronizedSet(HashSet<String>())
    private val failedThumbAttempts = Collections.synchronizedMap(HashMap<String, Pair<Int, Long>>())

    val previewPlayer: Player?
        get() = previewController.activePlayer

    private val debouncedQuery = rawQuery
        .debounce(200L)
        .distinctUntilChanged()

    private val queryParams = combine(
        preferencesRepository.preferences,
        debouncedQuery,
    ) { prefs: PlayerPreferences, query: String ->
        QueryParams(
            sourceId = prefs.activeSourceId,
            query = query,
            sortField = prefs.sortField,
            sortDirection = prefs.sortDirection,
        )
    }.distinctUntilChanged()

    private val videosFlow = queryParams.flatMapLatest { params ->
        libraryRepository.observeVideos(
            sourceId = params.sourceId,
            query = params.query,
            sortField = params.sortField,
            sortDirection = params.sortDirection,
        )
    }

    private val coreDataFlow = combine(
        libraryRepository.observeSources(),
        preferencesRepository.preferences,
        videosFlow,
        libraryRepository.observeProgressMap(),
    ) { sources, prefs, videos, progress ->
        val resolvedActiveId = prefs.activeSourceId?.takeIf { id -> sources.any { it.id == id } }
        val activeSource = resolvedActiveId?.let { id -> sources.find { it.id == id } }
        LibraryUiState(
            sources = sources,
            activeSource = activeSource,
            activeSourceId = resolvedActiveId,
            videos = videos,
            progressMap = progress,
            sortField = prefs.sortField,
            sortDirection = prefs.sortDirection,
        )
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        coreDataFlow,
        rawQuery,
        isSyncing,
        errorMessage,
        previewController.state,
    ) { base, query, syncing, error, preview ->
        base.copy(
            query = query,
            isSyncing = syncing,
            errorMessage = error,
            previewState = preview,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(),
    )

    fun applyDeepLinkFolder(folderId: String?) {
        if (folderId.isNullOrBlank()) return
        viewModelScope.launch {
            preferencesRepository.setActiveSourceId(folderId)
        }
    }

    fun onSelectSource(sourceId: String?) {
        previewController.stopPreview()
        errorMessage.value = null
        viewModelScope.launch {
            preferencesRepository.setActiveSourceId(sourceId)
            if (sourceId != null) {
                syncSourceInternal(sourceId)
            }
        }
    }

    fun onAddFolder(treeUri: Uri) {
        viewModelScope.launch {
            isSyncing.value = true
            errorMessage.value = null
            val result = libraryRepository.addSafFolder(treeUri, includeSubfolders = true)
            result.onFailure { err ->
                errorMessage.value = err.message ?: "Could not open folder."
            }
            isSyncing.value = false
        }
    }

    fun hasDownloadsAccess(): Boolean =
        filesystemScanner.hasAllFilesAccess() || filesystemScanner.hasMediaVideoPermission()

    fun onAddDownloadsFolder() {
        viewModelScope.launch {
            isSyncing.value = true
            errorMessage.value = null
            val result = libraryRepository.addFilesystemFolder(
                path = filesystemScanner.downloadsPath(),
                displayName = "Downloads",
                includeSubfolders = true,
            )
            result.onFailure { err ->
                errorMessage.value = err.message ?: "Could not open Downloads folder."
            }
            isSyncing.value = false
        }
    }

    fun onQueryChange(value: String) {
        rawQuery.value = value
    }

    fun onSortFieldChange(field: SortField) {
        viewModelScope.launch { preferencesRepository.setSortField(field) }
    }

    fun onToggleSortDirection() {
        val next = uiState.value.sortDirection.toggled()
        viewModelScope.launch { preferencesRepository.setSortDirection(next) }
    }

    fun refresh() {
        val activeId = uiState.value.activeSourceId
        viewModelScope.launch {
            isSyncing.value = true
            errorMessage.value = null
            if (activeId != null) {
                syncSourceInternal(activeId)
            } else {
                libraryRepository.syncAllSources()
            }
            isSyncing.value = false
        }
    }

    fun ensureThumbnail(video: VideoItem) {
        if (video.thumbnailPath != null) return
        val now = System.currentTimeMillis()
        val prevFailure = failedThumbAttempts[video.id]
        if (prevFailure != null) {
            val (count, lastAt) = prevFailure
            if (count >= 3 || (now - lastAt) < 10_000L) return
        }
        if (!inFlightThumbnails.add(video.id)) return
        viewModelScope.launch {
            try {
                val path = libraryRepository.ensureThumbnail(video)
                if (path != null) {
                    failedThumbAttempts.remove(video.id)
                } else {
                    val nextCount = (failedThumbAttempts[video.id]?.first ?: 0) + 1
                    failedThumbAttempts[video.id] = nextCount to System.currentTimeMillis()
                }
            } finally {
                inFlightThumbnails.remove(video.id)
            }
        }
    }

    fun startPreview(video: VideoItem) {
        previewController.startPreview(video.id, video.uri)
    }

    fun beginPreviewScrub() = previewController.beginScrub()

    fun scrubPreview(positionMs: Long) = previewController.scrubTo(positionMs)

    fun endPreviewScrub() = previewController.endScrub()

    fun stopPreview() = previewController.stopPreview()

    private suspend fun syncSourceInternal(sourceId: String) {
        isSyncing.value = true
        val result = libraryRepository.syncSource(sourceId)
        result.onFailure { err ->
            errorMessage.value = err.message
        }.onSuccess {
            errorMessage.value = null
        }
        isSyncing.value = false
    }

    override fun onCleared() {
        previewController.stopPreview()
        super.onCleared()
    }
}

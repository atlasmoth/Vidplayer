package ebuka.vidplayer.feature.library.impl

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import ebuka.vidplayer.core.data.fs.FilesystemVideoScanner
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.data.security.BiometricVaultManager
import ebuka.vidplayer.core.model.FolderEntry
import ebuka.vidplayer.core.model.LibraryLayoutMode
import ebuka.vidplayer.core.model.LibraryViewMode
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaTechInfo
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.PlaylistItem
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.player.MediaTechInspector
import ebuka.vidplayer.core.player.PreviewPlayerController
import ebuka.vidplayer.core.player.PreviewState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections

data class LibraryUiState(
    val sources: List<MediaSource> = emptyList(),
    val activeSource: MediaSource? = null,
    val activeSourceId: String? = null,
    val isActiveSourceLocked: Boolean = false,
    val isInLockedContext: Boolean = false,
    val viewMode: LibraryViewMode = LibraryViewMode.ALL,
    val layoutMode: LibraryLayoutMode = LibraryLayoutMode.GRID,
    val currentFolderPath: String = "",
    val subfolders: List<FolderEntry> = emptyList(),
    val continueWatching: List<VideoItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val selectedPlaylist: PlaylistItem? = null,
    val videos: List<VideoItem> = emptyList(),
    val progressMap: Map<String, PlaybackProgress> = emptyMap(),
    val query: String = "",
    val sortField: SortField = SortField.CREATED_AT,
    val sortDirection: SortDirection = SortDirection.DESC,
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
    val actionMessage: String? = null,
    val inspectedVideo: VideoItem? = null,
    val inspectedTechInfo: MediaTechInfo? = null,
    val isInspectingTech: Boolean = false,
    val previewState: PreviewState = PreviewState(),
)

private data class QueryParams(
    val sourceId: String?,
    val query: String,
    val sortField: SortField,
    val sortDirection: SortDirection,
    val viewMode: LibraryViewMode,
    val selectedPlaylistId: String?,
)

private data class LibraryLocalOverlay(
    val query: String = "",
    val currentFolderPath: String = "",
    val selectedPlaylistId: String? = null,
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
    val actionMessage: String? = null,
    val inspectedVideo: VideoItem? = null,
    val inspectedTechInfo: MediaTechInfo? = null,
    val isInspectingTech: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val filesystemScanner: FilesystemVideoScanner,
    private val previewController: PreviewPlayerController,
    private val mediaTechInspector: MediaTechInspector,
    val vaultManager: BiometricVaultManager,
) : ViewModel() {

    private val rawQuery = MutableStateFlow("")
    private val localOverlay = MutableStateFlow(LibraryLocalOverlay())
    private val inFlightThumbnails = Collections.synchronizedSet(HashSet<String>())
    private val failedThumbAttempts = Collections.synchronizedMap(HashMap<String, Pair<Int, Long>>())

    val previewPlayer: Player?
        get() = previewController.activePlayer

    private val debouncedQuery = rawQuery
        .debounce(180L)
        .distinctUntilChanged()

    private val selectedPlaylistIdFlow = MutableStateFlow<String?>(null)

    private val queryParams = combine(
        preferencesRepository.preferences,
        debouncedQuery,
        selectedPlaylistIdFlow,
    ) { prefs: PlayerPreferences, query: String, playlistId: String? ->
        QueryParams(
            sourceId = prefs.activeSourceId,
            query = query,
            sortField = prefs.sortField,
            sortDirection = prefs.sortDirection,
            viewMode = prefs.libraryViewMode,
            selectedPlaylistId = playlistId,
        )
    }.distinctUntilChanged()

    private val videosFlow = queryParams.flatMapLatest { params ->
        when {
            params.viewMode == LibraryViewMode.FAVORITES ->
                libraryRepository.observeFavorites(params.query, params.sortField, params.sortDirection)
            params.viewMode == LibraryViewMode.PLAYLISTS && params.selectedPlaylistId != null ->
                libraryRepository.observePlaylistVideos(params.selectedPlaylistId)
            params.viewMode == LibraryViewMode.PLAYLISTS ->
                flowOf(emptyList())
            else ->
                libraryRepository.observeVideos(
                    sourceId = params.sourceId,
                    query = params.query,
                    sortField = params.sortField,
                    sortDirection = params.sortDirection,
                )
        }
    }

    private val primaryDataFlow = combine(
        libraryRepository.observeSources(),
        preferencesRepository.preferences,
        videosFlow,
        libraryRepository.observeProgressMap(),
        vaultManager.unlockedSourceIds,
    ) { sources, prefs, videos, progress, unlockedIds ->
        PrimaryLibraryData(sources, prefs, videos, progress, unlockedIds)
    }

    private data class PrimaryLibraryData(
        val sources: List<MediaSource>,
        val prefs: PlayerPreferences,
        val videos: List<VideoItem>,
        val progress: Map<String, PlaybackProgress>,
        val unlockedIds: Set<String>,
    )

    private val secondaryDataFlow = combine(
        libraryRepository.observeContinueWatching(20),
        libraryRepository.observePlaylists(),
        localOverlay,
        previewController.state,
    ) { continueWatching, playlists, overlay, preview ->
        SecondaryLibraryData(continueWatching, playlists, overlay, preview)
    }

    private data class SecondaryLibraryData(
        val continueWatching: List<VideoItem>,
        val playlists: List<PlaylistItem>,
        val overlay: LibraryLocalOverlay,
        val preview: PreviewState,
    )

    val uiState: StateFlow<LibraryUiState> = combine(
        primaryDataFlow,
        secondaryDataFlow,
        rawQuery,
    ) { primary, secondary, liveQuery ->
        val sources = primary.sources
        val prefs = primary.prefs
        val unlockedIds = primary.unlockedIds
        val lockedSourceIds = sources
            .filter { it.isLocked && it.id !in unlockedIds }
            .mapTo(HashSet()) { it.id }

        val resolvedActiveId = prefs.activeSourceId?.takeIf { id -> sources.any { it.id == id } }
        val activeSource = resolvedActiveId?.let { id -> sources.find { it.id == id } }
        val activeLocked = activeSource?.isLocked == true && activeSource.id !in unlockedIds
        val inLockedContext = activeSource?.isLocked == true

        val visibleRawVideos = if (activeLocked) {
            emptyList()
        } else {
            primary.videos.filter { it.sourceId !in lockedSourceIds }
        }

        val visibleContinueWatching = secondary.continueWatching
            .filter { it.sourceId !in lockedSourceIds }
            .let { list ->
                if (resolvedActiveId != null) list.filter { it.sourceId == resolvedActiveId } else list
            }

        val folderPath = secondary.overlay.currentFolderPath
        val (subfolders, displayedVideos) = if (
            prefs.libraryViewMode == LibraryViewMode.FOLDERS &&
            liveQuery.isBlank() &&
            !activeLocked
        ) {
            buildFolderLevel(visibleRawVideos, folderPath)
        } else {
            emptyList<FolderEntry>() to visibleRawVideos
        }

        val selectedPlaylist = secondary.overlay.selectedPlaylistId?.let { id ->
            secondary.playlists.find { it.id == id }
        }

        LibraryUiState(
            sources = sources,
            activeSource = activeSource,
            activeSourceId = resolvedActiveId,
            isActiveSourceLocked = activeLocked,
            isInLockedContext = inLockedContext,
            viewMode = prefs.libraryViewMode,
            layoutMode = prefs.libraryLayoutMode,
            currentFolderPath = folderPath,
            subfolders = subfolders,
            continueWatching = visibleContinueWatching,
            playlists = secondary.playlists,
            selectedPlaylist = selectedPlaylist,
            videos = displayedVideos,
            progressMap = primary.progress,
            query = liveQuery,
            sortField = prefs.sortField,
            sortDirection = prefs.sortDirection,
            isSyncing = secondary.overlay.isSyncing,
            errorMessage = secondary.overlay.errorMessage,
            actionMessage = secondary.overlay.actionMessage,
            inspectedVideo = secondary.overlay.inspectedVideo,
            inspectedTechInfo = secondary.overlay.inspectedTechInfo,
            isInspectingTech = secondary.overlay.isInspectingTech,
            previewState = secondary.preview,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LibraryUiState(),
        )

    private fun buildFolderLevel(
        videos: List<VideoItem>,
        currentPath: String,
    ): Pair<List<FolderEntry>, List<VideoItem>> {
        val prefix = currentPath.trim('/')
        val directVideos = mutableListOf<VideoItem>()
        val childFolderCounts = LinkedHashMap<String, Int>()
        val childFolderThumbs = HashMap<String, String?>()

        for (video in videos) {
            val vFolder = video.folderPath
            if (prefix.isEmpty()) {
                if (vFolder.isEmpty()) {
                    directVideos += video
                } else {
                    val topSegment = vFolder.substringBefore('/')
                    childFolderCounts[topSegment] = (childFolderCounts[topSegment] ?: 0) + 1
                    if (childFolderThumbs[topSegment] == null && video.thumbnailPath != null) {
                        childFolderThumbs[topSegment] = video.thumbnailPath
                    }
                }
            } else if (vFolder == prefix) {
                directVideos += video
            } else if (vFolder.startsWith("$prefix/")) {
                val remainder = vFolder.removePrefix("$prefix/")
                val nextSeg = remainder.substringBefore('/')
                val fullChild = "$prefix/$nextSeg"
                childFolderCounts[fullChild] = (childFolderCounts[fullChild] ?: 0) + 1
                if (childFolderThumbs[fullChild] == null && video.thumbnailPath != null) {
                    childFolderThumbs[fullChild] = video.thumbnailPath
                }
            }
        }

        val folders = childFolderCounts.entries
            .map { (path, count) ->
                FolderEntry(
                    path = path,
                    name = path.substringAfterLast('/'),
                    videoCount = count,
                    previewThumbnailPath = childFolderThumbs[path],
                )
            }
            .sortedBy { it.name.lowercase() }

        return folders to directVideos
    }

    fun applyDeepLinkFolder(folderId: String?) {
        if (folderId.isNullOrBlank()) return
        viewModelScope.launch {
            preferencesRepository.setActiveSourceId(folderId)
        }
    }

    fun onSelectSource(sourceId: String?) {
        previewController.stopPreview()
        localOverlay.update { it.copy(errorMessage = null, currentFolderPath = "") }
        viewModelScope.launch {
            preferencesRepository.setActiveSourceId(sourceId)
            if (sourceId != null) {
                syncSourceInternal(sourceId)
            }
        }
    }

    fun onSetViewMode(mode: LibraryViewMode) {
        previewController.stopPreview()
        if (mode != LibraryViewMode.PLAYLISTS) {
            selectedPlaylistIdFlow.value = null
            localOverlay.update { it.copy(selectedPlaylistId = null) }
        }
        if (mode != LibraryViewMode.FOLDERS) {
            localOverlay.update { it.copy(currentFolderPath = "") }
        }
        viewModelScope.launch { preferencesRepository.setLibraryViewMode(mode) }
    }

    fun onSetLayoutMode(mode: LibraryLayoutMode) {
        previewController.stopPreview()
        viewModelScope.launch { preferencesRepository.setLibraryLayoutMode(mode) }
    }

    fun onEnterFolder(folderPath: String) {
        previewController.stopPreview()
        localOverlay.update { it.copy(currentFolderPath = folderPath.trim('/')) }
    }

    fun onNavigateUpFolder(): Boolean {
        val current = localOverlay.value.currentFolderPath
        if (current.isEmpty()) return false
        val parent = current.substringBeforeLast('/', "")
        localOverlay.update { it.copy(currentFolderPath = parent) }
        return true
    }

    fun onOpenPlaylist(playlistId: String) {
        previewController.stopPreview()
        selectedPlaylistIdFlow.value = playlistId
        localOverlay.update { it.copy(selectedPlaylistId = playlistId) }
    }

    fun onClosePlaylist(): Boolean {
        if (selectedPlaylistIdFlow.value == null) return false
        selectedPlaylistIdFlow.value = null
        localOverlay.update { it.copy(selectedPlaylistId = null) }
        return true
    }

    fun onCreatePlaylist(name: String, initialVideoId: String? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val playlist = libraryRepository.createPlaylist(name)
            if (initialVideoId != null) {
                libraryRepository.addVideoToPlaylist(playlist.id, initialVideoId)
                localOverlay.update { it.copy(actionMessage = "Added to \"${playlist.name}\"") }
            } else {
                localOverlay.update { it.copy(actionMessage = "Created playlist \"${playlist.name}\"") }
            }
        }
    }

    fun onAddToPlaylist(playlistId: String, playlistName: String, videoId: String) {
        viewModelScope.launch {
            libraryRepository.addVideoToPlaylist(playlistId, videoId)
            localOverlay.update { it.copy(actionMessage = "Added to \"$playlistName\"") }
        }
    }

    fun onRemoveFromPlaylist(playlistId: String, videoId: String) {
        viewModelScope.launch {
            libraryRepository.removeVideoFromPlaylist(playlistId, videoId)
            localOverlay.update { it.copy(actionMessage = "Removed from playlist") }
        }
    }

    fun onDeletePlaylist(playlistId: String) {
        viewModelScope.launch {
            if (selectedPlaylistIdFlow.value == playlistId) {
                selectedPlaylistIdFlow.value = null
                localOverlay.update { it.copy(selectedPlaylistId = null) }
            }
            libraryRepository.deletePlaylist(playlistId)
            localOverlay.update { it.copy(actionMessage = "Playlist deleted") }
        }
    }

    fun onToggleFavorite(video: VideoItem) {
        viewModelScope.launch {
            val nowFav = libraryRepository.toggleFavorite(video.id)
            localOverlay.update { state ->
                val updatedInspected = if (state.inspectedVideo?.id == video.id) {
                    state.inspectedVideo.copy(isFavorite = nowFav)
                } else state.inspectedVideo
                state.copy(
                    inspectedVideo = updatedInspected,
                    actionMessage = if (nowFav) "Added to Favorites" else "Removed from Favorites",
                )
            }
        }
    }

    fun onInspectVideo(video: VideoItem) {
        localOverlay.update {
            it.copy(
                inspectedVideo = video,
                inspectedTechInfo = null,
                isInspectingTech = true,
            )
        }
        viewModelScope.launch {
            val info = mediaTechInspector.inspect(video)
            localOverlay.update { state ->
                if (state.inspectedVideo?.id == video.id) {
                    state.copy(inspectedTechInfo = info, isInspectingTech = false)
                } else state
            }
        }
    }

    fun onCloseInspect() {
        localOverlay.update {
            it.copy(inspectedVideo = null, inspectedTechInfo = null, isInspectingTech = false)
        }
    }

    fun onRenameVideo(video: VideoItem, newTitle: String) {
        viewModelScope.launch {
            val result = libraryRepository.renameVideo(video, newTitle)
            result.fold(
                onSuccess = { renamed ->
                    localOverlay.update {
                        it.copy(
                            inspectedVideo = renamed,
                            actionMessage = "Renamed to \"${renamed.title}\"",
                        )
                    }
                },
                onFailure = { err ->
                    localOverlay.update {
                        it.copy(actionMessage = err.message ?: "Could not rename video")
                    }
                },
            )
        }
    }

    fun onDeleteVideo(video: VideoItem) {
        viewModelScope.launch {
            val result = libraryRepository.deleteVideo(video)
            result.fold(
                onSuccess = {
                    localOverlay.update {
                        it.copy(
                            inspectedVideo = null,
                            inspectedTechInfo = null,
                            actionMessage = "Deleted \"${video.title}\"",
                        )
                    }
                },
                onFailure = { err ->
                    localOverlay.update {
                        it.copy(actionMessage = err.message ?: "Could not delete video")
                    }
                },
            )
        }
    }

    fun onUnlockSource(sourceId: String) {
        vaultManager.markUnlocked(sourceId)
    }

    fun consumeActionMessage() {
        localOverlay.update { it.copy(actionMessage = null) }
    }

    fun onAddFolder(treeUri: Uri) {
        viewModelScope.launch {
            localOverlay.update { it.copy(isSyncing = true, errorMessage = null) }
            val result = libraryRepository.addSafFolder(treeUri, includeSubfolders = true)
            result.onFailure { err ->
                localOverlay.update { it.copy(errorMessage = err.message ?: "Could not open folder.") }
            }
            localOverlay.update { it.copy(isSyncing = false) }
        }
    }

    fun hasDownloadsAccess(): Boolean =
        filesystemScanner.hasAllFilesAccess() || filesystemScanner.hasMediaVideoPermission()

    fun onAddDownloadsFolder() {
        viewModelScope.launch {
            localOverlay.update { it.copy(isSyncing = true, errorMessage = null) }
            val result = libraryRepository.addFilesystemFolder(
                path = filesystemScanner.downloadsPath(),
                displayName = "Downloads",
                includeSubfolders = true,
            )
            result.onFailure { err ->
                localOverlay.update { it.copy(errorMessage = err.message ?: "Could not open Downloads folder.") }
            }
            localOverlay.update { it.copy(isSyncing = false) }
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
            localOverlay.update { it.copy(isSyncing = true, errorMessage = null) }
            if (activeId != null) {
                syncSourceInternal(activeId)
            } else {
                libraryRepository.syncAllSources()
            }
            localOverlay.update { it.copy(isSyncing = false) }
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
        localOverlay.update { it.copy(isSyncing = true) }
        val result = libraryRepository.syncSource(sourceId)
        result.onFailure { err ->
            localOverlay.update { it.copy(errorMessage = err.message) }
        }.onSuccess {
            localOverlay.update { it.copy(errorMessage = null) }
        }
        localOverlay.update { it.copy(isSyncing = false) }
    }

    override fun onCleared() {
        previewController.stopPreview()
        super.onCleared()
    }
}

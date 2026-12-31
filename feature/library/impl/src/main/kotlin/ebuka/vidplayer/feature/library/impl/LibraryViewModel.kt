package ebuka.vidplayer.feature.library.impl

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import ebuka.vidplayer.core.data.fs.FilesystemVideoScanner
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.network.VidplayerLinkBridge
import ebuka.vidplayer.core.data.network.VidplayerLinkClient
import ebuka.vidplayer.core.data.network.VidplayerLinkHostServer
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.data.security.BiometricVaultManager
import ebuka.vidplayer.core.model.DuplicateMatchKind
import ebuka.vidplayer.core.model.DuplicateScanProgress
import ebuka.vidplayer.core.model.FolderEntry
import ebuka.vidplayer.core.model.LibraryLayoutMode
import ebuka.vidplayer.core.model.LibraryViewMode
import ebuka.vidplayer.core.model.LinkRemotePlaybackStateDto
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaTechInfo
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.PlaylistItem
import ebuka.vidplayer.core.model.SearchHistoryEntry
import ebuka.vidplayer.core.model.SearchHistoryKind
import ebuka.vidplayer.core.model.SmartCollection
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.SpeechPackId
import ebuka.vidplayer.core.model.SpeechPackState
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VidplayerLinkDiscoveredDevice
import ebuka.vidplayer.core.model.VidplayerLinkHostState
import ebuka.vidplayer.core.model.VidplayerLinkPeer
import ebuka.vidplayer.core.model.VisualIndexDensity
import ebuka.vidplayer.core.model.VisualIndexProgress
import ebuka.vidplayer.core.model.VisualModelState
import ebuka.vidplayer.core.model.VisualModelStatus
import ebuka.vidplayer.core.model.VisualSearchHit
import ebuka.vidplayer.core.player.MediaTechInspector
import ebuka.vidplayer.core.player.PreviewPlayerController
import ebuka.vidplayer.core.player.PreviewState
import ebuka.vidplayer.core.search.DuplicateFinderEngine
import ebuka.vidplayer.core.search.VisualIndexCoordinator
import ebuka.vidplayer.core.search.speech.SpeechModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Collections
import java.util.UUID

enum class HistoryFilter(val label: String) {
    ALL("All"),
    IN_PROGRESS("In progress"),
}

data class LibraryUiState(
    val sources: List<MediaSource> = emptyList(),
    val activeSource: MediaSource? = null,
    val activeSourceId: String? = null,
    val isActiveSourceLocked: Boolean = false,
    val isInLockedContext: Boolean = false,
    val hasSubfolders: Boolean = false,
    val viewMode: LibraryViewMode = LibraryViewMode.ALL,
    val historyFilter: HistoryFilter = HistoryFilter.ALL,
    val layoutMode: LibraryLayoutMode = LibraryLayoutMode.GRID,
    val currentFolderPath: String = "",
    val subfolders: List<FolderEntry> = emptyList(),
    val continueWatching: List<VideoItem> = emptyList(),
    val recentlyWatched: List<VideoItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val smartCollections: List<SmartCollection> = emptyList(),
    val searchHistory: List<SearchHistoryEntry> = emptyList(),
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
    val visualIndexDensity: VisualIndexDensity = VisualIndexDensity.BALANCED,
    val visualIndexChargingOnly: Boolean = false,
    val visualIndexStage2ChargingOnly: Boolean = true,
    val isVectorSearching: Boolean = false,
    val visualQueryLabel: String? = null,
    val visualQueryImageUri: String? = null,
    val visualQueryBitmap: Bitmap? = null,
    val visualSearchHits: Map<String, VisualSearchHit> = emptyMap(),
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
    val historyFilter: HistoryFilter = HistoryFilter.ALL,
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
    val actionMessage: String? = null,
    val inspectedVideo: VideoItem? = null,
    val inspectedTechInfo: MediaTechInfo? = null,
    val isInspectingTech: Boolean = false,
)

private data class VisualSearchRuntime(
    val isSearching: Boolean = false,
    val queryLabel: String? = null,
    val queryImageUri: String? = null,
    val queryBitmap: Bitmap? = null,
    val hits: List<VisualSearchHit> = emptyList(),
    val isExplicitVisualQuery: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val filesystemScanner: FilesystemVideoScanner,
    private val previewController: PreviewPlayerController,
    private val mediaTechInspector: MediaTechInspector,
    val vaultManager: BiometricVaultManager,
    private val visualIndexCoordinator: VisualIndexCoordinator,
    private val speechModelManager: SpeechModelManager,
    private val videoDao: VideoDao,
    private val duplicateFinderEngine: DuplicateFinderEngine,
    private val vidplayerLinkClient: VidplayerLinkClient,
    private val vidplayerLinkHostServer: VidplayerLinkHostServer,
    private val vidplayerLinkBridge: VidplayerLinkBridge,
) : ViewModel() {

    val searchFieldState = TextFieldState()
    val visualModelState: StateFlow<VisualModelState> = visualIndexCoordinator.modelState
    val visualIndexProgress: StateFlow<VisualIndexProgress> = visualIndexCoordinator.indexProgress
    val speechPacks: StateFlow<Map<SpeechPackId, SpeechPackState>> = speechModelManager.packs
    val linkHostState: StateFlow<VidplayerLinkHostState> = vidplayerLinkHostServer.state
    val pairedLinkPeers: StateFlow<List<VidplayerLinkPeer>> = vidplayerLinkClient.pairedPeers
    val discoveredLinkDevices: StateFlow<List<VidplayerLinkDiscoveredDevice>> = vidplayerLinkClient.discoveredDevices

    private val _duplicatesState = MutableStateFlow(DuplicatesUiState())
    val duplicatesState: StateFlow<DuplicatesUiState> = _duplicatesState.asStateFlow()
    private var duplicateScanJob: Job? = null

    private val _promptSmartSearchSheet = MutableStateFlow(false)
    val promptSmartSearchSheet: StateFlow<Boolean> = _promptSmartSearchSheet.asStateFlow()

    private val rawQuery = MutableStateFlow("")
    private val localOverlay = MutableStateFlow(LibraryLocalOverlay())
    private val visualSearchRuntime = MutableStateFlow(VisualSearchRuntime())
    private var textVectorSearchJob: Job? = null
    private var textHistoryLogJob: Job? = null
    private var explicitVisualSearchJob: Job? = null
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
            params.viewMode == LibraryViewMode.HISTORY ->
                libraryRepository.observeRecentlyWatched(200)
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
        libraryRepository.observeContinueWatching(60),
        libraryRepository.observeRecentlyWatched(120),
        libraryRepository.observePlaylists(),
        localOverlay,
        previewController.state,
    ) { continueWatching, recentlyWatched, playlists, overlay, preview ->
        SecondaryLibraryData(continueWatching, recentlyWatched, playlists, overlay, preview)
    }

    private data class SecondaryLibraryData(
        val continueWatching: List<VideoItem>,
        val recentlyWatched: List<VideoItem>,
        val playlists: List<PlaylistItem>,
        val overlay: LibraryLocalOverlay,
        val preview: PreviewState,
    )

    private val allSourceVideosFlow = preferencesRepository.preferences
        .flatMapLatest { prefs ->
            libraryRepository.observeVideos(
                sourceId = prefs.activeSourceId,
                query = "",
                sortField = prefs.sortField,
                sortDirection = prefs.sortDirection,
            )
        }

    private val visualBundleFlow = combine(
        visualSearchRuntime,
        allSourceVideosFlow,
    ) { runtime, allSourceVideos ->
        VisualBundleData(runtime, allSourceVideos)
    }

    private data class VisualBundleData(
        val runtime: VisualSearchRuntime,
        val allSourceVideos: List<VideoItem>,
    )

    val uiState: StateFlow<LibraryUiState> = combine(
        primaryDataFlow,
        secondaryDataFlow,
        rawQuery,
        visualBundleFlow,
    ) { primary, secondary, liveQuery, visual ->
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
            primary.videos
                .filter { it.sourceId !in lockedSourceIds }
                .let { list ->
                    if (prefs.libraryViewMode == LibraryViewMode.HISTORY) {
                        val scoped = if (resolvedActiveId != null) {
                            list.filter { it.sourceId == resolvedActiveId }
                        } else {
                            list
                        }
                        val filteredByStatus = when (secondary.overlay.historyFilter) {
                            HistoryFilter.ALL -> scoped
                            HistoryFilter.IN_PROGRESS -> scoped.filter {
                                primary.progress[it.id]?.shouldResume() == true
                            }
                        }
                        val q = liveQuery.trim()
                        if (q.isEmpty()) {
                            filteredByStatus
                        } else {
                            filteredByStatus.filter {
                                it.title.contains(q, ignoreCase = true) ||
                                    it.fileName.contains(q, ignoreCase = true) ||
                                    it.relativePath.contains(q, ignoreCase = true)
                            }
                        }
                    } else {
                        list
                    }
                }
        }

        val visibleAllSourceVideos = if (activeLocked) {
            emptyList()
        } else {
            visual.allSourceVideos.filter { it.sourceId !in lockedSourceIds }
        }
        val hasSubfolders = visibleAllSourceVideos.any { it.folderPath.isNotEmpty() }

        val allVisibleById = visibleAllSourceVideos.associateBy { it.id }

        val visualRuntime = visual.runtime
        val activeHitsMap = if (visualRuntime.hits.isNotEmpty() && !activeLocked) {
            visualRuntime.hits.associateBy { it.videoId }
        } else {
            emptyMap()
        }

        val mergedVideos = when {
            activeLocked -> emptyList()
            visualRuntime.isExplicitVisualQuery -> {
                visualRuntime.hits.mapNotNull { hit -> allVisibleById[hit.videoId] }
            }
            liveQuery.isNotBlank() && visualRuntime.hits.isNotEmpty() -> {
                val queryLower = liveQuery.lowercase()
                val seen = HashSet<String>(visibleRawVideos.size + visualRuntime.hits.size)
                val textMatches = ArrayList<VideoItem>(visibleRawVideos.size)
                for (v in visibleRawVideos) {
                    if (seen.add(v.id)) textMatches += v
                }
                // Tier 1 (all text matches first): exact/prefix title -> title substring -> file/path match,
                // tie-breaking within the same text tier by semantic score then title.
                textMatches.sortWith(
                    compareByDescending<VideoItem> { textMatchRank(it, queryLower) }
                        .thenByDescending { activeHitsMap[it.id]?.score ?: -1f }
                        .thenBy { it.title.lowercase() },
                )
                // Tier 2 (semantic-only hits strictly after text matches), already ordered by score descending.
                val semanticOnly = ArrayList<VideoItem>(visualRuntime.hits.size)
                for (hit in visualRuntime.hits) {
                    val matched = allVisibleById[hit.videoId]
                    if (matched != null && seen.add(matched.id)) {
                        semanticOnly += matched
                    }
                }
                textMatches + semanticOnly
            }
            liveQuery.isNotBlank() -> {
                val queryLower = liveQuery.lowercase()
                visibleRawVideos.sortedWith(
                    compareByDescending<VideoItem> { textMatchRank(it, queryLower) }
                        .thenBy { it.title.lowercase() },
                )
            }
            else -> visibleRawVideos
        }

        val visibleContinueWatching = secondary.continueWatching
            .filter { it.sourceId !in lockedSourceIds }
            .let { list ->
                if (resolvedActiveId != null) list.filter { it.sourceId == resolvedActiveId } else list
            }

        val visibleRecentlyWatched = secondary.recentlyWatched
            .filter { it.sourceId !in lockedSourceIds }
            .let { list ->
                if (resolvedActiveId != null) list.filter { it.sourceId == resolvedActiveId } else list
            }

        val folderPath = secondary.overlay.currentFolderPath
        val (subfolders, displayedVideos) = if (
            prefs.libraryViewMode == LibraryViewMode.FOLDERS &&
            liveQuery.isBlank() &&
            !visualRuntime.isExplicitVisualQuery &&
            !activeLocked
        ) {
            buildFolderLevel(mergedVideos, folderPath)
        } else {
            emptyList<FolderEntry>() to mergedVideos
        }

        val selectedPlaylist = secondary.overlay.selectedPlaylistId?.let { id ->
            secondary.playlists.find { it.id == id }
        }

        val smartCollections = runCatching {
            smartJson.decodeFromString<List<SmartCollection>>(prefs.smartCollectionsJson)
        }.getOrDefault(emptyList())

        val searchHistory = runCatching {
            smartJson.decodeFromString<List<SearchHistoryEntry>>(prefs.searchHistoryJson)
        }.getOrDefault(emptyList())

        LibraryUiState(
            sources = sources,
            activeSource = activeSource,
            activeSourceId = resolvedActiveId,
            isActiveSourceLocked = activeLocked,
            isInLockedContext = inLockedContext,
            hasSubfolders = hasSubfolders,
            viewMode = prefs.libraryViewMode,
            historyFilter = secondary.overlay.historyFilter,
            layoutMode = prefs.libraryLayoutMode,
            currentFolderPath = folderPath,
            subfolders = subfolders,
            continueWatching = visibleContinueWatching,
            recentlyWatched = visibleRecentlyWatched,
            playlists = secondary.playlists,
            smartCollections = smartCollections,
            searchHistory = searchHistory,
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
            visualIndexDensity = prefs.visualIndexDensity,
            visualIndexChargingOnly = prefs.visualIndexChargingOnly,
            visualIndexStage2ChargingOnly = prefs.visualIndexStage2ChargingOnly,
            isVectorSearching = visualRuntime.isSearching,
            visualQueryLabel = visualRuntime.queryLabel,
            visualQueryImageUri = visualRuntime.queryImageUri,
            visualQueryBitmap = visualRuntime.queryBitmap,
            visualSearchHits = activeHitsMap,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LibraryUiState(),
        )

    init {
        viewModelScope.launch {
            snapshotFlow { searchFieldState.text.toString() }
                .distinctUntilChanged()
                .collect { text ->
                    onQueryChangedInternal(text)
                }
        }
        viewModelScope.launch {
            visualIndexCoordinator.pendingFrameQuery.collect { pending ->
                if (pending != null) {
                    val consumed = visualIndexCoordinator.consumePendingFrameQuery() ?: return@collect
                    runBitmapVisualSearch(consumed.label, consumed.bitmap, consumed.excludeVideoId)
                }
            }
        }
        viewModelScope.launch {
            visualIndexCoordinator.pendingImageUriQuery.collect { pending ->
                if (pending != null) {
                    val consumed = visualIndexCoordinator.consumePendingImageUriQuery() ?: return@collect
                    if (uiState.value.viewMode == LibraryViewMode.PLAYLISTS) {
                        onSetViewMode(LibraryViewMode.ALL)
                    }
                    onSearchByImage(consumed.uri, label = consumed.label, openSheetIfNotReady = true)
                }
            }
        }
    }

    fun consumePromptSmartSearchSheet() {
        _promptSmartSearchSheet.value = false
    }

    private fun textMatchRank(video: VideoItem, queryLower: String): Int {
        val titleLower = video.title.lowercase()
        if (titleLower == queryLower || titleLower.startsWith(queryLower)) return 3
        if (titleLower.contains(queryLower)) return 2
        if (
            video.fileName.lowercase().contains(queryLower) ||
            video.relativePath.lowercase().contains(queryLower)
        ) {
            return 1
        }
        return 0
    }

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

    fun onSetHistoryFilter(filter: HistoryFilter) {
        localOverlay.update { it.copy(historyFilter = filter) }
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

    fun hasAllFilesAccess(): Boolean = filesystemScanner.hasAllFilesAccess()

    fun quickDirectories() = filesystemScanner.quickDirectories()

    fun listSubdirectories(path: String) = filesystemScanner.listSubdirectories(path)

    fun onAddFilesystemFolder(path: String, displayName: String? = null) {
        viewModelScope.launch {
            localOverlay.update { it.copy(isSyncing = true, errorMessage = null) }
            val result = libraryRepository.addFilesystemFolder(
                path = path,
                displayName = displayName,
                includeSubfolders = true,
            )
            result.fold(
                onSuccess = { source ->
                    localOverlay.update {
                        it.copy(actionMessage = "Added ${source.name} (${source.videoCount} videos)")
                    }
                },
                onFailure = { err ->
                    localOverlay.update {
                        it.copy(errorMessage = err.message ?: "Could not open folder.")
                    }
                },
            )
            localOverlay.update { it.copy(isSyncing = false) }
        }
    }

    fun onClearSearch() {
        searchFieldState.clearText()
    }

    private fun onQueryChangedInternal(value: String) {
        rawQuery.value = value
        if (visualSearchRuntime.value.isExplicitVisualQuery && value.isNotEmpty()) {
            onClearVisualQuery()
        }
        textVectorSearchJob?.cancel()
        textHistoryLogJob?.cancel()
        val trimmed = value.trim()
        if (trimmed.length < 2) {
            if (!visualSearchRuntime.value.isExplicitVisualQuery) {
                visualSearchRuntime.value = VisualSearchRuntime()
            }
            return
        }
        textHistoryLogJob = viewModelScope.launch {
            delay(1_500L)
            if (rawQuery.value.trim() == trimmed && !visualSearchRuntime.value.isExplicitVisualQuery) {
                preferencesRepository.recordSearchHistory(
                    SearchHistoryEntry(
                        id = "sh_${UUID.randomUUID().toString().take(10)}",
                        kind = SearchHistoryKind.TEXT,
                        label = trimmed,
                        queryText = trimmed,
                        createdAtMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
        val activePeer = vidplayerLinkClient.peerForSource(uiState.value.activeSourceId)
        if (
            activePeer == null &&
            (visualModelState.value.status != VisualModelStatus.READY ||
                visualIndexProgress.value.totalEmbeddings <= 0)
        ) {
            return
        }
        textVectorSearchJob = viewModelScope.launch {
            delay(320L)
            visualSearchRuntime.update { it.copy(isSearching = true) }
            val lockedIds = computeLockedSourceIds()
            val hits = if (activePeer != null) {
                vidplayerLinkClient.searchText(activePeer, trimmed)
            } else {
                visualIndexCoordinator.searchByText(
                    query = trimmed,
                    activeSourceId = uiState.value.activeSourceId,
                    lockedSourceIds = lockedIds,
                )
            }
            if (rawQuery.value.trim() == trimmed && !visualSearchRuntime.value.isExplicitVisualQuery) {
                visualSearchRuntime.value = VisualSearchRuntime(
                    isSearching = false,
                    hits = hits,
                    isExplicitVisualQuery = false,
                )
            }
        }
    }

    fun onSearchByImage(
        uri: Uri,
        label: String = "Photo search",
        openSheetIfNotReady: Boolean = false,
    ) {
        val activePeer = vidplayerLinkClient.peerForSource(uiState.value.activeSourceId)
        if (activePeer == null) {
            if (visualModelState.value.status != VisualModelStatus.READY) {
                localOverlay.update { it.copy(actionMessage = "Download the Smart Search model first") }
                if (openSheetIfNotReady) _promptSmartSearchSheet.value = true
                return
            }
            if (visualIndexProgress.value.totalEmbeddings <= 0) {
                localOverlay.update { it.copy(actionMessage = "Index your library in Smart Search first") }
                if (openSheetIfNotReady) _promptSmartSearchSheet.value = true
                return
            }
        }
        textVectorSearchJob?.cancel()
        explicitVisualSearchJob?.cancel()
        searchFieldState.clearText()
        rawQuery.value = ""
        explicitVisualSearchJob = viewModelScope.launch {
            val savedPath = preferencesRepository.persistSearchHistoryImage(uri)
            val effectiveUri = savedPath?.let { Uri.fromFile(java.io.File(it)) } ?: uri
            preferencesRepository.recordSearchHistory(
                SearchHistoryEntry(
                    id = "sh_${UUID.randomUUID().toString().take(10)}",
                    kind = SearchHistoryKind.IMAGE,
                    label = label,
                    imagePath = savedPath,
                    createdAtMs = System.currentTimeMillis(),
                ),
            )
            visualSearchRuntime.value = VisualSearchRuntime(
                isSearching = true,
                queryLabel = label,
                queryImageUri = effectiveUri.toString(),
                isExplicitVisualQuery = true,
            )
            val hits = if (activePeer != null) {
                val bytes = runCatching {
                    savedPath?.let { java.io.File(it).readBytes() }
                }.getOrNull() ?: ByteArray(0)
                vidplayerLinkClient.searchImage(activePeer, bytes)
            } else {
                visualIndexCoordinator.searchByImageUri(
                    imageUri = effectiveUri,
                    activeSourceId = uiState.value.activeSourceId,
                    lockedSourceIds = computeLockedSourceIds(),
                )
            }
            visualSearchRuntime.update {
                it.copy(isSearching = false, hits = hits)
            }
        }
    }

    fun onFindSimilarVideo(video: VideoItem) {
        val remotePeer = vidplayerLinkClient.peerForSource(video.sourceId)
        if (remotePeer == null) {
            if (visualModelState.value.status != VisualModelStatus.READY) {
                localOverlay.update { it.copy(actionMessage = "Download the Smart Search model first") }
                return
            }
            if (visualIndexProgress.value.totalEmbeddings <= 0) {
                localOverlay.update { it.copy(actionMessage = "Index your library in Smart Search first") }
                return
            }
        }
        onCloseInspect()
        textVectorSearchJob?.cancel()
        explicitVisualSearchJob?.cancel()
        searchFieldState.clearText()
        rawQuery.value = ""
        explicitVisualSearchJob = viewModelScope.launch {
            preferencesRepository.recordSearchHistory(
                SearchHistoryEntry(
                    id = "sh_${UUID.randomUUID().toString().take(10)}",
                    kind = SearchHistoryKind.VIDEO,
                    label = video.title,
                    imagePath = video.thumbnailPath,
                    videoId = video.id,
                    createdAtMs = System.currentTimeMillis(),
                ),
            )
            visualSearchRuntime.value = VisualSearchRuntime(
                isSearching = true,
                queryLabel = "Similar to ${video.title}",
                queryImageUri = video.thumbnailPath,
                isExplicitVisualQuery = true,
            )
            val hits = if (remotePeer != null) {
                vidplayerLinkClient.searchSimilar(remotePeer, video.id)
            } else {
                visualIndexCoordinator.searchSimilarToVideo(
                    videoId = video.id,
                    fallbackThumbnailPath = video.thumbnailPath,
                    activeSourceId = uiState.value.activeSourceId,
                    lockedSourceIds = computeLockedSourceIds(),
                )
            }
            visualSearchRuntime.update {
                it.copy(isSearching = false, hits = hits)
            }
        }
    }

    fun isActiveSourceRemotePeer(): Boolean =
        vidplayerLinkClient.peerForSource(uiState.value.activeSourceId) != null

    fun onToggleLinkHost(enabled: Boolean) {
        if (!vidplayerLinkBridge.requestHostRunning(enabled)) {
            if (enabled) vidplayerLinkHostServer.start() else vidplayerLinkHostServer.stop()
        }
    }

    fun onRegenerateLinkPin() = vidplayerLinkHostServer.regeneratePin()
    fun onRevokeLinkTokens() {
        vidplayerLinkHostServer.revokeAllTokens()
        localOverlay.update { it.copy(actionMessage = "Revoked paired device tokens") }
    }
    fun onSetLinkIncludeLockedVault(include: Boolean) = vidplayerLinkHostServer.setIncludeLockedVault(include)
    fun onStartLinkDiscovery() = vidplayerLinkClient.startDiscovery()
    fun onStopLinkDiscovery() = vidplayerLinkClient.stopDiscovery()

    fun onPairLinkDevice(
        rawUrl: String,
        pin: String,
        onResult: (Result<VidplayerLinkPeer>) -> Unit,
    ) {
        viewModelScope.launch {
            val res = libraryRepository.pairVidplayerLinkDevice(rawUrl, pin)
            res.fold(
                onSuccess = { (source, peer) ->
                    localOverlay.update { it.copy(actionMessage = "Paired with ${source.name} (${source.videoCount} videos)") }
                    onResult(Result.success(peer))
                },
                onFailure = { err ->
                    onResult(Result.failure(err))
                },
            )
        }
    }

    fun onSyncLinkPeer(peer: VidplayerLinkPeer) {
        viewModelScope.launch {
            localOverlay.update { it.copy(isSyncing = true) }
            libraryRepository.syncSource(peer.id).fold(
                onSuccess = { count ->
                    localOverlay.update { it.copy(isSyncing = false, actionMessage = "Synced ${peer.name} ($count videos)") }
                },
                onFailure = { err ->
                    localOverlay.update { it.copy(isSyncing = false, actionMessage = err.message ?: "Could not reach ${peer.name}") }
                },
            )
        }
    }

    fun onUnpairLinkPeer(peer: VidplayerLinkPeer) {
        viewModelScope.launch {
            libraryRepository.removeSource(peer.id)
            localOverlay.update { it.copy(actionMessage = "Unpaired ${peer.name}") }
        }
    }

    suspend fun fetchRemoteLinkState(peer: VidplayerLinkPeer): LinkRemotePlaybackStateDto? =
        vidplayerLinkClient.fetchRemoteState(peer)

    suspend fun sendRemoteLinkCommand(
        peer: VidplayerLinkPeer,
        action: String,
        value: Double?,
    ): LinkRemotePlaybackStateDto? = vidplayerLinkClient.sendRemoteCommand(peer, action, value)

    private fun runBitmapVisualSearch(label: String, bitmap: Bitmap, excludeVideoId: String?) {
        textVectorSearchJob?.cancel()
        explicitVisualSearchJob?.cancel()
        searchFieldState.clearText()
        rawQuery.value = ""
        explicitVisualSearchJob = viewModelScope.launch {
            val savedPath = preferencesRepository.persistSearchHistoryBitmap(bitmap)
            preferencesRepository.recordSearchHistory(
                SearchHistoryEntry(
                    id = "sh_${UUID.randomUUID().toString().take(10)}",
                    kind = SearchHistoryKind.IMAGE,
                    label = label,
                    imagePath = savedPath,
                    createdAtMs = System.currentTimeMillis(),
                ),
            )
            visualSearchRuntime.value = VisualSearchRuntime(
                isSearching = true,
                queryLabel = label,
                queryImageUri = savedPath,
                queryBitmap = bitmap,
                isExplicitVisualQuery = true,
            )
            val hits = visualIndexCoordinator.searchByBitmap(
                bitmap = bitmap,
                activeSourceId = uiState.value.activeSourceId,
                lockedSourceIds = computeLockedSourceIds(),
                excludeVideoId = excludeVideoId,
            )
            visualSearchRuntime.update {
                it.copy(isSearching = false, hits = hits)
            }
        }
    }

    fun onReplaySearchHistory(entry: SearchHistoryEntry) {
        if (uiState.value.viewMode == LibraryViewMode.PLAYLISTS) {
            onSetViewMode(LibraryViewMode.ALL)
        }
        when (entry.kind) {
            SearchHistoryKind.TEXT -> {
                val q = entry.queryText?.trim().orEmpty()
                if (q.isNotEmpty()) {
                    onClearVisualQuery()
                    searchFieldState.setTextAndPlaceCursorAtEnd(q)
                }
            }
            SearchHistoryKind.IMAGE -> {
                val path = entry.imagePath
                if (path.isNullOrBlank() || !java.io.File(path).exists()) {
                    localOverlay.update { it.copy(actionMessage = "Saved image no longer available") }
                    onRemoveSearchHistoryEntry(entry.id)
                    return
                }
                onSearchByImage(
                    uri = Uri.fromFile(java.io.File(path)),
                    label = entry.label,
                    openSheetIfNotReady = true,
                )
            }
            SearchHistoryKind.VIDEO -> {
                val vidId = entry.videoId ?: return
                viewModelScope.launch {
                    val video = libraryRepository.getVideoById(vidId)
                    if (video == null) {
                        localOverlay.update { it.copy(actionMessage = "Video is no longer in your library") }
                        onRemoveSearchHistoryEntry(entry.id)
                    } else {
                        onFindSimilarVideo(video)
                    }
                }
            }
        }
    }

    fun onRemoveSearchHistoryEntry(entryId: String) {
        viewModelScope.launch {
            preferencesRepository.removeSearchHistoryEntry(entryId)
        }
    }

    fun onClearSearchHistory() {
        viewModelScope.launch {
            preferencesRepository.clearSearchHistory()
            localOverlay.update { it.copy(actionMessage = "Search history cleared") }
        }
    }

    fun onClearWatchHistory() {
        viewModelScope.launch {
            libraryRepository.clearWatchHistory()
            localOverlay.update {
                it.copy(
                    historyFilter = HistoryFilter.ALL,
                    actionMessage = "Watch history cleared",
                )
            }
        }
    }

    fun onClearAllHistory() {
        viewModelScope.launch {
            libraryRepository.clearWatchHistory()
            preferencesRepository.clearSearchHistory()
            localOverlay.update {
                it.copy(
                    historyFilter = HistoryFilter.ALL,
                    actionMessage = "Watch and search history cleared",
                )
            }
        }
    }

    fun onCreateSmartCollection(name: String, queryText: String) {
        val cleanQuery = queryText.trim()
        val cleanName = name.trim().ifBlank { cleanQuery }
        if (cleanQuery.isBlank()) return
        viewModelScope.launch {
            val current = uiState.value.smartCollections
            val created = SmartCollection(
                id = "sc_${UUID.randomUUID().toString().take(10)}",
                name = cleanName,
                queryText = cleanQuery,
                createdAtMs = System.currentTimeMillis(),
            )
            preferencesRepository.setSmartCollectionsJson(smartJson.encodeToString(listOf(created) + current))
            localOverlay.update { it.copy(actionMessage = "Saved Smart Collection \"${created.name}\"") }
        }
    }

    fun onDeleteSmartCollection(id: String) {
        viewModelScope.launch {
            val updated = uiState.value.smartCollections.filterNot { it.id == id }
            preferencesRepository.setSmartCollectionsJson(smartJson.encodeToString(updated))
            localOverlay.update { it.copy(actionMessage = "Smart Collection removed") }
        }
    }

    fun onOpenSmartCollection(collection: SmartCollection) {
        if (visualModelState.value.status != VisualModelStatus.READY) {
            localOverlay.update { it.copy(actionMessage = "Download the Smart Search model first") }
            _promptSmartSearchSheet.value = true
            return
        }
        if (visualIndexProgress.value.totalEmbeddings <= 0) {
            localOverlay.update { it.copy(actionMessage = "Index your library in Smart Search first") }
            _promptSmartSearchSheet.value = true
            return
        }
        if (uiState.value.viewMode == LibraryViewMode.PLAYLISTS) {
            onSetViewMode(LibraryViewMode.ALL)
        }
        textVectorSearchJob?.cancel()
        explicitVisualSearchJob?.cancel()
        searchFieldState.clearText()
        rawQuery.value = ""
        explicitVisualSearchJob = viewModelScope.launch {
            visualSearchRuntime.value = VisualSearchRuntime(
                isSearching = true,
                queryLabel = "Smart · ${collection.name}",
                isExplicitVisualQuery = true,
            )
            val hits = visualIndexCoordinator.searchByText(
                query = collection.queryText,
                activeSourceId = uiState.value.activeSourceId,
                lockedSourceIds = computeLockedSourceIds(),
            )
            visualSearchRuntime.update {
                it.copy(isSearching = false, hits = hits)
            }
        }
    }

    fun onClearVisualQuery() {
        textVectorSearchJob?.cancel()
        explicitVisualSearchJob?.cancel()
        visualSearchRuntime.value = VisualSearchRuntime()
    }

    fun onDownloadVisualModel() {
        visualIndexCoordinator.downloadModelAndStartIndexing()
    }

    fun onCancelVisualModelDownload() {
        visualIndexCoordinator.cancelModelDownload()
    }

    fun onDeleteVisualModel() {
        onClearVisualQuery()
        visualIndexCoordinator.deleteModelAndIndex()
    }

    fun onStartVisualIndexing(forceReindex: Boolean) {
        visualIndexCoordinator.scheduleIndexing(
            forceReindex = forceReindex,
            ignoreChargingConstraint = true,
        )
    }

    fun onPauseVisualIndexing() {
        visualIndexCoordinator.pauseIndexing()
    }

    fun onSetVisualIndexDensity(density: VisualIndexDensity) {
        viewModelScope.launch { preferencesRepository.setVisualIndexDensity(density) }
    }

    fun onSetVisualIndexChargingOnly(chargingOnly: Boolean) {
        viewModelScope.launch { preferencesRepository.setVisualIndexChargingOnly(chargingOnly) }
    }

    fun onSetVisualIndexStage2ChargingOnly(chargingOnly: Boolean) {
        viewModelScope.launch { preferencesRepository.setVisualIndexStage2ChargingOnly(chargingOnly) }
    }

    fun onDownloadSpeechPack(packId: SpeechPackId) {
        speechModelManager.schedulePackDownload(packId)
    }

    fun onCancelSpeechPackDownload(packId: SpeechPackId) {
        speechModelManager.cancelPackDownload(packId)
    }

    fun onDeleteSpeechPack(packId: SpeechPackId) {
        speechModelManager.deletePack(packId)
        localOverlay.update { it.copy(actionMessage = "Removed ${packId.displayName}") }
    }

    private fun computeLockedSourceIds(): Set<String> {
        val state = uiState.value
        val unlocked = vaultManager.unlockedSourceIds.value
        return state.sources
            .filter { it.isLocked && it.id !in unlocked }
            .mapTo(HashSet()) { it.id }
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

    fun startPreview(video: VideoItem, startPositionMs: Long? = null) {
        previewController.startPreview(video.id, video.uri, startPositionMs ?: 0L)
    }

    fun beginPreviewScrub() = previewController.beginScrub()

    fun scrubPreview(positionMs: Long) = previewController.scrubTo(positionMs)

    fun endPreviewScrub() = previewController.endScrub()

    fun stopPreview() = previewController.stopPreview()

    fun onClearVideoProgress(videoId: String) {
        viewModelScope.launch {
            libraryRepository.clearProgress(videoId)
        }
    }

    fun scanDuplicates() {
        duplicateScanJob?.cancel()
        duplicateScanJob = viewModelScope.launch {
            val lockedIds = computeLockedSourceIds()
            _duplicatesState.update {
                it.copy(
                    progress = DuplicateScanProgress(
                        isScanning = true,
                        stageLabel = "Loading catalog…",
                    ),
                )
            }
            val allUnlocked = kotlinx.coroutines.withContext(Dispatchers.IO) {
                videoDao.getAll()
                    .map { it.toDomain() }
                    .filter { it.sourceId !in lockedIds }
            }
            val groups = duplicateFinderEngine.scan(allUnlocked) { progress ->
                _duplicatesState.update { it.copy(progress = progress) }
            }
            // Pre-select ONLY 100% verified SHA-256 exact duplicate extras for safety
            val autoSelected = HashSet<String>()
            for (group in groups) {
                if (group.kind == DuplicateMatchKind.EXACT) {
                    val keeper = group.recommendedKeeperId.ifEmpty { group.videos.firstOrNull()?.id.orEmpty() }
                    for (video in group.videos) {
                        if (video.id != keeper) autoSelected.add(video.id)
                    }
                }
            }
            _duplicatesState.update {
                it.copy(
                    groups = groups,
                    progress = DuplicateScanProgress(isScanning = false, stageLabel = "Done", processed = allUnlocked.size, total = allUnlocked.size),
                    selectedIds = autoSelected,
                    hasScanned = true,
                )
            }
        }
    }

    fun onSelectDuplicateFilter(kind: DuplicateMatchKind?) {
        _duplicatesState.update { it.copy(filterKind = kind) }
    }

    fun onToggleDuplicateSelection(videoId: String) {
        _duplicatesState.update { cur ->
            val next = cur.selectedIds.toMutableSet()
            if (!next.add(videoId)) next.remove(videoId)
            cur.copy(selectedIds = next)
        }
    }

    fun onSelectAllExactDuplicates() {
        _duplicatesState.update { cur ->
            val next = cur.selectedIds.toMutableSet()
            for (group in cur.groups) {
                if (group.kind == DuplicateMatchKind.EXACT) {
                    val keeper = group.recommendedKeeperId.ifEmpty { group.videos.firstOrNull()?.id.orEmpty() }
                    for (video in group.videos) {
                        if (video.id != keeper) next.add(video.id)
                    }
                }
            }
            cur.copy(selectedIds = next)
        }
    }

    fun onClearDuplicateSelection() {
        _duplicatesState.update { it.copy(selectedIds = emptySet()) }
    }

    fun onDeleteSelectedDuplicates() {
        val current = _duplicatesState.value
        if (current.selectedIds.isEmpty()) return
        val targets = current.groups
            .flatMap { it.videos }
            .distinctBy { it.id }
            .filter { it.id in current.selectedIds }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val deletedIds = HashSet<String>()
            var freedBytes = 0L
            for (video in targets) {
                if (libraryRepository.deleteVideo(video).isSuccess) {
                    deletedIds.add(video.id)
                    freedBytes += video.sizeBytes.coerceAtLeast(0L)
                }
            }
            if (deletedIds.isNotEmpty()) {
                visualIndexCoordinator.removeVectorsForVideos(deletedIds)
                localOverlay.update {
                    it.copy(
                        actionMessage = "Deleted ${deletedIds.size} duplicate(s) · Freed ${VideoFormats.formatBytes(freedBytes)}",
                    )
                }
            }
            scanDuplicates()
        }
    }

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

    companion object {
        private val smartJson = Json { ignoreUnknownKeys = true }
    }
}

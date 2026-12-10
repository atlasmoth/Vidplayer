package ebuka.vidplayer.feature.library.impl

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import ebuka.vidplayer.core.designsystem.adaptive.FormFactor
import ebuka.vidplayer.core.designsystem.adaptive.rememberAdaptiveMetrics
import ebuka.vidplayer.core.designsystem.components.ExpressiveLazyGridScrollbar
import ebuka.vidplayer.core.designsystem.components.ExpressiveLazyListScrollbar
import ebuka.vidplayer.core.designsystem.components.ExpressiveStatusCard
import ebuka.vidplayer.core.model.FolderEntry
import ebuka.vidplayer.core.model.LibraryLayoutMode
import ebuka.vidplayer.core.model.LibraryViewMode
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.PlaylistItem
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualModelStatus
import org.koin.androidx.compose.koinViewModel
import java.io.File

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(
    initialFolderId: String?,
    onOpenVideo: (video: VideoItem, startPositionMs: Long?) -> Unit,
    onOpenSources: () -> Unit,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val metrics = rememberAdaptiveMetrics()
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val fragmentActivity = remember(context) { context.findFragmentActivity() }
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var showSmartSearchSheet by remember { mutableStateOf(false) }

    val imageSearchPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.onSearchByImage(uri)
        }
    }

    val launchImageSearch: () -> Unit = {
        if (state.visualModelState.status == VisualModelStatus.READY && state.visualIndexProgress.totalEmbeddings > 0) {
            imageSearchPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } else {
            showSmartSearchSheet = true
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.onAddFolder(uri)
    }

    val downloadsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.onAddDownloadsFolder()
    }

    val addDownloads: () -> Unit = {
        if (viewModel.hasDownloadsAccess()) {
            viewModel.onAddDownloadsFolder()
        } else {
            val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_VIDEO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
            downloadsPermissionLauncher.launch(perm)
        }
    }

    LaunchedEffect(initialFolderId) {
        viewModel.applyDeepLinkFolder(initialFolderId)
    }

    LaunchedEffect(state.actionMessage) {
        val msg = state.actionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeActionMessage()
    }

    LaunchedEffect(gridState.isScrollInProgress, listState.isScrollInProgress) {
        if ((gridState.isScrollInProgress || listState.isScrollInProgress) && state.previewState.activeVideoId != null) {
            viewModel.stopPreview()
        }
    }

    DisposableEffect(fragmentActivity, state.isInLockedContext) {
        val window = fragmentActivity?.window
        if (window != null && state.isInLockedContext) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (state.isInLockedContext) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopPreview() }
    }

    BackHandler(enabled = state.visualQueryLabel != null || state.currentFolderPath.isNotEmpty() || state.selectedPlaylist != null) {
        when {
            state.visualQueryLabel != null -> viewModel.onClearVisualQuery()
            state.selectedPlaylist != null -> viewModel.onClosePlaylist()
            state.currentFolderPath.isNotEmpty() -> viewModel.onNavigateUpFolder()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LibraryTopHeader(
                state = state,
                formFactor = metrics.formFactor,
                horizontalPadding = metrics.horizontalPadding,
                onQueryChange = viewModel::onQueryChange,
                onPickImageSearch = launchImageSearch,
                onOpenSmartSearch = { showSmartSearchSheet = true },
                onSelectSource = viewModel::onSelectSource,
                onSetViewMode = viewModel::onSetViewMode,
                onSetLayoutMode = viewModel::onSetLayoutMode,
                onPickFolder = { folderPicker.launch(null) },
                onAddDownloads = addDownloads,
                onSortFieldChange = viewModel::onSortFieldChange,
                onToggleSortDirection = viewModel::onToggleSortDirection,
                onRefresh = viewModel::refresh,
                onOpenSources = onOpenSources,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val activeSourceUnavailable = state.activeSource?.isAvailable == false

            when {
                state.isActiveSourceLocked && state.activeSource != null -> {
                    val lockedSource = state.activeSource!!
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(metrics.horizontalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveStatusCard(
                            icon = Icons.Rounded.Fingerprint,
                            title = "${lockedSource.name} is locked",
                            message = "Authenticate with fingerprint, face, or device PIN to view this folder. Privacy shield is active.",
                            primaryActionLabel = "Unlock folder",
                            onPrimaryAction = {
                                if (fragmentActivity != null) {
                                    viewModel.vaultManager.authenticate(
                                        activity = fragmentActivity,
                                        title = "Unlock ${lockedSource.name}",
                                        subtitle = "Verify your identity to access locked videos",
                                        onSuccess = { viewModel.onUnlockSource(lockedSource.id) },
                                    )
                                } else {
                                    viewModel.onUnlockSource(lockedSource.id)
                                }
                            },
                            secondaryActionLabel = "Switch library",
                            onSecondaryAction = { viewModel.onSelectSource(null) },
                        )
                    }
                }

                state.sources.isEmpty() && !state.isSyncing -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(metrics.horizontalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveStatusCard(
                            icon = Icons.Rounded.CreateNewFolder,
                            title = "Choose a video folder",
                            message = "Pick any directory on your phone, SD card, USB drive, SMB share, WebDAV, or desktop Vids server.",
                            primaryActionLabel = "Pick folder",
                            onPrimaryAction = { folderPicker.launch(null) },
                            secondaryActionLabel = "Sources & Server",
                            onSecondaryAction = onOpenSources,
                        )
                    }
                }

                activeSourceUnavailable && state.videos.isEmpty() && state.viewMode == LibraryViewMode.ALL -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(metrics.horizontalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveStatusCard(
                            icon = Icons.Rounded.FolderOff,
                            title = "Media source unavailable",
                            message = state.errorMessage
                                ?: "\"${state.activeSource?.name}\" is unmounted or unreachable. Reconnect and retry.",
                            primaryActionLabel = "Retry",
                            onPrimaryAction = viewModel::refresh,
                            secondaryActionLabel = "Manage sources",
                            onSecondaryAction = onOpenSources,
                            isError = true,
                        )
                    }
                }

                state.isSyncing && state.videos.isEmpty() && state.subfolders.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            LoadingIndicator(modifier = Modifier.size(56.dp))
                            Text(
                                text = "Scanning library…",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                state.viewMode == LibraryViewMode.PLAYLISTS && state.selectedPlaylist == null -> {
                    PlaylistsOverviewGrid(
                        playlists = state.playlists,
                        horizontalPadding = metrics.horizontalPadding,
                        gridSpacing = metrics.gridSpacing,
                        onCreatePlaylist = { showNewPlaylistDialog = true },
                        onOpenPlaylist = viewModel::onOpenPlaylist,
                        onDeletePlaylist = viewModel::onDeletePlaylist,
                    )
                }

                state.videos.isEmpty() && state.subfolders.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(metrics.horizontalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.visualQueryLabel != null -> ExpressiveStatusCard(
                                icon = Icons.Rounded.ImageSearch,
                                title = if (state.isVectorSearching) "Searching scenes…" else "No matching scenes",
                                message = if (state.isVectorSearching) {
                                    "Comparing embeddings across ${state.visualIndexProgress.totalEmbeddings} indexed keyframes…"
                                } else {
                                    "No indexed videos closely matched \"${state.visualQueryLabel}\"."
                                },
                                primaryActionLabel = "Clear visual search",
                                onPrimaryAction = viewModel::onClearVisualQuery,
                            )
                            state.query.isNotBlank() -> ExpressiveStatusCard(
                                icon = Icons.Rounded.SearchOff,
                                title = "No matches",
                                message = "Nothing in this library matches \"${state.query.trim()}\".",
                                primaryActionLabel = "Clear search",
                                onPrimaryAction = { viewModel.onQueryChange("") },
                            )
                            state.viewMode == LibraryViewMode.FAVORITES -> ExpressiveStatusCard(
                                icon = Icons.Rounded.Favorite,
                                title = "No favorites yet",
                                message = "Tap the menu on any video card to star your favorites for quick access.",
                                primaryActionLabel = "Browse all videos",
                                onPrimaryAction = { viewModel.onSetViewMode(LibraryViewMode.ALL) },
                            )
                            state.selectedPlaylist != null -> ExpressiveStatusCard(
                                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                title = "\"${state.selectedPlaylist!!.name}\" is empty",
                                message = "Tap the ⋮ button on any video card to add it to this playlist.",
                                primaryActionLabel = "Back to playlists",
                                onPrimaryAction = { viewModel.onClosePlaylist() },
                            )
                            else -> ExpressiveStatusCard(
                                icon = Icons.Rounded.VideoLibrary,
                                title = "No videos found",
                                message = "No playable video files were found in this folder.",
                                primaryActionLabel = "Pick another folder",
                                onPrimaryAction = { folderPicker.launch(null) },
                                secondaryActionLabel = "Rescan",
                                onSecondaryAction = viewModel::refresh,
                            )
                        }
                    }
                }

                else -> {
                    if (state.layoutMode == LibraryLayoutMode.GRID) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 1600.dp)
                                .fillMaxSize(),
                        ) {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Adaptive(minSize = metrics.gridMinCardWidth),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding + 10.dp,
                                    top = 12.dp,
                                    bottom = 48.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(metrics.gridSpacing),
                                verticalArrangement = Arrangement.spacedBy(metrics.gridSpacing),
                            ) {
                                if (activeSourceUnavailable) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        OfflineSourceBanner(onRefresh = viewModel::refresh)
                                    }
                                }

                                if (state.visualQueryLabel != null) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        VisualQueryBanner(
                                            label = state.visualQueryLabel!!,
                                            imageUri = state.visualQueryImageUri,
                                            bitmap = state.visualQueryBitmap,
                                            resultCount = state.videos.size,
                                            isSearching = state.isVectorSearching,
                                            onClear = viewModel::onClearVisualQuery,
                                        )
                                    }
                                }

                                if (state.selectedPlaylist != null) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        PlaylistHeaderRow(
                                            name = state.selectedPlaylist!!.name,
                                            count = state.videos.size,
                                            onBack = { viewModel.onClosePlaylist() },
                                        )
                                    }
                                }

                                if (state.viewMode == LibraryViewMode.FOLDERS && state.currentFolderPath.isNotEmpty() && state.query.isBlank()) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        FolderBreadcrumbBar(
                                            currentPath = state.currentFolderPath,
                                            onNavigateRoot = { viewModel.onEnterFolder("") },
                                            onNavigateTo = viewModel::onEnterFolder,
                                        )
                                    }
                                }

                                if (
                                    state.viewMode == LibraryViewMode.ALL &&
                                    state.query.isBlank() &&
                                    state.visualQueryLabel == null &&
                                    state.continueWatching.isNotEmpty()
                                ) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        ContinueWatchingShelf(
                                            videos = state.continueWatching,
                                            progressMap = state.progressMap,
                                            onOpenVideo = { video ->
                                                viewModel.stopPreview()
                                                onOpenVideo(video, null)
                                            },
                                            onEnsureThumbnail = viewModel::ensureThumbnail,
                                        )
                                    }
                                }

                                if (state.subfolders.isNotEmpty()) {
                                    items(
                                        items = state.subfolders,
                                        key = { "folder_${it.path}" },
                                    ) { folder ->
                                        FolderGridCard(
                                            folder = folder,
                                            onClick = { viewModel.onEnterFolder(folder.path) },
                                        )
                                    }
                                }

                                items(
                                    items = state.videos,
                                    key = { it.id },
                                ) { video ->
                                    val progress = state.progressMap[video.id]?.progressFraction() ?: 0f
                                    val isPreviewing = state.previewState.activeVideoId == video.id
                                    val visualHit = state.visualSearchHits[video.id]
                                    VideoGridCard(
                                        video = video,
                                        progressFraction = progress,
                                        isPreviewing = isPreviewing,
                                        previewPlayer = if (isPreviewing) viewModel.previewPlayer else null,
                                        previewState = state.previewState,
                                        visualHit = visualHit,
                                        onOpen = {
                                            viewModel.stopPreview()
                                            val jumpMs = visualHit?.takeIf { it.isVisualMatch && it.matchedTimestampMs > 0L }?.matchedTimestampMs
                                            onOpenVideo(video, jumpMs)
                                        },
                                        onInspect = { viewModel.onInspectVideo(video) },
                                        onToggleFavorite = { viewModel.onToggleFavorite(video) },
                                        onRequestThumbnail = { viewModel.ensureThumbnail(video) },
                                        onStartPreview = { viewModel.startPreview(video) },
                                        onStopPreview = viewModel::stopPreview,
                                        onBeginPreviewScrub = viewModel::beginPreviewScrub,
                                        onScrubPreview = viewModel::scrubPreview,
                                        onEndPreviewScrub = viewModel::endPreviewScrub,
                                    )
                                }

                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        text = "HOVER WITH S PEN OR LONG-PRESS TO PREVIEW · ${state.videos.size} VIDEOS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 18.dp, bottom = 8.dp),
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }

                            ExpressiveLazyGridScrollbar(
                                gridState = gridState,
                                modifier = Modifier.align(Alignment.CenterEnd),
                            )
                        }
                    } else {
                        val detailed = state.layoutMode == LibraryLayoutMode.DETAILED_LIST
                        Box(
                            modifier = Modifier
                                .widthIn(max = 1280.dp)
                                .fillMaxSize(),
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = metrics.horizontalPadding,
                                    end = metrics.horizontalPadding + 12.dp,
                                    top = 12.dp,
                                    bottom = 48.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(if (detailed) 12.dp else 8.dp),
                            ) {
                                if (activeSourceUnavailable) {
                                    item(key = "offline_banner") {
                                        OfflineSourceBanner(onRefresh = viewModel::refresh)
                                    }
                                }

                                if (state.visualQueryLabel != null) {
                                    item(key = "visual_query_banner") {
                                        VisualQueryBanner(
                                            label = state.visualQueryLabel!!,
                                            imageUri = state.visualQueryImageUri,
                                            bitmap = state.visualQueryBitmap,
                                            resultCount = state.videos.size,
                                            isSearching = state.isVectorSearching,
                                            onClear = viewModel::onClearVisualQuery,
                                        )
                                    }
                                }

                                if (state.selectedPlaylist != null) {
                                    item(key = "playlist_header") {
                                        PlaylistHeaderRow(
                                            name = state.selectedPlaylist!!.name,
                                            count = state.videos.size,
                                            onBack = { viewModel.onClosePlaylist() },
                                        )
                                    }
                                }

                                if (state.viewMode == LibraryViewMode.FOLDERS && state.currentFolderPath.isNotEmpty() && state.query.isBlank()) {
                                    item(key = "folder_crumbs") {
                                        FolderBreadcrumbBar(
                                            currentPath = state.currentFolderPath,
                                            onNavigateRoot = { viewModel.onEnterFolder("") },
                                            onNavigateTo = viewModel::onEnterFolder,
                                        )
                                    }
                                }

                                if (
                                    state.viewMode == LibraryViewMode.ALL &&
                                    state.query.isBlank() &&
                                    state.visualQueryLabel == null &&
                                    state.continueWatching.isNotEmpty()
                                ) {
                                    item(key = "continue_watching") {
                                        ContinueWatchingShelf(
                                            videos = state.continueWatching,
                                            progressMap = state.progressMap,
                                            onOpenVideo = { video ->
                                                viewModel.stopPreview()
                                                onOpenVideo(video, null)
                                            },
                                            onEnsureThumbnail = viewModel::ensureThumbnail,
                                        )
                                    }
                                }

                                if (state.subfolders.isNotEmpty()) {
                                    items(
                                        items = state.subfolders,
                                        key = { "folder_row_${it.path}" },
                                    ) { folder ->
                                        FolderListRow(
                                            folder = folder,
                                            onClick = { viewModel.onEnterFolder(folder.path) },
                                        )
                                    }
                                }

                                items(
                                    items = state.videos,
                                    key = { it.id },
                                ) { video ->
                                    val progress = state.progressMap[video.id]?.progressFraction() ?: 0f
                                    val isPreviewing = state.previewState.activeVideoId == video.id
                                    val visualHit = state.visualSearchHits[video.id]
                                    VideoListRow(
                                        video = video,
                                        progressFraction = progress,
                                        detailed = detailed,
                                        isCompactScreen = metrics.formFactor == FormFactor.COMPACT,
                                        isPreviewing = isPreviewing,
                                        previewPlayer = if (isPreviewing) viewModel.previewPlayer else null,
                                        previewState = state.previewState,
                                        visualHit = visualHit,
                                        onOpen = {
                                            viewModel.stopPreview()
                                            val jumpMs = visualHit?.takeIf { it.isVisualMatch && it.matchedTimestampMs > 0L }?.matchedTimestampMs
                                            onOpenVideo(video, jumpMs)
                                        },
                                        onInspect = { viewModel.onInspectVideo(video) },
                                        onToggleFavorite = { viewModel.onToggleFavorite(video) },
                                        onRequestThumbnail = { viewModel.ensureThumbnail(video) },
                                        onStartPreview = { viewModel.startPreview(video) },
                                        onStopPreview = viewModel::stopPreview,
                                        onBeginPreviewScrub = viewModel::beginPreviewScrub,
                                        onScrubPreview = viewModel::scrubPreview,
                                        onEndPreviewScrub = viewModel::endPreviewScrub,
                                    )
                                }

                                item(key = "list_footer") {
                                    Text(
                                        text = "HOVER WITH S PEN OR LONG-PRESS TO PREVIEW · ${state.videos.size} VIDEOS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 18.dp, bottom = 8.dp),
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }

                            ExpressiveLazyListScrollbar(
                                listState = listState,
                                modifier = Modifier.align(Alignment.CenterEnd),
                            )
                        }
                    }
                }
            }
        }
    }

    val inspected = state.inspectedVideo
    if (inspected != null) {
        MediaInfoSheet(
            video = inspected,
            techInfo = state.inspectedTechInfo,
            isInspecting = state.isInspectingTech,
            playlists = state.playlists,
            activePlaylistId = state.selectedPlaylist?.id,
            onToggleFavorite = { viewModel.onToggleFavorite(inspected) },
            onFindSimilar = if (state.visualModelState.status == VisualModelStatus.READY && state.visualIndexProgress.totalEmbeddings > 0) {
                { viewModel.onFindSimilarVideo(inspected) }
            } else null,
            onAddToPlaylist = { plId, plName -> viewModel.onAddToPlaylist(plId, plName, inspected.id) },
            onCreatePlaylistWithVideo = { plName -> viewModel.onCreatePlaylist(plName, inspected.id) },
            onRemoveFromCurrentPlaylist = state.selectedPlaylist?.let { pl ->
                { viewModel.onRemoveFromPlaylist(pl.id, inspected.id) }
            },
            onRename = { newTitle -> viewModel.onRenameVideo(inspected, newTitle) },
            onDelete = { viewModel.onDeleteVideo(inspected) },
            onDismiss = viewModel::onCloseInspect,
        )
    }

    if (showSmartSearchSheet) {
        SmartSearchSheet(
            modelState = state.visualModelState,
            indexProgress = state.visualIndexProgress,
            density = state.visualIndexDensity,
            chargingOnly = state.visualIndexChargingOnly,
            onDownloadModel = viewModel::onDownloadVisualModel,
            onCancelDownload = viewModel::onCancelVisualModelDownload,
            onDeleteModel = viewModel::onDeleteVisualModel,
            onStartIndexing = viewModel::onStartVisualIndexing,
            onPauseIndexing = viewModel::onPauseVisualIndexing,
            onSelectDensity = viewModel::onSetVisualIndexDensity,
            onToggleChargingOnly = viewModel::onSetVisualIndexChargingOnly,
            onPickImageSearch = launchImageSearch,
            onDismiss = { showSmartSearchSheet = false },
        )
    }

    if (showNewPlaylistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewPlaylistDialog = false },
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.onCreatePlaylist(name)
                        showNewPlaylistDialog = false
                    },
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewPlaylistDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun VisualQueryBanner(
    label: String,
    imageUri: String?,
    bitmap: android.graphics.Bitmap?,
    resultCount: Int,
    isSearching: Boolean,
    onClear: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 60.dp, height = 38.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else if (!imageUri.isNullOrBlank()) {
                val model = remember(imageUri) {
                    if (imageUri.startsWith("content://") || imageUri.startsWith("http")) imageUri else File(imageUri)
                }
                AsyncImage(
                    model = model,
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 60.dp, height = 38.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isSearching) "Searching visual embeddings…" else "$resultCount matching scenes · tap to jump to timestamp",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSearching) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            FilledTonalIconButton(
                onClick = onClear,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear visual search", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun OfflineSourceBanner(onRefresh: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Source offline — showing cached items",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRefresh) {
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = "Retry",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun PlaylistHeaderRow(
    name: String,
    count: Int,
    onBack: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FilledTonalIconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to playlists")
        }
        Column {
            Text(text = name, style = MaterialTheme.typography.titleLarge)
            Text(
                text = "$count videos",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FolderListRow(
    folder: FolderEntry,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${folder.videoCount} videos",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ContinueWatchingShelf(
    videos: List<VideoItem>,
    progressMap: Map<String, ebuka.vidplayer.core.model.PlaybackProgress>,
    onOpenVideo: (VideoItem) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "CONTINUE WATCHING",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items = videos, key = { "cw_${it.id}" }) { video ->
                LaunchedEffect(video.id, video.thumbnailPath) {
                    if (video.thumbnailPath == null) onEnsureThumbnail(video)
                }
                val prog = progressMap[video.id]
                val fraction = prog?.progressFraction() ?: 0f
                val remainingMs = if (prog != null && prog.durationMs > prog.positionMs) {
                    prog.durationMs - prog.positionMs
                } else 0L

                Surface(
                    onClick = { onOpenVideo(video) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.width(228.dp),
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(Color(0xFF101922)),
                        ) {
                            val thumbModel = remember(video.thumbnailPath) {
                                val p = video.thumbnailPath ?: return@remember null
                                if (p.startsWith("http://") || p.startsWith("https://")) p else File(p)
                            }
                            if (thumbModel != null) {
                                AsyncImage(
                                    model = thumbModel,
                                    contentDescription = video.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color(0xBB000000)),
                                        ),
                                    ),
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(34.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                }
                            }
                            if (remainingMs > 0L) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xC005080C),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp),
                                ) {
                                    Text(
                                        text = "${VideoFormats.formatDurationMs(remainingMs)} left",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(3.5.dp)
                                    .background(Color(0x88000000)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(3.5.dp)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
                        Text(
                            text = video.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderBreadcrumbBar(
    currentPath: String,
    onNavigateRoot: () -> Unit,
    onNavigateTo: (String) -> Unit,
) {
    val segments = remember(currentPath) { currentPath.split('/').filter { it.isNotBlank() } }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = false,
            onClick = onNavigateRoot,
            label = { Text("Root") },
            leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) },
        )
        segments.forEachIndexed { index, segment ->
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            val fullPath = segments.take(index + 1).joinToString("/")
            FilterChip(
                selected = index == segments.lastIndex,
                onClick = { onNavigateTo(fullPath) },
                label = { Text(segment, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
private fun FolderGridCard(
    folder: FolderEntry,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                val thumbModel = remember(folder.previewThumbnailPath) {
                    val p = folder.previewThumbnailPath ?: return@remember null
                    if (p.startsWith("http://") || p.startsWith("https://")) p else File(p)
                }
                if (thumbModel != null) {
                    AsyncImage(
                        model = thumbModel,
                        contentDescription = folder.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x8805080C)),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(44.dp),
                )
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = Color(0xC005080C),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                ) {
                    Text(
                        text = "${folder.videoCount} videos",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun PlaylistsOverviewGrid(
    playlists: List<PlaylistItem>,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    gridSpacing: androidx.compose.ui.unit.Dp,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 260.dp),
        modifier = Modifier
            .widthIn(max = 1600.dp)
            .fillMaxSize(),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = 14.dp,
            bottom = 48.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(gridSpacing),
        verticalArrangement = Arrangement.spacedBy(gridSpacing),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "PLAYLISTS (${playlists.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                FilledTonalButton(
                    onClick = onCreatePlaylist,
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New playlist")
                }
            }
        }

        if (playlists.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ExpressiveStatusCard(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    title = "Create your first playlist",
                    message = "Group videos across folders, USB drives, and servers into custom queues.",
                    primaryActionLabel = "New playlist",
                    onPrimaryAction = onCreatePlaylist,
                )
            }
        } else {
            items(items = playlists, key = { it.id }) { pl ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable { onOpenPlaylist(pl.id) },
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pl.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${pl.videoCount} videos",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete playlist",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LibraryTopHeader(
    state: LibraryUiState,
    formFactor: FormFactor,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    onQueryChange: (String) -> Unit,
    onPickImageSearch: () -> Unit,
    onOpenSmartSearch: () -> Unit,
    onSelectSource: (String?) -> Unit,
    onSetViewMode: (LibraryViewMode) -> Unit,
    onSetLayoutMode: (LibraryLayoutMode) -> Unit,
    onPickFolder: () -> Unit,
    onAddDownloads: () -> Unit,
    onSortFieldChange: (SortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSources: () -> Unit,
) {
    val visualSearchReady = state.visualModelState.status == VisualModelStatus.READY
    val visualBusy = state.visualModelState.status == VisualModelStatus.DOWNLOADING || state.visualIndexProgress.isRunning
    Surface(
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding(),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (formFactor == FormFactor.EXPANDED) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 1600.dp)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        BrandAndSourceSelector(
                            state = state,
                            onSelectSource = onSelectSource,
                            onPickFolder = onPickFolder,
                            onAddDownloads = onAddDownloads,
                            onOpenSources = onOpenSources,
                            modifier = Modifier.weight(1f),
                        )
                        ExpressiveSearchField(
                            query = state.query,
                            isVectorSearching = state.isVectorSearching,
                            visualSearchReady = visualSearchReady,
                            onQueryChange = onQueryChange,
                            onPickImageSearch = onPickImageSearch,
                            modifier = Modifier.width(320.dp),
                        )
                        ExpressiveSortSplitButton(
                            sortField = state.sortField,
                            sortDirection = state.sortDirection,
                            onSelectField = onSortFieldChange,
                            onToggleDirection = onToggleSortDirection,
                        )
                        HeaderUtilityActions(
                            isSyncing = state.isSyncing,
                            visualSearchReady = visualSearchReady,
                            visualBusy = visualBusy,
                            onOpenSmartSearch = onOpenSmartSearch,
                            onRefresh = onRefresh,
                            onOpenSources = onOpenSources,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BrandAndSourceSelector(
                                state = state,
                                onSelectSource = onSelectSource,
                                onPickFolder = onPickFolder,
                                onAddDownloads = onAddDownloads,
                                onOpenSources = onOpenSources,
                                modifier = Modifier.weight(1f),
                            )
                            HeaderUtilityActions(
                                isSyncing = state.isSyncing,
                                visualSearchReady = visualSearchReady,
                                visualBusy = visualBusy,
                                onOpenSmartSearch = onOpenSmartSearch,
                                onRefresh = onRefresh,
                                onOpenSources = onOpenSources,
                            )
                        }

                        if (formFactor == FormFactor.MEDIUM) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ExpressiveSearchField(
                                    query = state.query,
                                    isVectorSearching = state.isVectorSearching,
                                    visualSearchReady = visualSearchReady,
                                    onQueryChange = onQueryChange,
                                    onPickImageSearch = onPickImageSearch,
                                    modifier = Modifier.weight(1f),
                                )
                                ExpressiveSortSplitButton(
                                    sortField = state.sortField,
                                    sortDirection = state.sortDirection,
                                    onSelectField = onSortFieldChange,
                                    onToggleDirection = onToggleSortDirection,
                                )
                            }
                        } else {
                            ExpressiveSearchField(
                                query = state.query,
                                isVectorSearching = state.isVectorSearching,
                                visualSearchReady = visualSearchReady,
                                onQueryChange = onQueryChange,
                                onPickImageSearch = onPickImageSearch,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (state.isSyncing) "Syncing…" else "${state.videos.size} videos",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                ExpressiveSortSplitButton(
                                    sortField = state.sortField,
                                    sortDirection = state.sortDirection,
                                    onSelectField = onSortFieldChange,
                                    onToggleDirection = onToggleSortDirection,
                                )
                            }
                        }
                    }
                }
            }

            if (state.sources.isNotEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 1600.dp)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LibraryViewMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.viewMode == mode,
                                    onClick = { onSetViewMode(mode) },
                                    label = { Text(mode.label) },
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        LayoutModeSwitcher(
                            selected = state.layoutMode,
                            onSelect = onSetLayoutMode,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun LayoutModeSwitcher(
    selected: LibraryLayoutMode,
    onSelect: (LibraryLayoutMode) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LibraryLayoutMode.entries.forEach { mode ->
                val isSelected = selected == mode
                val icon = when (mode) {
                    LibraryLayoutMode.GRID -> Icons.Rounded.GridView
                    LibraryLayoutMode.LIST -> Icons.AutoMirrored.Rounded.ViewList
                    LibraryLayoutMode.DETAILED_LIST -> Icons.Rounded.ViewAgenda
                }
                Surface(
                    onClick = { onSelect(mode) },
                    shape = CircleShape,
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = "${mode.label} view",
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BrandAndSourceSelector(
    state: LibraryUiState,
    onSelectSource: (String?) -> Unit,
    onPickFolder: () -> Unit,
    onAddDownloads: () -> Unit,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val activeLabel = state.activeSource?.name
        ?: if (state.sources.isEmpty()) "No folder" else "All libraries"

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = "VIDPLAYER",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Box {
                Surface(
                    onClick = { menuExpanded = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val icon = when {
                            state.activeSource?.isLocked == true -> Icons.Rounded.Lock
                            state.activeSource?.type == MediaSourceType.EXTERNAL_STORAGE -> Icons.Rounded.SdStorage
                            state.activeSource?.type == MediaSourceType.FILESYSTEM_FOLDER ->
                                if (state.activeSource.name.equals("Downloads", ignoreCase = true)) Icons.Rounded.Download
                                else Icons.Rounded.FolderOpen
                            state.activeSource?.type == MediaSourceType.VIDS_SERVER -> Icons.Rounded.Dns
                            state.activeSource?.type == MediaSourceType.SMB_SHARE -> Icons.Rounded.Lan
                            state.activeSource?.type == MediaSourceType.WEBDAV_SERVER -> Icons.Rounded.Cloud
                            else -> Icons.Rounded.Folder
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = activeLabel,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp),
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Switch library",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    if (state.sources.size > 1) {
                        DropdownMenuItem(
                            text = { Text("All libraries") },
                            leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                            trailingIcon = {
                                if (state.activeSourceId == null) {
                                    Icon(Icons.Rounded.Check, contentDescription = null)
                                }
                            },
                            onClick = {
                                menuExpanded = false
                                onSelectSource(null)
                            },
                        )
                    }
                    state.sources.forEach { source: MediaSource ->
                        val icon = when {
                            source.isLocked -> Icons.Rounded.Lock
                            source.type == MediaSourceType.EXTERNAL_STORAGE -> Icons.Rounded.SdStorage
                            source.type == MediaSourceType.FILESYSTEM_FOLDER ->
                                if (source.name.equals("Downloads", ignoreCase = true)) Icons.Rounded.Download
                                else Icons.Rounded.FolderOpen
                            source.type == MediaSourceType.VIDS_SERVER -> Icons.Rounded.Dns
                            source.type == MediaSourceType.SMB_SHARE -> Icons.Rounded.Lan
                            source.type == MediaSourceType.WEBDAV_SERVER -> Icons.Rounded.Cloud
                            else -> Icons.Rounded.Folder
                        }
                        DropdownMenuItem(
                            text = { Text("${source.name} (${source.videoCount})") },
                            leadingIcon = { Icon(icon, contentDescription = null) },
                            trailingIcon = {
                                if (state.activeSourceId == source.id) {
                                    Icon(Icons.Rounded.Check, contentDescription = null)
                                }
                            },
                            onClick = {
                                menuExpanded = false
                                onSelectSource(source.id)
                            },
                        )
                    }
                    if (state.sources.isNotEmpty()) {
                        HorizontalDivider()
                    }
                    DropdownMenuItem(
                        text = { Text("Add Downloads folder") },
                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddDownloads()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Add folder (USB / SD / Internal)") },
                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onPickFolder()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Manage sources & settings") },
                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenSources()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeaderUtilityActions(
    isSyncing: Boolean,
    visualSearchReady: Boolean,
    visualBusy: Boolean,
    onOpenSmartSearch: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSources: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(onClick = onOpenSmartSearch) {
            if (visualBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Smart Visual Search",
                    tint = if (visualSearchReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        if (isSyncing) {
            LoadingIndicator(modifier = Modifier.size(32.dp))
        } else {
            FilledTonalIconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh library")
            }
        }
        FilledTonalIconButton(onClick = onOpenSources) {
            Icon(Icons.Rounded.Tune, contentDescription = "Sources & Settings")
        }
    }
}

@Composable
private fun ExpressiveSearchField(
    query: String,
    isVectorSearching: Boolean,
    visualSearchReady: Boolean,
    onQueryChange: (String) -> Unit,
    onPickImageSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.height(44.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = if (visualSearchReady) "Search titles or scenes…" else "Search titles…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (isVectorSearching) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            IconButton(
                onClick = onPickImageSearch,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ImageSearch,
                    contentDescription = "Search by image",
                    tint = if (visualSearchReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveSortSplitButton(
    sortField: SortField,
    sortDirection: SortDirection,
    onSelectField: (SortField) -> Unit,
    onToggleDirection: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        label = "sortChevron",
    )

    Box {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.TonalLeadingButton(onClick = onToggleDirection) {
                    Icon(
                        imageVector = if (sortDirection == SortDirection.DESC) {
                            Icons.Rounded.ArrowDownward
                        } else {
                            Icons.Rounded.ArrowUpward
                        },
                        contentDescription = null,
                        modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize),
                    )
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(
                        text = sortField.directionLabel(sortDirection),
                        maxLines = 1,
                    )
                }
            },
            trailingButton = {
                SplitButtonDefaults.TonalTrailingButton(
                    checked = menuExpanded,
                    onCheckedChange = { menuExpanded = it },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Choose sort field",
                        modifier = Modifier
                            .size(SplitButtonDefaults.TrailingIconSize)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            },
        )

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            SortField.entries.forEach { field ->
                DropdownMenuItem(
                    text = { Text(field.label) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null) },
                    trailingIcon = {
                        if (field == sortField) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                        }
                    },
                    onClick = {
                        menuExpanded = false
                        onSelectField(field)
                    },
                )
            }
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

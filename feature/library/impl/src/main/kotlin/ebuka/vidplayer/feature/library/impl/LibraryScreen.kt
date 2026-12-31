package ebuka.vidplayer.feature.library.impl

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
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
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import ebuka.vidplayer.core.designsystem.adaptive.FormFactor
import ebuka.vidplayer.core.designsystem.adaptive.rememberAdaptiveMetrics
import ebuka.vidplayer.core.designsystem.components.ExpressiveFolderBrowserDialog
import ebuka.vidplayer.core.designsystem.components.ExpressiveLazyGridScrollbar
import ebuka.vidplayer.core.designsystem.components.ExpressiveLazyListScrollbar
import ebuka.vidplayer.core.designsystem.components.ExpressiveScrollToTopFab
import ebuka.vidplayer.core.designsystem.components.ExpressiveStatusCard
import ebuka.vidplayer.core.designsystem.components.FolderBrowserEntry
import ebuka.vidplayer.core.model.FolderEntry
import ebuka.vidplayer.core.model.LibraryLayoutMode
import ebuka.vidplayer.core.model.LibraryViewMode
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.PlaylistItem
import ebuka.vidplayer.core.model.SearchHistoryEntry
import ebuka.vidplayer.core.model.SearchHistoryKind
import ebuka.vidplayer.core.model.SmartCollection
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualModelStatus
import ebuka.vidplayer.core.navigation.VidplayerTransitionKeys
import ebuka.vidplayer.core.navigation.VidplayerTransitionOrigins
import ebuka.vidplayer.core.navigation.vidplayerSharedBounds
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.io.File

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(
    initialFolderId: String?,
    onOpenVideo: (video: VideoItem, startPositionMs: Long?, transitionOrigin: String?) -> Unit,
    onOpenSources: () -> Unit,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val visualModelState by viewModel.visualModelState.collectAsStateWithLifecycle()
    val visualIndexProgress by viewModel.visualIndexProgress.collectAsStateWithLifecycle()
    val speechPacks by viewModel.speechPacks.collectAsStateWithLifecycle()
    val duplicatesState by viewModel.duplicatesState.collectAsStateWithLifecycle()
    val linkHostState by viewModel.linkHostState.collectAsStateWithLifecycle()
    val pairedLinkPeers by viewModel.pairedLinkPeers.collectAsStateWithLifecycle()
    val discoveredLinkDevices by viewModel.discoveredLinkDevices.collectAsStateWithLifecycle()
    val promptSmartSearchSheet by viewModel.promptSmartSearchSheet.collectAsStateWithLifecycle()
    val metrics = rememberAdaptiveMetrics()
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val fragmentActivity = remember(context) { context.findFragmentActivity() }
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var newSmartCollectionSeedQuery by remember { mutableStateOf<String?>(null) }
    var pendingClearHistoryAction by remember { mutableStateOf<ClearHistoryAction?>(null) }
    var showSmartSearchSheet by remember { mutableStateOf(false) }
    var showDuplicatesSheet by remember { mutableStateOf(false) }
    var showLinkSheet by remember { mutableStateOf(false) }
    var showRecentlyWatchedSidebar by remember { mutableStateOf(false) }
    var showFolderBrowserDialog by rememberSaveable { mutableStateOf(false) }
    var pendingOpenFolderBrowser by rememberSaveable { mutableStateOf(false) }
    var quickDirectories by remember { mutableStateOf(viewModel.quickDirectories()) }

    val useNavigationRail = metrics.formFactor != FormFactor.COMPACT
    val railState = rememberWideNavigationRailState(initialValue = WideNavigationRailValue.Collapsed)

    val imageSearchPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.onSearchByImage(uri)
        }
    }

    val launchImageSearch: () -> Unit = {
        if (
            viewModel.isActiveSourceRemotePeer() ||
            (visualModelState.status == VisualModelStatus.READY && visualIndexProgress.totalEmbeddings > 0)
        ) {
            imageSearchPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } else {
            showSmartSearchSheet = true
        }
    }

    LaunchedEffect(promptSmartSearchSheet) {
        if (promptSmartSearchSheet) {
            showSmartSearchSheet = true
            viewModel.consumePromptSmartSearchSheet()
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.onAddFolder(uri)
    }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted && pendingOpenFolderBrowser) {
            pendingOpenFolderBrowser = false
            quickDirectories = viewModel.quickDirectories()
            showFolderBrowserDialog = true
        } else {
            pendingOpenFolderBrowser = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && pendingOpenFolderBrowser) {
                pendingOpenFolderBrowser = false
                if (viewModel.hasAllFilesAccess()) {
                    quickDirectories = viewModel.quickDirectories()
                    showFolderBrowserDialog = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestAddFolder: () -> Unit = {
        if (viewModel.hasAllFilesAccess()) {
            quickDirectories = viewModel.quickDirectories()
            showFolderBrowserDialog = true
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pendingOpenFolderBrowser = true
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { context.startActivity(intent) }.onFailure {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            pendingOpenFolderBrowser = true
            storagePermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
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

    LaunchedEffect(state.hasSubfolders, state.viewMode, state.isSyncing, state.sources.isNotEmpty()) {
        if (
            state.sources.isNotEmpty() &&
            !state.isSyncing &&
            !state.hasSubfolders &&
            state.viewMode == LibraryViewMode.FOLDERS
        ) {
            viewModel.onSetViewMode(LibraryViewMode.ALL)
        }
    }

    val visibleViewModes = remember(state.hasSubfolders) {
        LibraryViewMode.entries.filter { it != LibraryViewMode.FOLDERS || state.hasSubfolders }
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

    BackHandler(
        enabled = showRecentlyWatchedSidebar ||
            state.visualQueryLabel != null ||
            state.currentFolderPath.isNotEmpty() ||
            state.selectedPlaylist != null,
    ) {
        when {
            showRecentlyWatchedSidebar -> showRecentlyWatchedSidebar = false
            state.visualQueryLabel != null -> viewModel.onClearVisualQuery()
            state.selectedPlaylist != null -> viewModel.onClosePlaylist()
            state.currentFolderPath.isNotEmpty() -> viewModel.onNavigateUpFolder()
        }
    }

    val visualSearchReady = visualModelState.status == VisualModelStatus.READY
    val visualBusy = visualModelState.status == VisualModelStatus.DOWNLOADING || visualIndexProgress.isRunning

    Box(modifier = Modifier.fillMaxSize()) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (useNavigationRail) {
            WideNavigationRail(
                state = railState,
                colors = WideNavigationRailDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                header = {
                    val isExpanded = railState.targetValue == WideNavigationRailValue.Expanded
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = if (isExpanded) Alignment.Start else Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        if (isExpanded) railState.collapse() else railState.expand()
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = if (isExpanded) Icons.AutoMirrored.Rounded.MenuOpen else Icons.Rounded.Menu,
                                    contentDescription = if (isExpanded) "Collapse rail" else "Expand rail",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isExpanded) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(MaterialShapes.Cookie9Sided.toShape())
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        text = "Vidplayer",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        FloatingActionButton(
                            onClick = requestAddFolder,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                            shape = RoundedCornerShape(18.dp),
                            modifier = if (isExpanded) Modifier.fillMaxWidth().height(52.dp) else Modifier.size(52.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = if (isExpanded) 16.dp else 0.dp),
                            ) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Add folder")
                                if (isExpanded) {
                                    Text(
                                        text = "Add folder",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                },
            ) {
                val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
                visibleViewModes.forEach { mode ->
                    WideNavigationRailItem(
                        railExpanded = railExpanded,
                        selected = state.viewMode == mode,
                        onClick = { viewModel.onSetViewMode(mode) },
                        icon = {
                            Icon(
                                imageVector = mode.navIcon(),
                                contentDescription = mode.label,
                            )
                        },
                        label = { Text(mode.label) },
                    )
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(12.dp))

                WideNavigationRailItem(
                    railExpanded = railExpanded,
                    selected = showSmartSearchSheet || state.visualQueryLabel != null,
                    onClick = { showSmartSearchSheet = true },
                    icon = {
                        if (visualBusy) {
                            CircularWavyProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Smart Search",
                                tint = if (visualSearchReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    label = { Text("Smart AI") },
                )

                WideNavigationRailItem(
                    railExpanded = railExpanded,
                    selected = showDuplicatesSheet,
                    onClick = { showDuplicatesSheet = true },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.FileCopy,
                            contentDescription = "Duplicates",
                        )
                    },
                    label = { Text("Duplicates") },
                )

                WideNavigationRailItem(
                    railExpanded = railExpanded,
                    selected = showLinkSheet,
                    onClick = { showLinkSheet = true },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Lan,
                            contentDescription = "Vidplayer Link",
                            tint = if (linkHostState.isRunning) {
                                Color(0xFF81C784)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    },
                    label = { Text("Link") },
                )

                WideNavigationRailItem(
                    railExpanded = railExpanded,
                    selected = false,
                    onClick = onOpenSources,
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Sources & Settings",
                        )
                    },
                    label = { Text("Sources") },
                )
            }
        }

        Scaffold(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                LibraryTopHeader(
                    state = state,
                    searchFieldState = viewModel.searchFieldState,
                    visualSearchReady = visualSearchReady,
                    visualBusy = visualBusy,
                    formFactor = metrics.formFactor,
                    horizontalPadding = metrics.horizontalPadding,
                    useNavigationRail = useNavigationRail,
                    onPickImageSearch = launchImageSearch,
                    onPinSmartCollection = { query -> newSmartCollectionSeedQuery = query },
                    onReplaySearchHistory = viewModel::onReplaySearchHistory,
                    onRemoveSearchHistory = viewModel::onRemoveSearchHistoryEntry,
                    onClearSearchHistory = viewModel::onClearSearchHistory,
                    onOpenSmartSearch = { showSmartSearchSheet = true },
                    onOpenDuplicates = { showDuplicatesSheet = true },
                    onOpenLink = { showLinkSheet = true },
                    linkHostRunning = linkHostState.isRunning,
                    onSelectSource = viewModel::onSelectSource,
                    onSetLayoutMode = viewModel::onSetLayoutMode,
                    onAddFolder = requestAddFolder,
                    onSortFieldChange = viewModel::onSortFieldChange,
                    onToggleSortDirection = viewModel::onToggleSortDirection,
                    onRefresh = viewModel::refresh,
                    onOpenSources = onOpenSources,
                )
            },
            bottomBar = {
                if (!useNavigationRail && state.sources.isNotEmpty()) {
                    ShortNavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        visibleViewModes.forEach { mode ->
                            ShortNavigationBarItem(
                                selected = state.viewMode == mode,
                                onClick = { viewModel.onSetViewMode(mode) },
                                icon = { Icon(mode.navIcon(), contentDescription = mode.label) },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                }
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
                                message = "Pick any folder on internal storage, Downloads, SD card, or USB OTG, or connect a network server.",
                                primaryActionLabel = "Add folder",
                                onPrimaryAction = requestAddFolder,
                                secondaryActionLabel = "Manage sources",
                                onSecondaryAction = onOpenSources,
                            )
                        }
                    }

                    activeSourceUnavailable && state.videos.isEmpty() && state.subfolders.isEmpty() -> {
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
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                LoadingIndicator(modifier = Modifier.size(64.dp))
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
                            smartCollections = state.smartCollections,
                            horizontalPadding = metrics.horizontalPadding,
                            gridSpacing = metrics.gridSpacing,
                            onCreatePlaylist = { showNewPlaylistDialog = true },
                            onOpenPlaylist = viewModel::onOpenPlaylist,
                            onDeletePlaylist = viewModel::onDeletePlaylist,
                            onCreateSmartCollection = { newSmartCollectionSeedQuery = "" },
                            onOpenSmartCollection = viewModel::onOpenSmartCollection,
                            onDeleteSmartCollection = viewModel::onDeleteSmartCollection,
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
                                        "Comparing embeddings across ${visualIndexProgress.totalEmbeddings} indexed keyframes…"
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
                                    onPrimaryAction = viewModel::onClearSearch,
                                )
                                state.viewMode == LibraryViewMode.HISTORY && state.historyFilter == HistoryFilter.IN_PROGRESS -> ExpressiveStatusCard(
                                    icon = Icons.Rounded.History,
                                    title = "No videos in progress",
                                    message = "All videos in your watch history are finished.",
                                    primaryActionLabel = "Show all history",
                                    onPrimaryAction = { viewModel.onSetHistoryFilter(HistoryFilter.ALL) },
                                )
                                state.viewMode == LibraryViewMode.HISTORY -> ExpressiveStatusCard(
                                    icon = Icons.Rounded.History,
                                    title = "No watch history yet",
                                    message = "Videos you start or finish watching will appear here so you can jump right back in.",
                                    primaryActionLabel = "Browse all videos",
                                    onPrimaryAction = { viewModel.onSetViewMode(LibraryViewMode.ALL) },
                                    secondaryActionLabel = if (state.searchHistory.isNotEmpty()) "Clear search history" else null,
                                    onSecondaryAction = if (state.searchHistory.isNotEmpty()) {
                                        { pendingClearHistoryAction = ClearHistoryAction.SEARCH_ONLY }
                                    } else {
                                        null
                                    },
                                )
                                state.viewMode == LibraryViewMode.FAVORITES -> ExpressiveStatusCard(
                                    icon = Icons.Rounded.Favorite,
                                    title = "No favorites yet",
                                    message = "Tap the menu on any video card to star your favorites for instant access.",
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
                                    .widthIn(max = 1680.dp)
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
                                        bottom = 56.dp,
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(metrics.gridSpacing),
                                    verticalArrangement = Arrangement.spacedBy(metrics.gridSpacing + 4.dp),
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
                                        state.viewMode == LibraryViewMode.HISTORY &&
                                        state.query.isBlank() &&
                                        state.visualQueryLabel == null
                                    ) {
                                        item(span = { GridItemSpan(maxLineSpan) }) {
                                            HistoryHeaderBar(
                                                totalCount = state.videos.size,
                                                inProgressCount = state.continueWatching.size,
                                                selectedFilter = state.historyFilter,
                                                hasWatchHistory = state.recentlyWatched.isNotEmpty() || state.continueWatching.isNotEmpty(),
                                                hasSearchHistory = state.searchHistory.isNotEmpty(),
                                                onSelectFilter = viewModel::onSetHistoryFilter,
                                                onRequestClear = { pendingClearHistoryAction = it },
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
                                        val jumpMs = visualHit?.takeIf { it.isVisualMatch && it.matchedTimestampMs > 0L }?.matchedTimestampMs
                                        VideoGridCard(
                                            video = video,
                                            progressFraction = progress,
                                            isPreviewing = isPreviewing,
                                            previewPlayer = if (isPreviewing) viewModel.previewPlayer else null,
                                            previewState = state.previewState,
                                            visualHit = visualHit,
                                            onOpen = {
                                                viewModel.stopPreview()
                                                onOpenVideo(video, jumpMs, VidplayerTransitionOrigins.GRID)
                                            },
                                            onInspect = { viewModel.onInspectVideo(video) },
                                            onToggleFavorite = { viewModel.onToggleFavorite(video) },
                                            onRequestThumbnail = { viewModel.ensureThumbnail(video) },
                                            onStartPreview = { viewModel.startPreview(video, jumpMs) },
                                            onStopPreview = viewModel::stopPreview,
                                            onBeginPreviewScrub = viewModel::beginPreviewScrub,
                                            onScrubPreview = viewModel::scrubPreview,
                                            onEndPreviewScrub = viewModel::endPreviewScrub,
                                        )
                                    }

                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        Text(
                                            text = "Hover with S Pen or long-press any video to preview · ${state.videos.size} videos",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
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

                                val showGridScrollTop by remember(gridState) {
                                    derivedStateOf { gridState.firstVisibleItemIndex >= 6 }
                                }
                                ExpressiveScrollToTopFab(
                                    visible = showGridScrollTop,
                                    onClick = {
                                        scope.launch {
                                            if (gridState.firstVisibleItemIndex > 30) {
                                                gridState.scrollToItem(12)
                                            }
                                            gridState.animateScrollToItem(0)
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 24.dp, bottom = 22.dp),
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
                                        bottom = 56.dp,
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
                                        state.viewMode == LibraryViewMode.HISTORY &&
                                        state.query.isBlank() &&
                                        state.visualQueryLabel == null
                                    ) {
                                        item(key = "history_header") {
                                            HistoryHeaderBar(
                                                totalCount = state.videos.size,
                                                inProgressCount = state.continueWatching.size,
                                                selectedFilter = state.historyFilter,
                                                hasWatchHistory = state.recentlyWatched.isNotEmpty() || state.continueWatching.isNotEmpty(),
                                                hasSearchHistory = state.searchHistory.isNotEmpty(),
                                                onSelectFilter = viewModel::onSetHistoryFilter,
                                                onRequestClear = { pendingClearHistoryAction = it },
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
                                        val jumpMs = visualHit?.takeIf { it.isVisualMatch && it.matchedTimestampMs > 0L }?.matchedTimestampMs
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
                                                onOpenVideo(video, jumpMs, VidplayerTransitionOrigins.LIST)
                                            },
                                            onInspect = { viewModel.onInspectVideo(video) },
                                            onToggleFavorite = { viewModel.onToggleFavorite(video) },
                                            onRequestThumbnail = { viewModel.ensureThumbnail(video) },
                                            onStartPreview = { viewModel.startPreview(video, jumpMs) },
                                            onStopPreview = viewModel::stopPreview,
                                            onBeginPreviewScrub = viewModel::beginPreviewScrub,
                                            onScrubPreview = viewModel::scrubPreview,
                                            onEndPreviewScrub = viewModel::endPreviewScrub,
                                        )
                                    }

                                    item(key = "list_footer") {
                                        Text(
                                            text = "Hover with S Pen or long-press any video to preview · ${state.videos.size} videos",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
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

                                val showListScrollTop by remember(listState) {
                                    derivedStateOf { listState.firstVisibleItemIndex >= 6 }
                                }
                                ExpressiveScrollToTopFab(
                                    visible = showListScrollTop,
                                    onClick = {
                                        scope.launch {
                                            if (listState.firstVisibleItemIndex > 30) {
                                                listState.scrollToItem(12)
                                            }
                                            listState.animateScrollToItem(0)
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 24.dp, bottom = 22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

        RecentlyWatchedSidebar(
            open = showRecentlyWatchedSidebar,
            recentlyWatched = state.recentlyWatched,
            progressMap = state.progressMap,
            previewState = state.previewState,
            previewPlayer = viewModel.previewPlayer,
            sidebarWidth = metrics.queueSidebarWidth,
            isCompactScreen = metrics.formFactor == FormFactor.COMPACT,
            onSelectVideo = { video -> onOpenVideo(video, null, VidplayerTransitionOrigins.SIDEBAR) },
            onInspectVideo = viewModel::onInspectVideo,
            onEnsureThumbnail = viewModel::ensureThumbnail,
            onStartPreview = { viewModel.startPreview(it) },
            onStopPreview = viewModel::stopPreview,
            onClose = { showRecentlyWatchedSidebar = false },
        )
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
            onFindSimilar = if (visualModelState.status == VisualModelStatus.READY && visualIndexProgress.totalEmbeddings > 0) {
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
            modelState = visualModelState,
            indexProgress = visualIndexProgress,
            density = state.visualIndexDensity,
            chargingOnly = state.visualIndexChargingOnly,
            stage2ChargingOnly = state.visualIndexStage2ChargingOnly,
            onDownloadModel = viewModel::onDownloadVisualModel,
            onCancelDownload = viewModel::onCancelVisualModelDownload,
            onDeleteModel = viewModel::onDeleteVisualModel,
            onStartIndexing = viewModel::onStartVisualIndexing,
            onPauseIndexing = viewModel::onPauseVisualIndexing,
            onSelectDensity = viewModel::onSetVisualIndexDensity,
            onToggleChargingOnly = viewModel::onSetVisualIndexChargingOnly,
            onToggleStage2ChargingOnly = viewModel::onSetVisualIndexStage2ChargingOnly,
            speechPacks = speechPacks,
            onDownloadSpeechPack = viewModel::onDownloadSpeechPack,
            onCancelSpeechPackDownload = viewModel::onCancelSpeechPackDownload,
            onDeleteSpeechPack = viewModel::onDeleteSpeechPack,
            onPickImageSearch = launchImageSearch,
            onDismiss = { showSmartSearchSheet = false },
        )
    }

    if (showDuplicatesSheet) {
        DuplicatesSheet(
            state = duplicatesState,
            onRescan = viewModel::scanDuplicates,
            onSelectFilter = viewModel::onSelectDuplicateFilter,
            onToggleSelectVideo = viewModel::onToggleDuplicateSelection,
            onSelectAllExact = viewModel::onSelectAllExactDuplicates,
            onClearSelection = viewModel::onClearDuplicateSelection,
            onDeleteSelected = viewModel::onDeleteSelectedDuplicates,
            onPlayVideo = { video ->
                showDuplicatesSheet = false
                onOpenVideo(video, null, null)
            },
            onEnsureThumbnail = viewModel::ensureThumbnail,
            onDismiss = { showDuplicatesSheet = false },
        )
    }

    if (showLinkSheet) {
        VidplayerLinkSheet(
            hostState = linkHostState,
            pairedPeers = pairedLinkPeers,
            discoveredDevices = discoveredLinkDevices,
            onToggleHost = viewModel::onToggleLinkHost,
            onRegeneratePin = viewModel::onRegenerateLinkPin,
            onRevokeTokens = viewModel::onRevokeLinkTokens,
            onSetIncludeLockedVault = viewModel::onSetLinkIncludeLockedVault,
            onStartDiscovery = viewModel::onStartLinkDiscovery,
            onStopDiscovery = viewModel::onStopLinkDiscovery,
            onPair = viewModel::onPairLinkDevice,
            onBrowsePeer = { peer ->
                viewModel.onSelectSource(peer.id)
                viewModel.onSetViewMode(LibraryViewMode.ALL)
            },
            onSyncPeer = viewModel::onSyncLinkPeer,
            onUnpairPeer = viewModel::onUnpairLinkPeer,
            onFetchRemoteState = viewModel::fetchRemoteLinkState,
            onSendRemoteCommand = viewModel::sendRemoteLinkCommand,
            onDismiss = { showLinkSheet = false },
        )
    }

    if (showFolderBrowserDialog) {
        ExpressiveFolderBrowserDialog(
            quickDirectories = quickDirectories.map { FolderBrowserEntry(it.name, it.path, it.isExternal) },
            listSubdirectories = { path ->
                viewModel.listSubdirectories(path).map { FolderBrowserEntry(it.name, it.path, it.isExternal) }
            },
            onSelectFolder = { path, name ->
                showFolderBrowserDialog = false
                viewModel.onAddFilesystemFolder(path, name)
            },
            onOpenSystemPicker = {
                showFolderBrowserDialog = false
                folderPicker.launch(null)
            },
            onDismiss = { showFolderBrowserDialog = false },
        )
    }

    val smartSeed = newSmartCollectionSeedQuery
    if (smartSeed != null) {
        var name by remember(smartSeed) { mutableStateOf(smartSeed) }
        var query by remember(smartSeed) { mutableStateOf(smartSeed) }
        AlertDialog(
            onDismissRequest = { newSmartCollectionSeedQuery = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            title = { Text("New Smart Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Auto-updates via ObjectBox HNSW whenever new videos are indexed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Collection name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Scene or vibe prompt") },
                        placeholder = { Text("e.g. night city drive, beach sunset") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = query.isNotBlank(),
                    shape = CircleShape,
                    onClick = {
                        viewModel.onCreateSmartCollection(name, query)
                        newSmartCollectionSeedQuery = null
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { newSmartCollectionSeedQuery = null }) { Text("Cancel") }
            },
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

    pendingClearHistoryAction?.let { action ->
        val (dialogTitle, dialogBody, confirmLabel) = when (action) {
            ClearHistoryAction.WATCH_ONLY -> Triple(
                "Clear watch history?",
                "This removes all watch history and saved playback resume positions. Your video files will not be touched.",
                "Clear watch history",
            )
            ClearHistoryAction.SEARCH_ONLY -> Triple(
                "Clear search history?",
                "This removes all saved text, image, and video search queries.",
                "Clear search history",
            )
            ClearHistoryAction.ALL -> Triple(
                "Clear all history?",
                "This removes all watch history, saved playback resume positions, and search history. Your video files will not be touched.",
                "Clear all",
            )
        }
        AlertDialog(
            onDismissRequest = { pendingClearHistoryAction = null },
            title = { Text(dialogTitle) },
            text = { Text(dialogBody) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        when (action) {
                            ClearHistoryAction.WATCH_ONLY -> viewModel.onClearWatchHistory()
                            ClearHistoryAction.SEARCH_ONLY -> viewModel.onClearSearchHistory()
                            ClearHistoryAction.ALL -> viewModel.onClearAllHistory()
                        }
                        pendingClearHistoryAction = null
                    },
                ) {
                    Text(confirmLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearHistoryAction = null }) { Text("Cancel") }
            },
        )
    }
}

private enum class ClearHistoryAction {
    WATCH_ONLY,
    SEARCH_ONLY,
    ALL,
}

@Composable
private fun HistoryHeaderBar(
    totalCount: Int,
    inProgressCount: Int,
    selectedFilter: HistoryFilter,
    hasWatchHistory: Boolean,
    hasSearchHistory: Boolean,
    onSelectFilter: (HistoryFilter) -> Unit,
    onRequestClear: (ClearHistoryAction) -> Unit,
) {
    var clearMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Watch history",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Text(
                        text = totalCount.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }

            if (hasWatchHistory || hasSearchHistory) {
                Box {
                    FilledTonalButton(
                        onClick = { clearMenuExpanded = true },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Clear history", style = MaterialTheme.typography.labelLarge)
                    }
                    DropdownMenu(
                        expanded = clearMenuExpanded,
                        onDismissRequest = { clearMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Clear watch history") },
                            leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                            enabled = hasWatchHistory,
                            onClick = {
                                clearMenuExpanded = false
                                onRequestClear(ClearHistoryAction.WATCH_ONLY)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Clear search history") },
                            leadingIcon = { Icon(Icons.Rounded.SearchOff, contentDescription = null) },
                            enabled = hasSearchHistory,
                            onClick = {
                                clearMenuExpanded = false
                                onRequestClear(ClearHistoryAction.SEARCH_ONLY)
                            },
                        )
                        if (hasWatchHistory && hasSearchHistory) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Clear all history",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    clearMenuExpanded = false
                                    onRequestClear(ClearHistoryAction.ALL)
                                },
                            )
                        }
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = selectedFilter == HistoryFilter.ALL,
                onClick = { onSelectFilter(HistoryFilter.ALL) },
                label = { Text("All") },
            )
            FilterChip(
                selected = selectedFilter == HistoryFilter.IN_PROGRESS,
                onClick = { onSelectFilter(HistoryFilter.IN_PROGRESS) },
                label = {
                    Text(
                        if (inProgressCount > 0) "In progress ($inProgressCount)" else "In progress",
                    )
                },
            )
        }
    }
}

private fun LibraryViewMode.navIcon(): ImageVector = when (this) {
    LibraryViewMode.ALL -> Icons.Rounded.VideoLibrary
    LibraryViewMode.FOLDERS -> Icons.Rounded.Folder
    LibraryViewMode.HISTORY -> Icons.Rounded.History
    LibraryViewMode.FAVORITES -> Icons.Rounded.Favorite
    LibraryViewMode.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
}

@Composable
private fun SectionHeadingRow(
    title: String,
    count: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.42f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 64.dp, height = 40.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else if (!imageUri.isNullOrBlank()) {
                val model = remember(imageUri) {
                    if (
                        imageUri.startsWith("content://") ||
                        imageUri.startsWith("file://") ||
                        imageUri.startsWith("http")
                    ) imageUri else File(imageUri)
                }
                AsyncImage(
                    model = model,
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 64.dp, height = 40.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(24.dp),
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
                    text = if (isSearching) "Searching visual embeddings…" else "$resultCount matching scenes · tap any match to jump straight to that moment",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSearching) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            FilledTonalIconButton(
                onClick = onClear,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear visual search", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun OfflineSourceBanner(onRefresh: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContinueWatchingShelf(
    videos: List<VideoItem>,
    progressMap: Map<String, ebuka.vidplayer.core.model.PlaybackProgress>,
    onOpenQueue: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
    onInspectVideo: (VideoItem) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
) {
    val playBadgeShape = MaterialShapes.Cookie9Sided.toShape()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenQueue)
                .padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "Continue watching",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Open recently watched queue",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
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

                val cwShape = RoundedCornerShape(24.dp)
                Surface(
                    onClick = { onOpenVideo(video) },
                    shape = cwShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .width(304.dp)
                        .aspectRatio(16f / 9.2f)
                        .vidplayerSharedBounds(
                            key = VidplayerTransitionKeys.videoStage(video.id, VidplayerTransitionOrigins.CONTINUE),
                            clipShape = cwShape,
                        ),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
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
                                        0.0f to Color.Transparent,
                                        0.38f to Color(0x2809090B),
                                        1.0f to Color(0xE809090B),
                                    ),
                                ),
                        )

                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .size(40.dp)
                                .clip(playBadgeShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = video.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (remainingMs > 0L) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xB809090B),
                                    ) {
                                        Text(
                                            text = "${VideoFormats.formatDurationMs(remainingMs)} left",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onInspectVideo(video) },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "More options for ${video.title}",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.22f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(bottom = 4.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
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
                            .background(Color(0x9409090B)),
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
                    shape = CircleShape,
                    color = Color(0xC809090B),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                ) {
                    Text(
                        text = "${folder.videoCount} videos",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
        }
        Text(
            text = folder.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
    }
}

@Composable
private fun PlaylistsOverviewGrid(
    playlists: List<PlaylistItem>,
    smartCollections: List<SmartCollection>,
    horizontalPadding: Dp,
    gridSpacing: Dp,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onCreateSmartCollection: () -> Unit,
    onOpenSmartCollection: (SmartCollection) -> Unit,
    onDeleteSmartCollection: (String) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 270.dp),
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
                SectionHeadingRow(title = "Live Smart Collections", count = smartCollections.size)
                FilledTonalButton(
                    onClick = onCreateSmartCollection,
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Smart collection")
                }
            }
        }

        if (smartCollections.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        Text(
                            text = "Pin any scene prompt (like \"night city\" or \"concerts\") as a self-updating AI collection.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        } else {
            items(items = smartCollections, key = { it.id }) { sc ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.34f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onOpenSmartCollection(sc) },
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sc.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "\"${sc.queryText}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onDeleteSmartCollection(sc.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete smart collection",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeadingRow(title = "Playlists", count = playlists.size)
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveStatusCard(
                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        title = "Create your first playlist",
                        message = "Group videos across folders, USB drives, and servers into custom queues.",
                        primaryActionLabel = "New playlist",
                        onPrimaryAction = onCreatePlaylist,
                    )
                }
            }
        } else {
            items(items = playlists, key = { it.id }) { pl ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onOpenPlaylist(pl.id) },
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(48.dp),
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
    searchFieldState: TextFieldState,
    visualSearchReady: Boolean,
    visualBusy: Boolean,
    formFactor: FormFactor,
    horizontalPadding: Dp,
    useNavigationRail: Boolean,
    onPickImageSearch: () -> Unit,
    onPinSmartCollection: (String) -> Unit,
    onReplaySearchHistory: (SearchHistoryEntry) -> Unit,
    onRemoveSearchHistory: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onOpenSmartSearch: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenLink: () -> Unit,
    linkHostRunning: Boolean,
    onSelectSource: (String?) -> Unit,
    onSetLayoutMode: (LibraryLayoutMode) -> Unit,
    onAddFolder: () -> Unit,
    onSortFieldChange: (SortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSources: () -> Unit,
) {
    var searchFocused by remember { mutableStateOf(false) }
    var historyPinnedOpen by remember { mutableStateOf(false) }
    val showHistoryStrip = state.searchHistory.isNotEmpty() &&
        (historyPinnedOpen || (searchFocused && searchFieldState.text.isEmpty()))

    Surface(
        color = MaterialTheme.colorScheme.background,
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
                            .widthIn(max = 1680.dp)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        EditorialSourceHeader(
                            state = state,
                            onSelectSource = onSelectSource,
                            onAddFolder = onAddFolder,
                            onOpenSources = onOpenSources,
                            modifier = Modifier.weight(1f),
                        )
                        ExpressiveSearchField(
                            searchFieldState = searchFieldState,
                            isVectorSearching = state.isVectorSearching,
                            visualSearchReady = visualSearchReady,
                            hasHistory = state.searchHistory.isNotEmpty(),
                            historyOpen = showHistoryStrip,
                            onToggleHistory = { historyPinnedOpen = !historyPinnedOpen },
                            onFocusChanged = { focused ->
                                searchFocused = focused
                                if (!focused && searchFieldState.text.isNotEmpty()) {
                                    historyPinnedOpen = false
                                }
                            },
                            onPickImageSearch = onPickImageSearch,
                            onPinSmartCollection = onPinSmartCollection,
                            modifier = Modifier.width(340.dp),
                        )
                        LayoutModeConnectedGroup(
                            selected = state.layoutMode,
                            onSelect = onSetLayoutMode,
                        )
                        ExpressiveSortSplitButton(
                            sortField = state.sortField,
                            sortDirection = state.sortDirection,
                            onSelectField = onSortFieldChange,
                            onToggleDirection = onToggleSortDirection,
                        )
                        if (state.isSyncing) {
                            LoadingIndicator(modifier = Modifier.size(34.dp))
                        } else {
                            FilledTonalIconButton(onClick = onRefresh) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh library")
                            }
                        }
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
                            EditorialSourceHeader(
                                state = state,
                                onSelectSource = onSelectSource,
                                onAddFolder = onAddFolder,
                                onOpenSources = onOpenSources,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!useNavigationRail) {
                                    FilledTonalIconButton(onClick = onOpenSmartSearch) {
                                        if (visualBusy) {
                                            CircularWavyProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                color = MaterialTheme.colorScheme.tertiary,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = "Smart Visual Search",
                                                tint = if (visualSearchReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    }
                                    FilledTonalIconButton(onClick = onOpenDuplicates) {
                                        Icon(
                                            imageVector = Icons.Rounded.FileCopy,
                                            contentDescription = "Duplicate Finder",
                                        )
                                    }
                                    FilledTonalIconButton(onClick = onOpenLink) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lan,
                                            contentDescription = "Vidplayer Link",
                                            tint = if (linkHostRunning) Color(0xFF81C784) else MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                                if (state.isSyncing) {
                                    LoadingIndicator(modifier = Modifier.size(32.dp))
                                } else {
                                    FilledTonalIconButton(onClick = onRefresh) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh library")
                                    }
                                }
                                if (!useNavigationRail) {
                                    FilledTonalIconButton(onClick = onOpenSources) {
                                        Icon(Icons.Rounded.Tune, contentDescription = "Sources & Settings")
                                    }
                                }
                            }
                        }

                        if (formFactor == FormFactor.MEDIUM) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ExpressiveSearchField(
                                    searchFieldState = searchFieldState,
                                    isVectorSearching = state.isVectorSearching,
                                    visualSearchReady = visualSearchReady,
                                    hasHistory = state.searchHistory.isNotEmpty(),
                                    historyOpen = showHistoryStrip,
                                    onToggleHistory = { historyPinnedOpen = !historyPinnedOpen },
                                    onFocusChanged = { searchFocused = it },
                                    onPickImageSearch = onPickImageSearch,
                                    onPinSmartCollection = onPinSmartCollection,
                                    modifier = Modifier.weight(1f),
                                )
                                LayoutModeConnectedGroup(
                                    selected = state.layoutMode,
                                    onSelect = onSetLayoutMode,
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
                                searchFieldState = searchFieldState,
                                isVectorSearching = state.isVectorSearching,
                                visualSearchReady = visualSearchReady,
                                hasHistory = state.searchHistory.isNotEmpty(),
                                historyOpen = showHistoryStrip,
                                onToggleHistory = { historyPinnedOpen = !historyPinnedOpen },
                                onFocusChanged = { searchFocused = it },
                                onPickImageSearch = onPickImageSearch,
                                onPinSmartCollection = onPinSmartCollection,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LayoutModeConnectedGroup(
                                    selected = state.layoutMode,
                                    onSelect = onSetLayoutMode,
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

            AnimatedVisibility(
                visible = showHistoryStrip,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    SearchHistoryStrip(
                        entries = state.searchHistory,
                        horizontalPadding = horizontalPadding,
                        onReplay = { entry ->
                            historyPinnedOpen = false
                            onReplaySearchHistory(entry)
                        },
                        onRemove = onRemoveSearchHistory,
                        onClearAll = {
                            historyPinnedOpen = false
                            onClearSearchHistory()
                        },
                        modifier = Modifier
                            .widthIn(max = 1680.dp)
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchHistoryStrip(
    entries: List<SearchHistoryEntry>,
    horizontalPadding: Dp,
    onReplay: (SearchHistoryEntry) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Recent searches",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onClearAll,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(28.dp),
            ) {
                Text(
                    text = "Clear history",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = entries, key = { it.id }) { entry ->
                Surface(
                    onClick = { onReplay(entry) },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        val thumbPath = entry.imagePath
                        val hasThumb = !thumbPath.isNullOrBlank() &&
                            (thumbPath.startsWith("http://") || thumbPath.startsWith("https://") || File(thumbPath).exists())
                        if (hasThumb && (entry.kind == SearchHistoryKind.IMAGE || entry.kind == SearchHistoryKind.VIDEO)) {
                            val thumbModel = remember(thumbPath) {
                                if (thumbPath!!.startsWith("http://") || thumbPath.startsWith("https://")) {
                                    thumbPath
                                } else {
                                    File(thumbPath)
                                }
                            }
                            AsyncImage(
                                model = thumbModel,
                                contentDescription = entry.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape),
                            )
                        } else {
                            val leadingIcon = when (entry.kind) {
                                SearchHistoryKind.TEXT -> Icons.Rounded.History
                                SearchHistoryKind.IMAGE -> Icons.Rounded.Image
                                SearchHistoryKind.VIDEO -> Icons.Rounded.VideoLibrary
                            }
                            Icon(
                                imageVector = leadingIcon,
                                contentDescription = null,
                                tint = if (entry.kind == SearchHistoryKind.TEXT) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp),
                        )
                        IconButton(
                            onClick = { onRemove(entry.id) },
                            modifier = Modifier.size(20.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove from history",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp),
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
private fun LayoutModeConnectedGroup(
    selected: LibraryLayoutMode,
    onSelect: (LibraryLayoutMode) -> Unit,
) {
    val items = listOf(
        Triple(LibraryLayoutMode.GRID, Icons.Rounded.GridView, "Grid view"),
        Triple(LibraryLayoutMode.LIST, Icons.AutoMirrored.Rounded.ViewList, "List view"),
        Triple(LibraryLayoutMode.DETAILED_LIST, Icons.Rounded.ViewAgenda, "Detailed list"),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { idx, (mode, icon, label) ->
            val shapes = when (idx) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            FilledTonalToggleButton(
                checked = selected == mode,
                onCheckedChange = { onSelect(mode) },
                shapes = shapes,
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(44.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun EditorialSourceHeader(
    state: LibraryUiState,
    onSelectSource: (String?) -> Unit,
    onAddFolder: () -> Unit,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val activeTitle = when (state.viewMode) {
        LibraryViewMode.HISTORY -> "History"
        LibraryViewMode.FAVORITES -> "Favorites"
        LibraryViewMode.PLAYLISTS -> "Playlists"
        else -> state.activeSource?.name ?: if (state.sources.isEmpty()) "Vidplayer" else "All videos"
    }
    val activeIcon = when {
        state.activeSource?.isLocked == true -> Icons.Rounded.Lock
        state.activeSource?.type == MediaSourceType.EXTERNAL_STORAGE -> Icons.Rounded.SdStorage
        state.activeSource?.type == MediaSourceType.FILESYSTEM_FOLDER ->
            if (state.activeSource.name.equals("Downloads", ignoreCase = true)) Icons.Rounded.Download
            else Icons.Rounded.FolderOpen
        state.activeSource?.type == MediaSourceType.VIDS_SERVER -> Icons.Rounded.Dns
        state.activeSource?.type == MediaSourceType.SMB_SHARE -> Icons.Rounded.Lan
        state.activeSource?.type == MediaSourceType.WEBDAV_SERVER -> Icons.Rounded.Cloud
        state.activeSource != null -> Icons.Rounded.Folder
        else -> Icons.Rounded.VideoLibrary
    }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable { menuExpanded = true }
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = activeTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Switch source",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = activeIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = if (state.isSyncing) {
                            "Syncing library…"
                        } else {
                            "${state.videos.size} videos · ${state.sources.size} ${if (state.sources.size == 1) "source" else "sources"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            if (state.sources.size > 1) {
                DropdownMenuItem(
                    text = { Text("All sources") },
                    leadingIcon = { Icon(Icons.Rounded.VideoLibrary, contentDescription = null) },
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
                text = { Text("Add folder") },
                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onAddFolder()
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveSearchField(
    searchFieldState: TextFieldState,
    isVectorSearching: Boolean,
    visualSearchReady: Boolean,
    hasHistory: Boolean,
    historyOpen: Boolean,
    onToggleHistory: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onPickImageSearch: () -> Unit,
    onPinSmartCollection: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var refocusTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(refocusTick) {
        if (refocusTick > 0) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    Surface(
        modifier = modifier.height(48.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BasicTextField(
                state = searchFieldState,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { onFocusChanged(it.isFocused) },
                decorator = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (searchFieldState.text.isEmpty()) {
                            Text(
                                text = if (visualSearchReady) "Search titles or scenes…" else "Search library…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (isVectorSearching) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            if (hasHistory && searchFieldState.text.isEmpty()) {
                IconButton(
                    onClick = onToggleHistory,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "Search history",
                        tint = if (historyOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (searchFieldState.text.isNotEmpty()) {
                if (visualSearchReady && searchFieldState.text.trim().length >= 2) {
                    IconButton(
                        onClick = { onPinSmartCollection(searchFieldState.text.toString().trim()) },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Save as Smart Collection",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        searchFieldState.clearText()
                        focusRequester.requestFocus()
                        keyboardController?.show()
                        refocusTick++
                    },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Surface(
                onClick = onPickImageSearch,
                shape = CircleShape,
                color = if (visualSearchReady) {
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (visualSearchReady) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ImageSearch,
                        contentDescription = "Search by image",
                        modifier = Modifier.size(18.dp),
                    )
                }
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

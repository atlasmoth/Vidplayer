package ebuka.vidplayer.feature.library.impl

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ebuka.vidplayer.core.designsystem.adaptive.FormFactor
import ebuka.vidplayer.core.designsystem.adaptive.rememberAdaptiveMetrics
import ebuka.vidplayer.core.designsystem.components.ExpressiveStatusCard
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.VideoItem
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(
    initialFolderId: String?,
    onOpenVideo: (video: VideoItem) -> Unit,
    onOpenSources: () -> Unit,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val metrics = rememberAdaptiveMetrics()
    val gridState = rememberLazyGridState()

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

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress && state.previewState.activeVideoId != null) {
            viewModel.stopPreview()
        }
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopPreview() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LibraryTopHeader(
                state = state,
                formFactor = metrics.formFactor,
                horizontalPadding = metrics.horizontalPadding,
                onQueryChange = viewModel::onQueryChange,
                onSelectSource = viewModel::onSelectSource,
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
                            message = "Pick any directory on your phone, SD card, or USB OTG drive—or connect your desktop Vids server.",
                            primaryActionLabel = "Pick folder",
                            onPrimaryAction = { folderPicker.launch(null) },
                            secondaryActionLabel = "Sources & Server",
                            onSecondaryAction = onOpenSources,
                        )
                    }
                }

                activeSourceUnavailable && state.videos.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(metrics.horizontalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveStatusCard(
                            icon = Icons.Rounded.FolderOff,
                            title = "Media drive unavailable",
                            message = state.errorMessage
                                ?: "\"${state.activeSource?.name}\" is unmounted or unreadable. Reconnect your USB/SD drive and retry.",
                            primaryActionLabel = "Retry",
                            onPrimaryAction = viewModel::refresh,
                            secondaryActionLabel = "Manage sources",
                            onSecondaryAction = onOpenSources,
                            isError = true,
                        )
                    }
                }

                state.isSyncing && state.videos.isEmpty() -> {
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

                state.videos.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(metrics.horizontalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.query.isNotBlank()) {
                            ExpressiveStatusCard(
                                icon = Icons.Rounded.SearchOff,
                                title = "No matches",
                                message = "Nothing in this library matches \"${state.query.trim()}\".",
                                primaryActionLabel = "Clear search",
                                onPrimaryAction = { viewModel.onQueryChange("") },
                            )
                        } else {
                            ExpressiveStatusCard(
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
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = metrics.gridMinCardWidth),
                        modifier = Modifier
                            .widthIn(max = 1600.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = metrics.horizontalPadding,
                            end = metrics.horizontalPadding,
                            top = 14.dp,
                            bottom = 48.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(metrics.gridSpacing),
                        verticalArrangement = Arrangement.spacedBy(metrics.gridSpacing),
                    ) {
                        if (activeSourceUnavailable) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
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
                                            text = "Drive disconnected — showing cached items",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = viewModel::refresh) {
                                            Icon(
                                                Icons.Rounded.Refresh,
                                                contentDescription = "Retry",
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(
                            items = state.videos,
                            key = { it.id },
                        ) { video ->
                            val progress = state.progressMap[video.id]?.progressFraction() ?: 0f
                            val isPreviewing = state.previewState.activeVideoId == video.id
                            VideoGridCard(
                                video = video,
                                progressFraction = progress,
                                isPreviewing = isPreviewing,
                                previewPlayer = if (isPreviewing) viewModel.previewPlayer else null,
                                previewState = state.previewState,
                                onOpen = {
                                    viewModel.stopPreview()
                                    onOpenVideo(video)
                                },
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
                                text = "LONG-PRESS ANY VIDEO TO PREVIEW · ${state.videos.size} VIDEOS",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 18.dp, bottom = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
    onSelectSource: (String?) -> Unit,
    onPickFolder: () -> Unit,
    onAddDownloads: () -> Unit,
    onSortFieldChange: (SortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSources: () -> Unit,
) {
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
                            .padding(horizontal = horizontalPadding, vertical = 14.dp),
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
                            onQueryChange = onQueryChange,
                            modifier = Modifier.width(300.dp),
                        )
                        ExpressiveSortSplitButton(
                            sortField = state.sortField,
                            sortDirection = state.sortDirection,
                            onSelectField = onSortFieldChange,
                            onToggleDirection = onToggleSortDirection,
                        )
                        HeaderUtilityActions(
                            isSyncing = state.isSyncing,
                            onRefresh = onRefresh,
                            onOpenSources = onOpenSources,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 12.dp),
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
                                    onQueryChange = onQueryChange,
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
                                onQueryChange = onQueryChange,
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
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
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
                        val icon = when (state.activeSource?.type) {
                            MediaSourceType.EXTERNAL_STORAGE -> Icons.Rounded.SdStorage
                            MediaSourceType.FILESYSTEM_FOLDER ->
                                if (state.activeSource.name.equals("Downloads", ignoreCase = true)) Icons.Rounded.Download
                                else Icons.Rounded.FolderOpen
                            MediaSourceType.VIDS_SERVER -> Icons.Rounded.Dns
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
                        val icon = when (source.type) {
                            MediaSourceType.EXTERNAL_STORAGE -> Icons.Rounded.SdStorage
                            MediaSourceType.FILESYSTEM_FOLDER ->
                                if (source.name.equals("Downloads", ignoreCase = true)) Icons.Rounded.Download
                                else Icons.Rounded.FolderOpen
                            MediaSourceType.VIDS_SERVER -> Icons.Rounded.Dns
                            MediaSourceType.LOCAL_FOLDER -> Icons.Rounded.Folder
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
    onRefresh: () -> Unit,
    onOpenSources: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
    onQueryChange: (String) -> Unit,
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
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        text = "Search titles…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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

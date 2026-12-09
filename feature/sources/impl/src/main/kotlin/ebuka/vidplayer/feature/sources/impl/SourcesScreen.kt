package ebuka.vidplayer.feature.sources.impl

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ebuka.vidplayer.core.designsystem.adaptive.FormFactor
import ebuka.vidplayer.core.designsystem.adaptive.rememberAdaptiveMetrics
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.VideoFormats
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SourcesScreen(
    onBack: () -> Unit,
    onOpenLibrary: (String?) -> Unit,
    viewModel: SourcesViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val metrics = rememberAdaptiveMetrics()
    val snackbarHostState = remember { SnackbarHostState() }
    var showServerDialog by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            viewModel.onFolderPicked(uri)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = { Text("Sources & Settings") },
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    FilledTonalIconButton(
                        onClick = viewModel::scheduleBackgroundSync,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = "Sync all in background")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (metrics.formFactor == FormFactor.EXPANDED) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 1200.dp)
                        .fillMaxSize()
                        .padding(horizontal = metrics.horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    LazyColumn(
                        modifier = Modifier.weight(1.25f),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item {
                            AddSourceActionsCard(
                                includeSubfolders = state.includeSubfolders,
                                onToggleSubfolders = viewModel::setIncludeSubfolders,
                                onPickFolder = { folderPicker.launch(null) },
                                onOpenServerDialog = { showServerDialog = true },
                            )
                        }
                        item {
                            SavedSourcesSection(
                                sources = state.sources,
                                activeSourceId = state.preferences.activeSourceId,
                                syncingIds = state.syncingSourceIds,
                                onSelect = {
                                    viewModel.selectSource(it)
                                    onOpenLibrary(it)
                                },
                                onSync = viewModel::syncSource,
                                onRemove = viewModel::removeSource,
                            )
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(0.95f),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item {
                            PreferencesSection(
                                state = state,
                                onToggleTheater = viewModel::setTheaterDefault,
                                onToggleAutoPlay = viewModel::setAutoPlayNext,
                                onToggleDynamicColor = viewModel::setDynamicColor,
                                onSelectSeekStep = viewModel::setSeekStep,
                                onClearCache = viewModel::clearThumbnailCache,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = metrics.horizontalPadding,
                        end = metrics.horizontalPadding,
                        top = 12.dp,
                        bottom = 36.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    item {
                        AddSourceActionsCard(
                            includeSubfolders = state.includeSubfolders,
                            onToggleSubfolders = viewModel::setIncludeSubfolders,
                            onPickFolder = { folderPicker.launch(null) },
                            onOpenServerDialog = { showServerDialog = true },
                        )
                    }
                    item {
                        SavedSourcesSection(
                            sources = state.sources,
                            activeSourceId = state.preferences.activeSourceId,
                            syncingIds = state.syncingSourceIds,
                            onSelect = {
                                viewModel.selectSource(it)
                                onOpenLibrary(it)
                            },
                            onSync = viewModel::syncSource,
                            onRemove = viewModel::removeSource,
                        )
                    }
                    item {
                        PreferencesSection(
                            state = state,
                            onToggleTheater = viewModel::setTheaterDefault,
                            onToggleAutoPlay = viewModel::setAutoPlayNext,
                            onToggleDynamicColor = viewModel::setDynamicColor,
                            onSelectSeekStep = viewModel::setSeekStep,
                            onClearCache = viewModel::clearThumbnailCache,
                        )
                    }
                }
            }
        }
    }

    if (showServerDialog) {
        VidsServerDialog(
            isConnecting = state.isConnectingServer,
            onDismiss = { if (!state.isConnectingServer) showServerDialog = false },
            onConnect = { url, name ->
                viewModel.onAddVidsServer(url, name)
                showServerDialog = false
            },
        )
    }
}

@Composable
private fun AddSourceActionsCard(
    includeSubfolders: Boolean,
    onToggleSubfolders: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onOpenServerDialog: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "ADD MEDIA LOCATION",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Pick any folder from internal storage, SD cards, or USB OTG drives, or connect a Vids LAN server.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onPickFolder,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Choose folder")
                }
                FilledTonalButton(
                    onClick = onOpenServerDialog,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Vids server")
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Scan subfolders recursively",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Switch(
                    checked = includeSubfolders,
                    onCheckedChange = onToggleSubfolders,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SavedSourcesSection(
    sources: List<MediaSource>,
    activeSourceId: String?,
    syncingIds: Set<String>,
    onSelect: (String?) -> Unit,
    onSync: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "LIBRARIES (${sources.size})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        if (sources.isEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    text = "No folders added yet. Tap \"Choose folder\" above to grant access to a local, SD card, or USB directory.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                )
            }
        } else {
            if (sources.size > 1) {
                val allSelected = activeSourceId == null
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (allSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        1.dp,
                        if (allSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable { onSelect(null) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("All libraries", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${sources.sumOf { it.videoCount }} videos across ${sources.size} locations",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (allSelected) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Active",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            sources.forEach { source ->
                val isSelected = activeSourceId == source.id
                val isSyncing = source.id in syncingIds
                val icon = when (source.type) {
                    MediaSourceType.LOCAL_FOLDER -> Icons.Rounded.Folder
                    MediaSourceType.EXTERNAL_STORAGE -> Icons.Rounded.SdStorage
                    MediaSourceType.VIDS_SERVER -> Icons.Rounded.Dns
                }
                val typeLabel = when (source.type) {
                    MediaSourceType.LOCAL_FOLDER -> "Internal storage"
                    MediaSourceType.EXTERNAL_STORAGE -> "SD / USB drive"
                    MediaSourceType.VIDS_SERVER -> "Vids LAN server"
                }

                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable { onSelect(source.id) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (source.isAvailable) MaterialTheme.colorScheme.surfaceContainerHigh
                                    else MaterialTheme.colorScheme.errorContainer,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (source.isAvailable) icon else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (source.isAvailable) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (source.isAvailable) {
                                    "$typeLabel · ${source.videoCount} videos"
                                } else {
                                    "$typeLabel · Unmounted or unreachable"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (source.isAvailable) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isSyncing) {
                            LoadingIndicator(modifier = Modifier.size(28.dp))
                        } else {
                            IconButton(onClick = { onSync(source.id) }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan")
                            }
                        }
                        IconButton(onClick = { onRemove(source.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove source",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreferencesSection(
    state: SourcesUiState,
    onToggleTheater: (Boolean) -> Unit,
    onToggleAutoPlay: (Boolean) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectSeekStep: (Int) -> Unit,
    onClearCache: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "PLAYER & APPEARANCE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            PreferenceSwitchRow(
                title = "Theater mode by default",
                subtitle = "Open videos directly into immersive fullscreen",
                checked = state.preferences.theaterMode,
                onCheckedChange = onToggleTheater,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceSwitchRow(
                title = "Auto-play next in queue",
                subtitle = "Advance automatically when a video finishes",
                checked = state.preferences.autoPlayNext,
                onCheckedChange = onToggleAutoPlay,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceSwitchRow(
                title = "Material You dynamic color",
                subtitle = "Use wallpaper palette instead of Vids obsidian & amber",
                checked = state.preferences.dynamicColor,
                onCheckedChange = onToggleDynamicColor,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Double-tap seek step", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15).forEach { seconds ->
                        FilterChip(
                            selected = state.preferences.seekStepSeconds == seconds,
                            onClick = { onSelectSeekStep(seconds) },
                            label = { Text("${seconds}s") },
                            shape = CircleShape,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Poster thumbnail cache", style = MaterialTheme.typography.titleMedium)
                    Text(
                        VideoFormats.formatBytes(state.thumbnailCacheBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(onClick = onClearCache, shape = CircleShape) {
                    Text("Clear cache")
                }
            }
        }
    }
}

@Composable
private fun PreferenceSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun VidsServerDialog(
    isConnecting: Boolean,
    onDismiss: () -> Unit,
    onConnect: (url: String, name: String) -> Unit,
) {
    var url by rememberSaveable { mutableStateOf("http://192.168.1.100:8555") }
    var name by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect Vids Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Enter the LAN address of your desktop Vids Express server.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Server URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConnect(url, name) },
                enabled = url.isNotBlank() && !isConnecting,
                shape = CircleShape,
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Connect")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isConnecting) {
                Text("Cancel")
            }
        },
    )
}

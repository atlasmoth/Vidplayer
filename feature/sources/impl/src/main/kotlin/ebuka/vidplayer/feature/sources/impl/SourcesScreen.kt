package ebuka.vidplayer.feature.sources.impl

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.fragment.app.FragmentActivity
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ebuka.vidplayer.core.data.fs.StorageDirectory
import ebuka.vidplayer.core.designsystem.adaptive.FormFactor
import ebuka.vidplayer.core.designsystem.adaptive.rememberAdaptiveMetrics
import ebuka.vidplayer.core.model.DuplicateVideoGroup
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.PlayerDisplayMode
import ebuka.vidplayer.core.model.StorageAnalysisReport
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import org.koin.androidx.compose.koinViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SourcesScreen(
    onBack: () -> Unit,
    onOpenLibrary: (String?) -> Unit,
    viewModel: SourcesViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val metrics = rememberAdaptiveMetrics()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showServerDialog by rememberSaveable { mutableStateOf(false) }
    var showSmbDialog by rememberSaveable { mutableStateOf(false) }
    var showWebDavDialog by rememberSaveable { mutableStateOf(false) }
    var showFolderBrowserDialog by rememberSaveable { mutableStateOf(false) }
    var showStorageSheet by rememberSaveable { mutableStateOf(false) }
    var pendingAddDownloads by rememberSaveable { mutableStateOf(false) }
    val fragmentActivity = remember(context) { context.findFragmentActivity() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri)
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.onFolderPicked(uri)
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.refreshSystemState()
        if (granted && pendingAddDownloads) {
            pendingAddDownloads = false
            viewModel.onAddDownloadsFolder()
        } else {
            pendingAddDownloads = false
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshSystemState()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemState()
                if (pendingAddDownloads && (viewModel.uiState.value.hasAllFilesAccess || viewModel.uiState.value.hasMediaPermission)) {
                    pendingAddDownloads = false
                    viewModel.onAddDownloadsFolder()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openAllFilesAccessSettings: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { context.startActivity(intent) }.onFailure {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            mediaPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    val openPromotedNotificationsSettings: () -> Unit = {
        if (!state.hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (Build.VERSION.SDK_INT >= 36) {
            val intent = Intent("android.settings.MANAGE_APP_PROMOTED_NOTIFICATIONS").apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            runCatching { context.startActivity(intent) }.onFailure {
                val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
                context.startActivity(fallback)
            }
        } else {
            val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            context.startActivity(fallback)
        }
    }

    val requestDownloadsAccessAndAdd: () -> Unit = {
        if (state.hasAllFilesAccess || state.hasMediaPermission) {
            viewModel.onAddDownloadsFolder()
        } else {
            pendingAddDownloads = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                mediaPermissionLauncher.launch(Manifest.permission.READ_MEDIA_VIDEO)
            } else {
                mediaPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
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
                                state = state,
                                onToggleSubfolders = viewModel::setIncludeSubfolders,
                                onPickSafFolder = { folderPicker.launch(null) },
                                onAddDownloads = requestDownloadsAccessAndAdd,
                                onBrowseDeviceFolders = {
                                    if (state.hasAllFilesAccess || state.hasMediaPermission) {
                                        showFolderBrowserDialog = true
                                    } else {
                                        openAllFilesAccessSettings()
                                    }
                                },
                                onGrantAllFilesAccess = openAllFilesAccessSettings,
                                onOpenServerDialog = { showServerDialog = true },
                                onOpenSmbDialog = { showSmbDialog = true },
                                onOpenWebDavDialog = { showWebDavDialog = true },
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
                                onToggleLock = { src ->
                                    if (src.isLocked && fragmentActivity != null) {
                                        viewModel.vaultManager.authenticate(
                                            activity = fragmentActivity,
                                            title = "Unlock ${src.name}",
                                            subtitle = "Authenticate to remove folder lock",
                                            onSuccess = { viewModel.toggleSourceLocked(src) },
                                        )
                                    } else {
                                        viewModel.toggleSourceLocked(src)
                                    }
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
                            WifiTransferCard(
                                wifiState = state.wifiTransfer,
                                onToggle = viewModel::toggleWifiTransfer,
                            )
                        }
                        item {
                            StorageAndBackupCard(
                                isAnalyzing = state.isAnalyzingStorage,
                                onAnalyzeStorage = {
                                    viewModel.analyzeStorage()
                                    showStorageSheet = true
                                },
                                onExportBackup = { exportBackupLauncher.launch("vidplayer-backup.json") },
                                onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                            )
                        }
                        item {
                            PreferencesSection(
                                state = state,
                                onSelectDisplayMode = viewModel::setDisplayMode,
                                onToggleLiveNotifications = { enabled ->
                                    viewModel.setLiveNotificationsEnabled(enabled)
                                    if (enabled && !state.hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onOpenLiveNotificationSettings = openPromotedNotificationsSettings,
                                onToggleAutoPlay = viewModel::setAutoPlayNext,
                                onToggleDynamicColor = viewModel::setDynamicColor,
                                onSelectSeekStep = viewModel::setSeekStep,
                                onSelectPreferredAudioLang = viewModel::setPreferredAudioLang,
                                onSelectPreferredSubtitleLang = viewModel::setPreferredSubtitleLang,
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
                            state = state,
                            onToggleSubfolders = viewModel::setIncludeSubfolders,
                            onPickSafFolder = { folderPicker.launch(null) },
                            onAddDownloads = requestDownloadsAccessAndAdd,
                            onBrowseDeviceFolders = {
                                if (state.hasAllFilesAccess || state.hasMediaPermission) {
                                    showFolderBrowserDialog = true
                                } else {
                                    openAllFilesAccessSettings()
                                }
                            },
                            onGrantAllFilesAccess = openAllFilesAccessSettings,
                            onOpenServerDialog = { showServerDialog = true },
                            onOpenSmbDialog = { showSmbDialog = true },
                            onOpenWebDavDialog = { showWebDavDialog = true },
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
                            onToggleLock = { src ->
                                if (src.isLocked && fragmentActivity != null) {
                                    viewModel.vaultManager.authenticate(
                                        activity = fragmentActivity,
                                        title = "Unlock ${src.name}",
                                        subtitle = "Authenticate to remove folder lock",
                                        onSuccess = { viewModel.toggleSourceLocked(src) },
                                    )
                                } else {
                                    viewModel.toggleSourceLocked(src)
                                }
                            },
                            onSync = viewModel::syncSource,
                            onRemove = viewModel::removeSource,
                        )
                    }
                    item {
                        WifiTransferCard(
                            wifiState = state.wifiTransfer,
                            onToggle = viewModel::toggleWifiTransfer,
                        )
                    }
                    item {
                        StorageAndBackupCard(
                            isAnalyzing = state.isAnalyzingStorage,
                            onAnalyzeStorage = {
                                viewModel.analyzeStorage()
                                showStorageSheet = true
                            },
                            onExportBackup = { exportBackupLauncher.launch("vidplayer-backup.json") },
                            onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        )
                    }
                    item {
                        PreferencesSection(
                            state = state,
                            onSelectDisplayMode = viewModel::setDisplayMode,
                            onToggleLiveNotifications = { enabled ->
                                viewModel.setLiveNotificationsEnabled(enabled)
                                if (enabled && !state.hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onOpenLiveNotificationSettings = openPromotedNotificationsSettings,
                            onToggleAutoPlay = viewModel::setAutoPlayNext,
                            onToggleDynamicColor = viewModel::setDynamicColor,
                            onSelectSeekStep = viewModel::setSeekStep,
                            onSelectPreferredAudioLang = viewModel::setPreferredAudioLang,
                            onSelectPreferredSubtitleLang = viewModel::setPreferredSubtitleLang,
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

    if (showSmbDialog) {
        SmbShareDialog(
            isConnecting = state.isConnectingServer,
            onDismiss = { if (!state.isConnectingServer) showSmbDialog = false },
            onConnect = { host, share, subPath, name, user, pass ->
                viewModel.onAddSmbShare(host, share, subPath, name, user, pass)
                showSmbDialog = false
            },
        )
    }

    if (showWebDavDialog) {
        WebDavServerDialog(
            isConnecting = state.isConnectingServer,
            onDismiss = { if (!state.isConnectingServer) showWebDavDialog = false },
            onConnect = { url, name, user, pass ->
                viewModel.onAddWebDavServer(url, name, user, pass)
                showWebDavDialog = false
            },
        )
    }

    if (showStorageSheet) {
        StorageAnalyzerSheet(
            report = state.storageReport,
            isAnalyzing = state.isAnalyzingStorage,
            onRescan = viewModel::analyzeStorage,
            onDeleteDuplicates = viewModel::deleteDuplicateCopies,
            onDeleteVideo = viewModel::deleteAnalyzedVideo,
            onCleanBroken = viewModel::cleanBrokenEntries,
            onDismiss = { showStorageSheet = false },
        )
    }

    if (showFolderBrowserDialog) {
        DeviceFolderBrowserDialog(
            quickDirectories = state.quickDirectories,
            hasAllFilesAccess = state.hasAllFilesAccess,
            listSubdirectories = viewModel::listSubdirectories,
            onGrantAllFilesAccess = {
                showFolderBrowserDialog = false
                openAllFilesAccessSettings()
            },
            onSelectFolder = { path, name ->
                showFolderBrowserDialog = false
                viewModel.onAddFilesystemFolder(path, name)
            },
            onDismiss = { showFolderBrowserDialog = false },
        )
    }
}

@Composable
private fun AddSourceActionsCard(
    state: SourcesUiState,
    onToggleSubfolders: (Boolean) -> Unit,
    onPickSafFolder: () -> Unit,
    onAddDownloads: () -> Unit,
    onBrowseDeviceFolders: () -> Unit,
    onGrantAllFilesAccess: () -> Unit,
    onOpenServerDialog: () -> Unit,
    onOpenSmbDialog: () -> Unit,
    onOpenWebDavDialog: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "ADD MEDIA LOCATION",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Pick folders from Downloads, internal storage, SD cards, or USB OTG drives, or connect a Vids LAN server.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onAddDownloads,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Downloads")
                }
                FilledTonalButton(
                    onClick = onBrowseDeviceFolders,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Device folders")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = onPickSafFolder,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("USB / SD picker")
                }
                OutlinedButton(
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenSmbDialog,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.Lan, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("SMB / NAS")
                }
                OutlinedButton(
                    onClick = onOpenWebDavDialog,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("WebDAV")
                }
            }

            if (!state.hasAllFilesAccess) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "All Files Access",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Enables unrestricted browsing of Downloads and all subfolders.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = onGrantAllFilesAccess) {
                            Text("Allow")
                        }
                    }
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
                    checked = state.includeSubfolders,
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
    onToggleLock: (MediaSource) -> Unit,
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
                    text = "No folders added yet. Tap \"Downloads\", \"Device folders\", or \"USB / SD picker\" above to get started.",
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
                    MediaSourceType.FILESYSTEM_FOLDER ->
                        if (source.name.equals("Downloads", ignoreCase = true)) Icons.Rounded.Download
                        else Icons.Rounded.FolderOpen
                    MediaSourceType.VIDS_SERVER -> Icons.Rounded.Dns
                    MediaSourceType.SMB_SHARE -> Icons.Rounded.Lan
                    MediaSourceType.WEBDAV_SERVER -> Icons.Rounded.Cloud
                }
                val typeLabel = when (source.type) {
                    MediaSourceType.LOCAL_FOLDER -> "Internal storage"
                    MediaSourceType.EXTERNAL_STORAGE -> "SD / USB drive"
                    MediaSourceType.FILESYSTEM_FOLDER -> "Device storage"
                    MediaSourceType.VIDS_SERVER -> "Vids LAN server"
                    MediaSourceType.SMB_SHARE -> "SMB / NAS share"
                    MediaSourceType.WEBDAV_SERVER -> "WebDAV server"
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
                                    "$typeLabel · Unmounted or permission needed"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (source.isAvailable) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onToggleLock(source) }) {
                            Icon(
                                imageVector = if (source.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (source.isLocked) "Unlock folder" else "Lock folder",
                                tint = if (source.isLocked) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun WifiTransferCard(
    wifiState: ebuka.vidplayer.core.model.WifiTransferState,
    onToggle: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (wifiState.isRunning) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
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
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text("Wi-Fi File Transfer", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (wifiState.isRunning) "Drop videos from any browser on your LAN"
                            else "Send videos wirelessly from Mac or PC",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = wifiState.isRunning,
                    onCheckedChange = { onToggle() },
                )
            }

            val wifiErr = wifiState.errorMessage
            if (wifiState.isRunning && wifiState.serverUrl != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Open in browser: ${wifiState.serverUrl}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        if (wifiState.uploadedCount > 0) {
                            Text(
                                text = "${wifiState.uploadedCount} uploaded · latest: ${wifiState.lastUploadedFile.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            } else if (wifiErr != null) {
                Text(
                    text = wifiErr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun PreferencesSection(
    state: SourcesUiState,
    onSelectDisplayMode: (PlayerDisplayMode) -> Unit,
    onToggleLiveNotifications: (Boolean) -> Unit,
    onOpenLiveNotificationSettings: () -> Unit,
    onToggleAutoPlay: (Boolean) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectSeekStep: (Int) -> Unit,
    onSelectPreferredAudioLang: (String) -> Unit,
    onSelectPreferredSubtitleLang: (String) -> Unit,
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

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Player display mode", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerDisplayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.preferences.displayMode == mode,
                            onClick = { onSelectDisplayMode(mode) },
                            label = { Text(mode.label) },
                            shape = CircleShape,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            PreferenceSwitchRow(
                title = "Live playback notifications",
                subtitle = if (state.hasNotificationPermission && state.canPostPromotedLiveUpdates) {
                    "Live progress bar and playback controls active"
                } else {
                    "Show promoted live progress chip while watching"
                },
                checked = state.preferences.liveNotificationsEnabled,
                onCheckedChange = onToggleLiveNotifications,
            )

            if (state.preferences.liveNotificationsEnabled && (!state.hasNotificationPermission || !state.canPostPromotedLiveUpdates)) {
                FilledTonalButton(
                    onClick = onOpenLiveNotificationSettings,
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (!state.hasNotificationPermission) "Allow notifications"
                        else "Enable Live Updates in Settings",
                    )
                }
            }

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

            val langOptions = listOf("" to "Auto", "en" to "EN", "es" to "ES", "fr" to "FR", "de" to "DE", "ja" to "JA", "ko" to "KO")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Preferred audio language", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    langOptions.forEach { (code, label) ->
                        FilterChip(
                            selected = state.preferences.preferredAudioLang == code,
                            onClick = { onSelectPreferredAudioLang(code) },
                            label = { Text(label) },
                            shape = CircleShape,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Preferred subtitle language", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    langOptions.forEach { (code, label) ->
                        FilterChip(
                            selected = state.preferences.preferredSubtitleLang == code,
                            onClick = { onSelectPreferredSubtitleLang(code) },
                            label = { Text(label) },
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
private fun DeviceFolderBrowserDialog(
    quickDirectories: List<StorageDirectory>,
    hasAllFilesAccess: Boolean,
    listSubdirectories: (String) -> List<StorageDirectory>,
    onGrantAllFilesAccess: () -> Unit,
    onSelectFolder: (path: String, name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var currentPath by rememberSaveable { mutableStateOf<String?>(null) }
    val currentTitle = currentPath?.let { File(it).name.ifBlank { it } } ?: "Device storage"
    val entries = remember(currentPath, quickDirectories) {
        val path = currentPath
        if (path == null) quickDirectories else listSubdirectories(path)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (currentPath != null) {
                    IconButton(
                        onClick = {
                            val parent = File(currentPath!!).parent
                            currentPath = if (parent == null || quickDirectories.any { it.path == currentPath }) {
                                null
                            } else {
                                parent
                            }
                        },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up")
                    }
                }
                Text(currentTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!hasAllFilesAccess) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Grant All Files Access to browse subfolders",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onGrantAllFilesAccess) {
                                Text("Grant")
                            }
                        }
                    }
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(entries, key = { it.path }) { dir ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    if (hasAllFilesAccess) {
                                        currentPath = dir.path
                                    } else {
                                        onSelectFolder(dir.path, dir.name)
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = if (dir.name == "Downloads") Icons.Rounded.Download
                                    else if (dir.isExternal) Icons.Rounded.SdStorage
                                    else Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = dir.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (hasAllFilesAccess) {
                                    TextButton(
                                        onClick = { onSelectFolder(dir.path, dir.name) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text("Use")
                                    }
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        contentDescription = "Open folder",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (currentPath != null) {
                Button(
                    onClick = { onSelectFolder(currentPath!!, currentTitle) },
                    shape = CircleShape,
                ) {
                    Text("Use this folder")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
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

@Composable
private fun SmbShareDialog(
    isConnecting: Boolean,
    onDismiss: () -> Unit,
    onConnect: (host: String, share: String, subPath: String, name: String, user: String, pass: String) -> Unit,
) {
    var host by rememberSaveable { mutableStateOf("192.168.1.100") }
    var share by rememberSaveable { mutableStateOf("Videos") }
    var subPath by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect SMB / NAS Share") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host or IP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = share,
                    onValueChange = { share = it },
                    label = { Text("Share name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = subPath,
                    onValueChange = { subPath = it },
                    label = { Text("Subfolder (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (blank for guest)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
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
                onClick = { onConnect(host, share, subPath, name, username, password) },
                enabled = host.isNotBlank() && share.isNotBlank() && !isConnecting,
                shape = CircleShape,
            ) {
                Text("Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isConnecting) { Text("Cancel") }
        },
    )
}

@Composable
private fun WebDavServerDialog(
    isConnecting: Boolean,
    onDismiss: () -> Unit,
    onConnect: (url: String, name: String, user: String, pass: String) -> Unit,
) {
    var url by rememberSaveable { mutableStateOf("https://") }
    var name by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect WebDAV Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("WebDAV URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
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
                onClick = { onConnect(url, name, username, password) },
                enabled = url.isNotBlank() && !isConnecting,
                shape = CircleShape,
            ) {
                Text("Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isConnecting) { Text("Cancel") }
        },
    )
}

@Composable
private fun StorageAndBackupCard(
    isAnalyzing: Boolean,
    onAnalyzeStorage: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "STORAGE & BACKUP",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            FilledTonalButton(
                onClick = onAnalyzeStorage,
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
            ) {
                if (isAnalyzing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text("Analyze duplicates & storage")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onExportBackup,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON")
                }
                OutlinedButton(
                    onClick = onImportBackup,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import JSON")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorageAnalyzerSheet(
    report: StorageAnalysisReport?,
    isAnalyzing: Boolean,
    onRescan: () -> Unit,
    onDeleteDuplicates: (DuplicateVideoGroup) -> Unit,
    onDeleteVideo: (VideoItem) -> Unit,
    onCleanBroken: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 580.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Storage & Duplicate Analyzer", style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = onRescan) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan")
                    }
                }
            }

            if (isAnalyzing || report == null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Scanning catalog for duplicates & space hogs…")
                    }
                }
            } else {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text("${report.totalVideos} videos", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    VideoFormats.formatBytes(report.totalBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${report.duplicateGroups.size} duplicate set(s)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    "Reclaimable: ${VideoFormats.formatBytes(report.totalReclaimableBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (report.brokenVideos.isNotEmpty()) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "${report.brokenVideos.size} missing or 0-byte file(s)",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                FilledTonalButton(onClick = onCleanBroken, shape = CircleShape) {
                                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Clean")
                                }
                            }
                        }
                    }
                }

                if (report.duplicateGroups.isNotEmpty()) {
                    item {
                        Text(
                            text = "DUPLICATE GROUPS (${report.duplicateGroups.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    items(report.duplicateGroups, key = { "dup_${it.groupKey}" }) { group ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = group.videos.first().title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${group.videos.size} copies · Save ${VideoFormats.formatBytes(group.reclaimableBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { onDeleteDuplicates(group) },
                                        shape = CircleShape,
                                    ) {
                                        Text("Keep 1")
                                    }
                                }
                            }
                        }
                    }
                }

                if (report.largestVideos.isNotEmpty()) {
                    item {
                        Text(
                            text = "LARGEST FILES",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    items(report.largestVideos, key = { "big_${it.id}" }) { video ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = video.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${VideoFormats.formatBytes(video.sizeBytes)} · ${VideoFormats.formatDurationMs(video.durationMs)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onDeleteVideo(video) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete video",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

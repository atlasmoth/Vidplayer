package ebuka.vidplayer.feature.sources.impl

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ebuka.vidplayer.core.data.backup.BackupManager
import ebuka.vidplayer.core.data.fs.FilesystemVideoScanner
import ebuka.vidplayer.core.data.fs.StorageDirectory
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.network.WifiTransferServer
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.data.security.BiometricVaultManager
import ebuka.vidplayer.core.data.storage.StorageAnalyzer
import ebuka.vidplayer.core.data.work.WorkScheduler
import ebuka.vidplayer.core.model.DuplicateVideoGroup
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.NetworkCredentials
import ebuka.vidplayer.core.model.PlayerDisplayMode
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.StorageAnalysisReport
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.WifiTransferState
import ebuka.vidplayer.core.player.LivePlaybackNotificationManager
import ebuka.vidplayer.core.player.NetworkCredentialStore
import ebuka.vidplayer.core.search.VisualIndexCoordinator
import kotlin.math.roundToInt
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
    val wifiTransfer: WifiTransferState = WifiTransferState(),
    val syncingSourceIds: Set<String> = emptySet(),
    val isConnectingServer: Boolean = false,
    val includeSubfolders: Boolean = true,
    val thumbnailCacheBytes: Long = 0L,
    val hasAllFilesAccess: Boolean = false,
    val hasMediaPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val canPostPromotedLiveUpdates: Boolean = false,
    val quickDirectories: List<StorageDirectory> = emptyList(),
    val storageReport: StorageAnalysisReport? = null,
    val isAnalyzingStorage: Boolean = false,
    val snackbarMessage: String? = null,
)

private data class SourcesLocalState(
    val syncingSourceIds: Set<String> = emptySet(),
    val isConnectingServer: Boolean = false,
    val includeSubfolders: Boolean = true,
    val thumbnailCacheBytes: Long = 0L,
    val hasAllFilesAccess: Boolean = false,
    val hasMediaPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val canPostPromotedLiveUpdates: Boolean = false,
    val quickDirectories: List<StorageDirectory> = emptyList(),
    val storageReport: StorageAnalysisReport? = null,
    val isAnalyzingStorage: Boolean = false,
    val snackbarMessage: String? = null,
)

class SourcesViewModel(
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val filesystemScanner: FilesystemVideoScanner,
    private val liveNotificationManager: LivePlaybackNotificationManager,
    private val workScheduler: WorkScheduler,
    private val wifiTransferServer: WifiTransferServer,
    private val credentialStore: NetworkCredentialStore,
    private val storageAnalyzer: StorageAnalyzer,
    private val backupManager: BackupManager,
    private val videoDao: VideoDao,
    private val visualIndexCoordinator: VisualIndexCoordinator,
    val vaultManager: BiometricVaultManager,
) : ViewModel() {

    private val localState = MutableStateFlow(SourcesLocalState())

    val uiState: StateFlow<SourcesUiState> = combine(
        libraryRepository.observeSources(),
        preferencesRepository.preferences,
        wifiTransferServer.state,
        localState,
    ) { sources, prefs, wifi, local ->
        SourcesUiState(
            sources = sources,
            preferences = prefs,
            wifiTransfer = wifi,
            syncingSourceIds = local.syncingSourceIds,
            isConnectingServer = local.isConnectingServer,
            includeSubfolders = local.includeSubfolders,
            thumbnailCacheBytes = local.thumbnailCacheBytes,
            hasAllFilesAccess = local.hasAllFilesAccess,
            hasMediaPermission = local.hasMediaPermission,
            hasNotificationPermission = local.hasNotificationPermission,
            canPostPromotedLiveUpdates = local.canPostPromotedLiveUpdates,
            quickDirectories = local.quickDirectories,
            storageReport = local.storageReport,
            isAnalyzingStorage = local.isAnalyzingStorage,
            snackbarMessage = local.snackbarMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SourcesUiState(),
    )

    init {
        refreshSystemState()
        refreshCacheSize()
    }

    fun refreshSystemState() {
        localState.update {
            it.copy(
                hasAllFilesAccess = filesystemScanner.hasAllFilesAccess(),
                hasMediaPermission = filesystemScanner.hasMediaVideoPermission(),
                hasNotificationPermission = liveNotificationManager.hasNotificationPermission(),
                canPostPromotedLiveUpdates = liveNotificationManager.canPostPromotedLiveUpdates(),
                quickDirectories = filesystemScanner.quickDirectories(),
            )
        }
    }

    fun listSubdirectories(path: String): List<StorageDirectory> =
        filesystemScanner.listSubdirectories(path)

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

    fun onAddFilesystemFolder(path: String, displayName: String? = null) {
        val includeSubfolders = localState.value.includeSubfolders
        viewModelScope.launch {
            localState.update { it.copy(snackbarMessage = "Scanning ${displayName ?: "folder"}…") }
            val result = libraryRepository.addFilesystemFolder(path, displayName, includeSubfolders)
            result.fold(
                onSuccess = { source ->
                    localState.update {
                        it.copy(snackbarMessage = "Added ${source.name} (${source.videoCount} videos)")
                    }
                    refreshCacheSize()
                },
                onFailure = { error ->
                    localState.update {
                        it.copy(snackbarMessage = error.message ?: "Storage permission required")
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

    fun onAddSmbShare(
        host: String,
        share: String,
        subPath: String,
        displayName: String,
        username: String,
        password: String,
    ) {
        if (host.isBlank() || share.isBlank()) return
        val creds = NetworkCredentials(username = username.trim(), password = password)
        if (creds.username.isNotBlank()) {
            credentialStore.put(host.trim().removePrefix("smb://").substringBefore(':'), creds)
        }
        viewModelScope.launch {
            localState.update { it.copy(isConnectingServer = true) }
            val result = libraryRepository.addSmbSource(
                host = host,
                share = share,
                subPath = subPath,
                displayName = displayName.ifBlank { null },
                credentials = creds,
            )
            result.fold(
                onSuccess = { source ->
                    localState.update {
                        it.copy(
                            isConnectingServer = false,
                            snackbarMessage = "Connected SMB ${source.name} (${source.videoCount} videos)",
                        )
                    }
                },
                onFailure = { error ->
                    localState.update {
                        it.copy(
                            isConnectingServer = false,
                            snackbarMessage = "SMB connection failed: ${error.message ?: "check credentials"}",
                        )
                    }
                },
            )
        }
    }

    fun onAddWebDavServer(
        url: String,
        displayName: String,
        username: String,
        password: String,
    ) {
        if (url.isBlank()) return
        val creds = NetworkCredentials(username = username.trim(), password = password)
        val parsedHost = Uri.parse(
            if (url.contains("://")) url.trim() else "http://${url.trim()}",
        ).host
        if (parsedHost != null && creds.username.isNotBlank()) {
            credentialStore.put(parsedHost, creds)
        }
        viewModelScope.launch {
            localState.update { it.copy(isConnectingServer = true) }
            val result = libraryRepository.addWebDavSource(
                rawUrl = url,
                displayName = displayName.ifBlank { null },
                credentials = creds,
            )
            result.fold(
                onSuccess = { source ->
                    localState.update {
                        it.copy(
                            isConnectingServer = false,
                            snackbarMessage = "Connected WebDAV ${source.name} (${source.videoCount} videos)",
                        )
                    }
                },
                onFailure = { error ->
                    localState.update {
                        it.copy(
                            isConnectingServer = false,
                            snackbarMessage = "WebDAV failed: ${error.message ?: "check URL & credentials"}",
                        )
                    }
                },
            )
        }
    }

    fun toggleSourceLocked(source: MediaSource) {
        val nextLocked = !source.isLocked
        viewModelScope.launch {
            libraryRepository.setSourceLocked(source.id, nextLocked)
            if (nextLocked) {
                vaultManager.lockSource(source.id)
            } else {
                vaultManager.markUnlocked(source.id)
            }
            localState.update {
                it.copy(
                    snackbarMessage = if (nextLocked) {
                        "\"${source.name}\" locked with biometric vault"
                    } else {
                        "\"${source.name}\" unlocked"
                    },
                )
            }
        }
    }

    fun toggleWifiTransfer() {
        wifiTransferServer.toggle()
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
            vaultManager.lockSource(sourceId)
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
                it.copy(snackbarMessage = "Cleared ${VideoFormats.formatBytes(freed)}")
            }
        }
    }

    fun setDisplayMode(mode: PlayerDisplayMode) {
        viewModelScope.launch { preferencesRepository.setDisplayMode(mode) }
    }

    fun setLiveNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setLiveNotificationsEnabled(enabled) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDynamicColor(enabled) }
    }

    fun setAutoPlayNext(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoPlayNext(enabled) }
    }

    fun setSeekStep(seconds: Int) {
        viewModelScope.launch { preferencesRepository.setSeekStepSeconds(seconds) }
    }

    fun setPreferredAudioLang(lang: String) {
        val currentSub = uiState.value.preferences.preferredSubtitleLang
        viewModelScope.launch { preferencesRepository.setPreferredLanguages(lang, currentSub) }
    }

    fun setPreferredSubtitleLang(lang: String) {
        val currentAudio = uiState.value.preferences.preferredAudioLang
        viewModelScope.launch { preferencesRepository.setPreferredLanguages(currentAudio, lang) }
    }

    fun analyzeStorage() {
        viewModelScope.launch {
            localState.update { it.copy(isAnalyzingStorage = true) }
            val report = runStorageAnalysisWithVisualDupes()
            localState.update { it.copy(storageReport = report, isAnalyzingStorage = false) }
        }
    }

    private suspend fun runStorageAnalysisWithVisualDupes(): StorageAnalysisReport {
        val base = storageAnalyzer.analyze()
        val allById = videoDao.getAll().associate { it.id to it.toDomain() }
        if (allById.size < 2) return base

        val alreadyGroupedIds = base.duplicateGroups
            .flatMap { it.videos }
            .mapTo(HashSet()) { it.id }

        val visualClusters = visualIndexCoordinator.findPerceptualDuplicates(
            validVideoIds = allById.keys,
            minSimilarity = 0.96f,
        )

        val visualGroups = visualClusters.mapNotNull { (ids, sim) ->
            val ungrouped = ids.filter { it !in alreadyGroupedIds }.mapNotNull { allById[it] }
            if (ungrouped.size < 2) return@mapNotNull null
            val sortedBestFirst = ungrouped.sortedByDescending { it.sizeBytes }
            DuplicateVideoGroup(
                groupKey = "vis_${sortedBestFirst.first().id}",
                sizeBytes = sortedBestFirst.first().sizeBytes,
                durationMs = sortedBestFirst.first().durationMs,
                videos = sortedBestFirst,
                isVisualMatch = true,
                similarityPercent = (sim * 100f).roundToInt().coerceIn(96, 100),
            )
        }

        val combined = (base.duplicateGroups + visualGroups)
            .sortedByDescending { it.reclaimableBytes }
        return base.copy(duplicateGroups = combined)
    }

    fun deleteDuplicateCopies(group: DuplicateVideoGroup) {
        viewModelScope.launch {
            val extras = group.videos.drop(1)
            var deletedCount = 0
            for (video in extras) {
                if (libraryRepository.deleteVideo(video).isSuccess) deletedCount++
            }
            val updated = runStorageAnalysisWithVisualDupes()
            localState.update {
                it.copy(
                    storageReport = updated,
                    snackbarMessage = "Deleted $deletedCount duplicate file(s)",
                )
            }
        }
    }

    fun deleteAnalyzedVideo(video: VideoItem) {
        viewModelScope.launch {
            libraryRepository.deleteVideo(video)
            val updated = runStorageAnalysisWithVisualDupes()
            localState.update {
                it.copy(
                    storageReport = updated,
                    snackbarMessage = "Deleted \"${video.title}\"",
                )
            }
        }
    }

    fun cleanBrokenEntries() {
        val broken = localState.value.storageReport?.brokenVideos.orEmpty()
        if (broken.isEmpty()) return
        viewModelScope.launch {
            broken.forEach { libraryRepository.removeBrokenVideoEntry(it.id) }
            val updated = runStorageAnalysisWithVisualDupes()
            localState.update {
                it.copy(
                    storageReport = updated,
                    snackbarMessage = "Removed ${broken.size} broken library entry(s)",
                )
            }
        }
    }

    fun syncLanProgress() {
        viewModelScope.launch {
            libraryRepository.syncProgressWithVidsServers().fold(
                onSuccess = { count ->
                    localState.update {
                        it.copy(snackbarMessage = "Synced watch progress ($count updated)")
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(snackbarMessage = err.message ?: "LAN progress sync failed")
                    }
                },
            )
        }
    }

    fun exportBackup(destUri: Uri) {
        viewModelScope.launch {
            backupManager.exportBackup(destUri).fold(
                onSuccess = { msg -> localState.update { it.copy(snackbarMessage = msg) } },
                onFailure = { err -> localState.update { it.copy(snackbarMessage = err.message ?: "Export failed") } },
            )
        }
    }

    fun importBackup(srcUri: Uri) {
        viewModelScope.launch {
            backupManager.importBackup(srcUri).fold(
                onSuccess = { msg -> localState.update { it.copy(snackbarMessage = msg) } },
                onFailure = { err -> localState.update { it.copy(snackbarMessage = err.message ?: "Import failed") } },
            )
        }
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

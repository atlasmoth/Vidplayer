package ebuka.vidplayer.core.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import ebuka.vidplayer.core.data.fs.FilesystemVideoScanner
import ebuka.vidplayer.core.data.local.db.BookmarkDao
import ebuka.vidplayer.core.data.local.db.FolderProfileDao
import ebuka.vidplayer.core.data.local.db.MediaSourceDao
import ebuka.vidplayer.core.data.local.db.PlaybackProgressDao
import ebuka.vidplayer.core.data.local.db.PlaybackProgressEntity
import ebuka.vidplayer.core.data.local.db.PlaylistDao
import ebuka.vidplayer.core.data.local.db.PlaylistEntity
import ebuka.vidplayer.core.data.local.db.PlaylistVideoCrossRef
import ebuka.vidplayer.core.data.local.db.VideoBookmarkEntity
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.db.toEntity
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.network.SmbWebDavScanner
import ebuka.vidplayer.core.data.network.VidsApiClient
import ebuka.vidplayer.core.data.network.VidsProgressEntry
import ebuka.vidplayer.core.data.network.VidplayerLinkClient
import ebuka.vidplayer.core.model.LinkProgressEntryDto
import ebuka.vidplayer.core.model.VidplayerLinkPeer
import ebuka.vidplayer.core.data.saf.SafVideoScanner
import ebuka.vidplayer.core.data.saf.SourceUnavailableException
import ebuka.vidplayer.core.data.thumbnails.ThumbnailGenerator
import ebuka.vidplayer.core.data.work.WorkScheduler
import ebuka.vidplayer.core.model.FolderPlaybackProfile
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.NetworkCredentials
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.PlaylistItem
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.VideoBookmark
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class LibraryRepository(
    private val context: Context,
    private val sourceDao: MediaSourceDao,
    private val videoDao: VideoDao,
    private val progressDao: PlaybackProgressDao,
    private val playlistDao: PlaylistDao,
    private val bookmarkDao: BookmarkDao,
    private val folderProfileDao: FolderProfileDao,
    private val safScanner: SafVideoScanner,
    private val filesystemScanner: FilesystemVideoScanner,
    private val vidsApiClient: VidsApiClient,
    private val vidplayerLinkClient: VidplayerLinkClient,
    private val smbWebDavScanner: SmbWebDavScanner,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val workScheduler: WorkScheduler,
    private val preferencesRepository: PreferencesRepository,
    private val json: Json,
) {

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingMetaMutex = Mutex()
    private val pendingMetaUpdates = LinkedHashMap<String, Triple<String, String?, Long>>()
    private var flushMetaJob: Job? = null

    private val _newlySyncedVideos = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val newlySyncedVideos: SharedFlow<Int> = _newlySyncedVideos.asSharedFlow()

    fun observeSources(): Flow<List<MediaSource>> =
        sourceDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeVideos(
        sourceId: String?,
        query: String,
        sortField: SortField,
        sortDirection: SortDirection,
    ): Flow<List<VideoItem>> =
        videoDao.observeForSource(sourceId).map { entities ->
            val trimmed = query.trim()
            val filtered = if (trimmed.isEmpty()) {
                entities.map { it.toDomain() }
            } else {
                entities
                    .asSequence()
                    .filter {
                        it.title.contains(trimmed, ignoreCase = true) ||
                            it.fileName.contains(trimmed, ignoreCase = true) ||
                            it.relativePath.contains(trimmed, ignoreCase = true)
                    }
                    .map { it.toDomain() }
                    .toList()
            }
            sortVideos(filtered, sortField, sortDirection)
        }

    fun observeContinueWatching(limit: Int = 20): Flow<List<VideoItem>> =
        videoDao.observeContinueWatching(limit).map { list -> list.map { it.toDomain() } }

    fun observeRecentlyWatched(limit: Int = 100): Flow<List<VideoItem>> =
        videoDao.observeRecentlyWatched(limit).map { list -> list.map { it.toDomain() } }

    fun observeFavorites(
        query: String = "",
        sortField: SortField = SortField.LAST_VIEWED,
        sortDirection: SortDirection = SortDirection.DESC,
    ): Flow<List<VideoItem>> =
        videoDao.observeFavorites().map { entities ->
            val trimmed = query.trim()
            val filtered = if (trimmed.isEmpty()) {
                entities.map { it.toDomain() }
            } else {
                entities.filter {
                    it.title.contains(trimmed, ignoreCase = true) ||
                        it.fileName.contains(trimmed, ignoreCase = true)
                }.map { it.toDomain() }
            }
            sortVideos(filtered, sortField, sortDirection)
        }

    fun observePlaylists(): Flow<List<PlaylistItem>> =
        playlistDao.observePlaylists().map { list -> list.map { it.toDomain() } }

    fun observePlaylistVideos(playlistId: String): Flow<List<VideoItem>> =
        playlistDao.observeVideosForPlaylist(playlistId).map { list -> list.map { it.toDomain() } }

    suspend fun createPlaylist(name: String): PlaylistItem = withContext(Dispatchers.IO) {
        val clean = name.trim().ifBlank { "Playlist" }
        val entity = PlaylistEntity(
            id = "pl_${UUID.randomUUID().toString().take(12)}",
            name = clean,
            updatedAtMs = System.currentTimeMillis(),
        )
        playlistDao.upsertPlaylist(entity)
        PlaylistItem(id = entity.id, name = entity.name, videoCount = 0, updatedAtMs = entity.updatedAtMs)
    }

    suspend fun addVideoToPlaylist(playlistId: String, videoId: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        playlistDao.addVideo(PlaylistVideoCrossRef(playlistId, videoId, now))
        playlistDao.touchPlaylist(playlistId, now)
    }

    suspend fun removeVideoFromPlaylist(playlistId: String, videoId: String) = withContext(Dispatchers.IO) {
        playlistDao.removeVideo(playlistId, videoId)
        playlistDao.touchPlaylist(playlistId, System.currentTimeMillis())
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        playlistDao.clearPlaylistVideos(playlistId)
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun toggleFavorite(videoId: String): Boolean = withContext(Dispatchers.IO) {
        val current = videoDao.getById(videoId)?.isFavorite ?: false
        val next = !current
        videoDao.updateFavorite(videoId, next)
        next
    }

    fun observeBookmarks(videoId: String): Flow<List<VideoBookmark>> =
        bookmarkDao.observeForVideo(videoId).map { list -> list.map { it.toDomain() } }

    suspend fun addBookmark(videoId: String, positionMs: Long, label: String): VideoBookmark =
        withContext(Dispatchers.IO) {
            val clean = label.trim().ifBlank { "Bookmark ${VideoFormats.formatDurationMs(positionMs)}" }
            val entity = VideoBookmarkEntity(
                id = "bm_${UUID.randomUUID().toString().take(12)}",
                videoId = videoId,
                positionMs = positionMs.coerceAtLeast(0L),
                label = clean,
                createdAtMs = System.currentTimeMillis(),
            )
            bookmarkDao.upsert(entity)
            entity.toDomain()
        }

    suspend fun deleteBookmark(bookmarkId: String) = withContext(Dispatchers.IO) {
        bookmarkDao.deleteById(bookmarkId)
    }

    suspend fun setSourceLocked(sourceId: String, locked: Boolean) = withContext(Dispatchers.IO) {
        sourceDao.updateLocked(sourceId, locked)
    }

    suspend fun getAllNetworkCredentials(): Map<String, NetworkCredentials> = withContext(Dispatchers.IO) {
        val result = HashMap<String, NetworkCredentials>()
        for (entity in sourceDao.getAll()) {
            val rawCreds = entity.credentialsJson ?: continue
            val host = Uri.parse(entity.uri).host?.lowercase() ?: continue
            val creds = runCatching { json.decodeFromString<NetworkCredentials>(rawCreds) }.getOrNull() ?: continue
            result[host] = creds
        }
        result
    }

    suspend fun getVideoById(videoId: String): VideoItem? =
        videoDao.getById(videoId)?.toDomain()

    suspend fun getSourceById(sourceId: String): MediaSource? =
        sourceDao.getById(sourceId)?.toDomain()

    fun observeProgressMap(): Flow<Map<String, PlaybackProgress>> =
        progressDao.observeAll().map { entries ->
            entries.associate { it.videoId to it.toDomain() }
        }

    suspend fun getProgress(videoId: String): PlaybackProgress? =
        progressDao.get(videoId)?.toDomain()

    suspend fun getFolderProfile(sourceId: String): FolderPlaybackProfile? =
        folderProfileDao.get(sourceId)?.toDomain()

    suspend fun saveFolderProfile(profile: FolderPlaybackProfile) = withContext(Dispatchers.IO) {
        folderProfileDao.upsert(profile.toEntity())
    }

    suspend fun clearFolderProfile(sourceId: String) = withContext(Dispatchers.IO) {
        folderProfileDao.delete(sourceId)
    }

    suspend fun removeBrokenVideoEntry(videoId: String) = withContext(Dispatchers.IO) {
        videoDao.deleteById(videoId)
        progressDao.delete(videoId)
    }

    suspend fun saveProgress(videoId: String, positionMs: Long, durationMs: Long) {
        if (positionMs < 1_000L) return
        if (durationMs > 0L && positionMs >= durationMs - PlaybackProgress.END_THRESHOLD_MS) {
            progressDao.delete(videoId)
            notifyWidgetsChanged()
            return
        }
        progressDao.upsert(
            PlaybackProgressEntity(
                videoId = videoId,
                positionMs = positionMs,
                durationMs = durationMs.coerceAtLeast(0L),
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
        if (durationMs > 0L) {
            videoDao.updateDuration(videoId, durationMs)
        }
        notifyWidgetsChanged()
    }

    suspend fun clearProgress(videoId: String) {
        progressDao.delete(videoId)
        notifyWidgetsChanged()
    }

    suspend fun clearWatchHistory() = withContext(Dispatchers.IO) {
        progressDao.deleteAll()
        videoDao.clearAllLastViewed()
        notifyWidgetsChanged()
    }

    suspend fun handoffVideoToVidsServer(video: VideoItem, positionMs: Long): Result<String> =
        withContext(Dispatchers.IO) {
            val sources = sourceDao.getAll().map { it.toDomain() }
            val vidsSource = sources.firstOrNull { it.id == video.sourceId && it.type == MediaSourceType.VIDS_SERVER }
                ?: sources.firstOrNull { it.type == MediaSourceType.VIDS_SERVER }
                ?: return@withContext Result.failure(IllegalStateException("Connect a Vids LAN server in Sources first"))

            val remoteId = video.id.removePrefix("${vidsSource.id}_")
            vidsApiClient.handoffToServer(
                baseUrl = vidsSource.uri,
                remoteVideoId = remoteId,
                positionMs = positionMs.coerceAtLeast(0L),
                title = video.title,
            ).map { vidsSource.name }
        }

    suspend fun syncProgressWithVidsServers(): Result<Int> = withContext(Dispatchers.IO) {
        val vidsSources = sourceDao.getAll()
            .map { it.toDomain() }
            .filter { it.type == MediaSourceType.VIDS_SERVER }
        if (vidsSources.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No Vids LAN server configured"))
        }

        val localAll = progressDao.getAll().associateBy { it.videoId }
        var updatedCount = 0
        for (source in vidsSources) {
            val prefix = "${source.id}_"
            val localForSource = localAll.values
                .filter { it.videoId.startsWith(prefix) }
                .map {
                    VidsProgressEntry(
                        videoId = it.videoId.removePrefix(prefix),
                        positionMs = it.positionMs,
                        durationMs = it.durationMs,
                        updatedAtMs = it.updatedAtMs,
                    )
                }
            val remote = vidsApiClient.syncProgressWithServer(source.uri, localForSource).getOrElse { err ->
                return@withContext Result.failure(err)
            }
            for (entry in remote) {
                val localKey = "$prefix${entry.videoId}"
                val existing = localAll[localKey]
                if (existing == null || entry.updatedAtMs > existing.updatedAtMs) {
                    progressDao.upsert(
                        PlaybackProgressEntity(
                            videoId = localKey,
                            positionMs = entry.positionMs,
                            durationMs = entry.durationMs,
                            updatedAtMs = entry.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        ),
                    )
                    updatedCount++
                }
            }
        }
        if (updatedCount > 0) notifyWidgetsChanged()
        Result.success(updatedCount)
    }

    private fun notifyWidgetsChanged() {
        try {
            context.sendBroadcast(
                Intent(ACTION_CONTINUE_WATCHING_UPDATED).setPackage(context.packageName),
            )
        } catch (_: Exception) {
        }
    }

    suspend fun markVideoViewed(videoId: String) {
        videoDao.updateLastViewed(videoId, System.currentTimeMillis())
    }

    suspend fun renameVideo(video: VideoItem, newTitle: String): Result<VideoItem> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = newTitle.trim()
            require(cleanTitle.isNotEmpty()) { "Name cannot be empty" }
            val ext = video.extension.ifBlank { video.fileName.substringAfterLast('.', "") }
            val newFileName = if (ext.isNotBlank()) "$cleanTitle.$ext" else cleanTitle
            val parsed = Uri.parse(video.uri)
            val updatedUri = when (parsed.scheme) {
                "file" -> {
                    val srcFile = parsed.path?.let(::File) ?: error("Invalid file path")
                    val dstFile = File(srcFile.parentFile, newFileName)
                    if (!srcFile.renameTo(dstFile)) error("Could not rename file on storage")
                    Uri.fromFile(dstFile).toString()
                }
                "content" -> {
                    val renamed = DocumentsContract.renameDocument(context.contentResolver, parsed, newFileName)
                        ?: error("Storage provider does not allow renaming")
                    renamed.toString()
                }
                else -> error("Remote videos cannot be renamed")
            }
            videoDao.updateRenamed(video.id, cleanTitle, newFileName, updatedUri)
            video.copy(title = cleanTitle, fileName = newFileName, uri = updatedUri)
        }
    }

    suspend fun deleteVideo(video: VideoItem): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(video.uri)
            when (parsed.scheme) {
                "file" -> {
                    val file = parsed.path?.let(::File) ?: error("Invalid file path")
                    if (file.exists() && !file.delete()) error("Could not delete file")
                }
                "content" -> {
                    val deleted = DocumentsContract.deleteDocument(context.contentResolver, parsed)
                    if (!deleted) error("Could not delete document")
                }
                else -> error("Remote videos cannot be deleted")
            }
            videoDao.deleteById(video.id)
            progressDao.delete(video.id)
        }
    }

    suspend fun addFilesystemFolder(
        path: String,
        displayName: String? = null,
        includeSubfolders: Boolean = true,
    ): Result<MediaSource> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = path.trimEnd('/').ifEmpty { "/" }
            val name = displayName?.trim().takeIf { !it.isNullOrEmpty() }
                ?: normalized.substringAfterLast('/').ifBlank { "Storage" }
            val source = MediaSource(
                id = SafVideoScanner.stableSourceId("fs://$normalized"),
                name = name,
                uri = normalized,
                type = MediaSourceType.FILESYSTEM_FOLDER,
                includeSubfolders = includeSubfolders,
                isAvailable = true,
                videoCount = 0,
                lastSyncedAtMs = System.currentTimeMillis(),
            )
            sourceDao.upsert(source.toEntity())
            preferencesRepository.setActiveSourceId(source.id)
            syncSource(source.id).getOrThrow()
            sourceDao.getById(source.id)?.toDomain() ?: source
        }
    }

    suspend fun addSafFolder(
        treeUri: Uri,
        includeSubfolders: Boolean = true,
    ): Result<MediaSource> = withContext(Dispatchers.IO) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: Exception) {
            }
            val uriStr = treeUri.toString()
            val source = MediaSource(
                id = SafVideoScanner.stableSourceId(uriStr),
                name = safScanner.resolveDisplayName(treeUri),
                uri = uriStr,
                type = safScanner.classifyTreeUri(treeUri),
                includeSubfolders = includeSubfolders,
                isAvailable = true,
                videoCount = 0,
                lastSyncedAtMs = System.currentTimeMillis(),
            )
            sourceDao.upsert(source.toEntity())
            preferencesRepository.setActiveSourceId(source.id)
            syncSource(source.id).getOrThrow()
            sourceDao.getById(source.id)?.toDomain() ?: source
        }
    }

    suspend fun addVidsServer(
        rawUrl: String,
        displayName: String? = null,
    ): Result<MediaSource> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = vidsApiClient.normalizeBaseUrl(rawUrl)
            val health = vidsApiClient.checkHealth(normalized)
            val derivedName = displayName?.trim().takeIf { !it.isNullOrEmpty() }
                ?: health.mediaDir.substringAfterLast('/').ifBlank {
                    Uri.parse(normalized).host ?: "Vids Server"
                }
            val source = MediaSource(
                id = SafVideoScanner.stableSourceId(normalized),
                name = derivedName,
                uri = normalized,
                type = MediaSourceType.VIDS_SERVER,
                includeSubfolders = true,
                isAvailable = true,
                videoCount = 0,
                lastSyncedAtMs = System.currentTimeMillis(),
            )
            sourceDao.upsert(source.toEntity())
            preferencesRepository.setActiveSourceId(source.id)
            syncSource(source.id).getOrThrow()
            sourceDao.getById(source.id)?.toDomain() ?: source
        }
    }

    suspend fun addSmbSource(
        host: String,
        share: String,
        subPath: String = "",
        displayName: String? = null,
        credentials: NetworkCredentials = NetworkCredentials(),
    ): Result<MediaSource> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanHost = host.trim().removePrefix("smb://").trim('/')
            val cleanShare = share.trim().trim('/')
            require(cleanHost.isNotEmpty() && cleanShare.isNotEmpty()) { "Host and share name are required" }
            val cleanSub = subPath.trim().trim('/')
            val uriStr = buildString {
                append("smb://")
                append(cleanHost)
                append('/')
                append(cleanShare)
                if (cleanSub.isNotEmpty()) {
                    append('/')
                    append(cleanSub)
                }
            }
            val name = displayName?.trim().takeIf { !it.isNullOrEmpty() } ?: "$cleanShare ($cleanHost)"
            val credsJson = if (credentials.username.isNotBlank()) json.encodeToString(credentials) else null
            val source = MediaSource(
                id = SafVideoScanner.stableSourceId(uriStr),
                name = name,
                uri = uriStr,
                type = MediaSourceType.SMB_SHARE,
                includeSubfolders = true,
                isAvailable = true,
                videoCount = 0,
                lastSyncedAtMs = System.currentTimeMillis(),
            )
            sourceDao.upsert(source.toEntity(credentialsJson = credsJson))
            preferencesRepository.setActiveSourceId(source.id)
            syncSource(source.id).getOrThrow()
            sourceDao.getById(source.id)?.toDomain() ?: source
        }
    }

    suspend fun addWebDavSource(
        rawUrl: String,
        displayName: String? = null,
        credentials: NetworkCredentials = NetworkCredentials(),
    ): Result<MediaSource> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawUrl.trim()
            require(trimmed.isNotEmpty()) { "WebDAV URL is required" }
            val withScheme = when {
                trimmed.startsWith("webdav://", ignoreCase = true) -> trimmed
                trimmed.startsWith("webdavs://", ignoreCase = true) -> trimmed
                trimmed.startsWith("https://", ignoreCase = true) -> "webdavs://" + trimmed.removePrefix("https://")
                trimmed.startsWith("http://", ignoreCase = true) -> "webdav://" + trimmed.removePrefix("http://")
                else -> "webdav://$trimmed"
            }.trimEnd('/')
            val parsed = Uri.parse(withScheme)
            val name = displayName?.trim().takeIf { !it.isNullOrEmpty() }
                ?: parsed.lastPathSegment?.takeIf { it.isNotBlank() }
                ?: parsed.host
                ?: "WebDAV"
            val credsJson = if (credentials.username.isNotBlank()) json.encodeToString(credentials) else null
            val source = MediaSource(
                id = SafVideoScanner.stableSourceId(withScheme),
                name = name,
                uri = withScheme,
                type = MediaSourceType.WEBDAV_SERVER,
                includeSubfolders = true,
                isAvailable = true,
                videoCount = 0,
                lastSyncedAtMs = System.currentTimeMillis(),
            )
            sourceDao.upsert(source.toEntity(credentialsJson = credsJson))
            preferencesRepository.setActiveSourceId(source.id)
            syncSource(source.id).getOrThrow()
            sourceDao.getById(source.id)?.toDomain() ?: source
        }
    }

    suspend fun pairVidplayerLinkDevice(
        rawUrl: String,
        pin: String,
    ): Result<Pair<MediaSource, VidplayerLinkPeer>> = withContext(Dispatchers.IO) {
        runCatching {
            val peer = vidplayerLinkClient.pair(rawUrl, pin).getOrThrow()
            val source = MediaSource(
                id = peer.id,
                name = peer.name,
                uri = peer.baseUrl,
                type = MediaSourceType.VIDS_SERVER,
                includeSubfolders = true,
                isAvailable = true,
                videoCount = 0,
                lastSyncedAtMs = System.currentTimeMillis(),
            )
            sourceDao.upsert(source.toEntity())
            preferencesRepository.setActiveSourceId(source.id)
            syncSource(source.id).getOrThrow()
            val refreshed = sourceDao.getById(source.id)?.toDomain() ?: source
            refreshed to peer
        }
    }

    suspend fun removeSource(sourceId: String) = withContext(Dispatchers.IO) {
        val existing = sourceDao.getById(sourceId)?.toDomain()
        if (existing?.type == MediaSourceType.VIDS_SERVER) {
            vidplayerLinkClient.removePeer(sourceId)
        }
        if (existing != null && (existing.type == MediaSourceType.LOCAL_FOLDER || existing.type == MediaSourceType.EXTERNAL_STORAGE)) {
            try {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(existing.uri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
        }
        videoDao.deleteBySource(sourceId)
        sourceDao.deleteById(sourceId)
    }

    suspend fun syncSource(sourceId: String): Result<Int> = withContext(Dispatchers.IO) {
        val sourceEntity = sourceDao.getById(sourceId)
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown source $sourceId"))
        val source = sourceEntity.toDomain()
        val creds = sourceEntity.credentialsJson?.let {
            runCatching { json.decodeFromString<NetworkCredentials>(it) }.getOrNull()
        }

        try {
            val scanned = when (source.type) {
                MediaSourceType.LOCAL_FOLDER, MediaSourceType.EXTERNAL_STORAGE -> safScanner.scan(source)
                MediaSourceType.FILESYSTEM_FOLDER -> filesystemScanner.scan(source)
                MediaSourceType.VIDS_SERVER -> {
                    val peer = vidplayerLinkClient.peerForSource(source.id)
                    if (peer != null) {
                        val remoteVids = vidplayerLinkClient.fetchVideos(peer)
                        syncLinkPeerProgress(source.id, peer)
                        remoteVids
                    } else {
                        vidsApiClient.fetchAllVideos(source)
                    }
                }
                MediaSourceType.SMB_SHARE -> smbWebDavScanner.scanSmb(source, creds)
                MediaSourceType.WEBDAV_SERVER -> smbWebDavScanner.scanWebDav(source, creds)
            }

            val existingById = videoDao.getForSource(sourceId).associateBy { it.id }
            val merged = scanned.map { item ->
                val prev = existingById[item.id]
                val diskThumb = thumbnailGenerator.findExistingCachedPath(item.id, item.modifiedAtMs)
                if (prev != null && prev.modifiedAtMs == item.modifiedAtMs) {
                    item.copy(
                        thumbnailPath = item.thumbnailPath ?: prev.thumbnailPath ?: diskThumb,
                        durationMs = if (item.durationMs > 0L) item.durationMs else prev.durationMs,
                        lastViewedAtMs = prev.lastViewedAtMs,
                        isFavorite = prev.isFavorite,
                    )
                } else {
                    item.copy(
                        thumbnailPath = item.thumbnailPath ?: diskThumb,
                        lastViewedAtMs = prev?.lastViewedAtMs ?: 0L,
                        isFavorite = prev?.isFavorite ?: false,
                    )
                }
            }

            if (merged.isEmpty()) {
                videoDao.deleteBySource(sourceId)
            } else {
                videoDao.upsertAll(merged.map { it.toEntity() })
                if (merged.size <= 900) {
                    videoDao.deleteStaleForSource(sourceId, merged.map { it.id })
                } else {
                    val keepSet = merged.mapTo(HashSet()) { it.id }
                    val stale = existingById.keys.filter { it !in keepSet }
                    if (stale.isNotEmpty()) {
                        videoDao.deleteBySource(sourceId)
                        videoDao.upsertAll(merged.map { it.toEntity() })
                    }
                }
            }

            sourceDao.updateSyncStatus(
                id = sourceId,
                isAvailable = true,
                videoCount = merged.size,
                syncedAtMs = System.currentTimeMillis(),
            )
            if (source.type in setOf(MediaSourceType.LOCAL_FOLDER, MediaSourceType.EXTERNAL_STORAGE, MediaSourceType.FILESYSTEM_FOLDER)) {
                workScheduler.enqueueThumbnailPreload()
            }
            val addedCount = merged.count { it.id !in existingById }
            if (addedCount > 0) {
                _newlySyncedVideos.tryEmit(addedCount)
            }
            Result.success(merged.size)
        } catch (e: SourceUnavailableException) {
            sourceDao.updateAvailability(sourceId, isAvailable = false)
            Result.failure(e)
        } catch (e: Exception) {
            sourceDao.updateAvailability(sourceId, isAvailable = false)
            Result.failure(e)
        }
    }

    suspend fun syncAllSources() {
        for (source in sourceDao.getAll()) {
            syncSource(source.id)
        }
    }

    private suspend fun syncLinkPeerProgress(sourceId: String, peer: VidplayerLinkPeer) {
        val prefix = "${sourceId}_"
        val localAll = progressDao.getAll().associateBy { it.videoId }
        val outgoing = localAll.values
            .filter { it.videoId.startsWith(prefix) }
            .map {
                LinkProgressEntryDto(
                    videoId = it.videoId.removePrefix(prefix),
                    positionMs = it.positionMs,
                    durationMs = it.durationMs,
                    updatedAtMs = it.updatedAtMs,
                )
            }
        val merged = vidplayerLinkClient.syncProgress(peer, outgoing)
        val toUpsert = ArrayList<PlaybackProgressEntity>()
        for (item in merged) {
            val localId = "$prefix${item.videoId}"
            val cur = localAll[localId]
            if (cur == null || item.updatedAtMs > cur.updatedAtMs) {
                toUpsert += PlaybackProgressEntity(
                    videoId = localId,
                    positionMs = item.positionMs,
                    durationMs = item.durationMs.coerceAtLeast(0L),
                    updatedAtMs = item.updatedAtMs,
                )
            }
        }
        if (toUpsert.isNotEmpty()) {
            progressDao.upsertAll(toUpsert)
        }
    }

    suspend fun ensureThumbnail(
        video: VideoItem,
        isBackgroundPreload: Boolean = false,
    ): String? {
        val scheme = Uri.parse(video.uri).scheme?.lowercase()
        if (scheme == "smb" || scheme == "webdav" || scheme == "webdavs") return video.thumbnailPath
        val meta = thumbnailGenerator.generateIfNeeded(video, isBackgroundPreload = isBackgroundPreload)
        if (meta.thumbnailPath != video.thumbnailPath || (meta.durationMs > 0L && meta.durationMs != video.durationMs)) {
            enqueueMetaUpdate(video.id, meta.thumbnailPath, meta.durationMs)
        }
        return meta.thumbnailPath
    }

    suspend fun preloadMissingThumbnails(batchLimit: Int) = coroutineScope {
        val candidates = videoDao.getMissingMetadata(batchLimit)
        candidates.map { entity ->
            async(Dispatchers.IO) {
                ensureThumbnail(entity.toDomain(), isBackgroundPreload = true)
            }
        }.awaitAll()
        flushPendingMetaUpdates()
    }

    private suspend fun enqueueMetaUpdate(id: String, thumbnailPath: String?, durationMs: Long) {
        val shouldFlushNow = pendingMetaMutex.withLock {
            pendingMetaUpdates[id] = Triple(id, thumbnailPath, durationMs)
            pendingMetaUpdates.size >= 12
        }
        if (shouldFlushNow) {
            flushPendingMetaUpdates()
        } else {
            scheduleMetaFlush()
        }
    }

    private fun scheduleMetaFlush() {
        if (flushMetaJob?.isActive == true) return
        flushMetaJob = repositoryScope.launch {
            delay(280L)
            flushPendingMetaUpdates()
        }
    }

    private suspend fun flushPendingMetaUpdates() {
        val batch = pendingMetaMutex.withLock {
            if (pendingMetaUpdates.isEmpty()) return
            val copy = pendingMetaUpdates.values.toList()
            pendingMetaUpdates.clear()
            copy
        }
        videoDao.updateThumbnailsBatch(batch)
    }

    suspend fun clearThumbnailCache(): Long = withContext(Dispatchers.IO) {
        val freed = thumbnailGenerator.clearCache()
        videoDao.clearLocalThumbnails()
        freed
    }

    fun thumbnailCacheSizeBytes(): Long = thumbnailGenerator.cacheSizeBytes()

    private fun sortVideos(
        items: List<VideoItem>,
        field: SortField,
        direction: SortDirection,
    ): List<VideoItem> {
        if (field == SortField.LAST_VIEWED) {
            val watched = items.filter { it.lastViewedAtMs > 0L }
            val unwatched = items.filter { it.lastViewedAtMs <= 0L }
            val sortedWatched = if (direction == SortDirection.DESC) {
                watched.sortedByDescending { it.lastViewedAtMs }
            } else {
                watched.sortedBy { it.lastViewedAtMs }
            }
            val sortedUnwatched = unwatched.sortedByDescending { it.createdAtMs }
            return sortedWatched + sortedUnwatched
        }

        val baseComparator: Comparator<VideoItem> = when (field) {
            SortField.CREATED_AT -> compareBy<VideoItem> { it.createdAtMs }.thenBy { it.title.lowercase() }
            SortField.LAST_VIEWED -> compareBy<VideoItem> { it.lastViewedAtMs }
            SortField.MODIFIED_AT -> compareBy<VideoItem> { it.modifiedAtMs }.thenBy { it.title.lowercase() }
            SortField.NAME -> compareBy { it.title.lowercase() }
            SortField.SIZE -> compareBy<VideoItem> { it.sizeBytes }.thenBy { it.title.lowercase() }
            SortField.DURATION -> compareBy<VideoItem> { it.durationMs }.thenBy { it.title.lowercase() }
        }
        val directed = if (direction == SortDirection.DESC) baseComparator.reversed() else baseComparator
        return items.sortedWith(directed)
    }

    companion object {
        const val ACTION_CONTINUE_WATCHING_UPDATED = "ebuka.vidplayer.app.ACTION_CONTINUE_WATCHING_UPDATED"
    }
}

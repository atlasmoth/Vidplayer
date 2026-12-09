package ebuka.vidplayer.core.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import ebuka.vidplayer.core.data.fs.FilesystemVideoScanner
import ebuka.vidplayer.core.data.local.db.MediaSourceDao
import ebuka.vidplayer.core.data.local.db.PlaybackProgressDao
import ebuka.vidplayer.core.data.local.db.PlaybackProgressEntity
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.db.toEntity
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.network.VidsApiClient
import ebuka.vidplayer.core.data.saf.SafVideoScanner
import ebuka.vidplayer.core.data.saf.SourceUnavailableException
import ebuka.vidplayer.core.data.thumbnails.ThumbnailGenerator
import ebuka.vidplayer.core.data.work.WorkScheduler
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LibraryRepository(
    private val context: Context,
    private val sourceDao: MediaSourceDao,
    private val videoDao: VideoDao,
    private val progressDao: PlaybackProgressDao,
    private val safScanner: SafVideoScanner,
    private val filesystemScanner: FilesystemVideoScanner,
    private val vidsApiClient: VidsApiClient,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val workScheduler: WorkScheduler,
    private val preferencesRepository: PreferencesRepository,
) {

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingMetaMutex = Mutex()
    private val pendingMetaUpdates = LinkedHashMap<String, Triple<String, String?, Long>>()
    private var flushMetaJob: Job? = null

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

    suspend fun saveProgress(videoId: String, positionMs: Long, durationMs: Long) {
        if (positionMs < 1_000L) return
        if (durationMs > 0L && positionMs >= durationMs - PlaybackProgress.END_THRESHOLD_MS) {
            progressDao.delete(videoId)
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
    }

    suspend fun clearProgress(videoId: String) {
        progressDao.delete(videoId)
    }

    suspend fun markVideoViewed(videoId: String) {
        videoDao.updateLastViewed(videoId, System.currentTimeMillis())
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
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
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

    suspend fun removeSource(sourceId: String) = withContext(Dispatchers.IO) {
        val existing = sourceDao.getById(sourceId)?.toDomain()
        if (existing != null && (existing.type == MediaSourceType.LOCAL_FOLDER || existing.type == MediaSourceType.EXTERNAL_STORAGE)) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(existing.uri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        videoDao.deleteBySource(sourceId)
        sourceDao.deleteById(sourceId)
    }

    suspend fun syncSource(sourceId: String): Result<Int> = withContext(Dispatchers.IO) {
        val source = sourceDao.getById(sourceId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown source $sourceId"))

        try {
            val scanned = when (source.type) {
                MediaSourceType.LOCAL_FOLDER, MediaSourceType.EXTERNAL_STORAGE -> safScanner.scan(source)
                MediaSourceType.FILESYSTEM_FOLDER -> filesystemScanner.scan(source)
                MediaSourceType.VIDS_SERVER -> vidsApiClient.fetchAllVideos(source)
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
                    )
                } else {
                    item.copy(
                        thumbnailPath = item.thumbnailPath ?: diskThumb,
                        lastViewedAtMs = prev?.lastViewedAtMs ?: 0L,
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
            if (source.type != MediaSourceType.VIDS_SERVER) {
                workScheduler.enqueueThumbnailPreload()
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

    suspend fun ensureThumbnail(
        video: VideoItem,
        isBackgroundPreload: Boolean = false,
    ): String? {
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
}

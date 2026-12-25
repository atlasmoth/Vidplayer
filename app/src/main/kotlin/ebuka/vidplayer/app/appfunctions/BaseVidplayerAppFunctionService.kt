package ebuka.vidplayer.app.appfunctions

import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionDeniedException
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import ebuka.vidplayer.app.MainActivity
import ebuka.vidplayer.core.data.network.VidplayerLinkBridge
import ebuka.vidplayer.core.data.network.VidplayerLinkClient
import ebuka.vidplayer.core.data.network.VidplayerLinkHostServer
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.model.LinkHandoffRequestDto
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.search.DuplicateFinderEngine
import ebuka.vidplayer.core.search.VisualIndexCoordinator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Android 16/17+ Jetpack AppFunctions entry point for Vidplayer.
 *
 * Exposes on-device multimodal video search (EmbeddingGemma 2), timestamped
 * playback launch, watch history, duplicate scanning, and Vidplayer Link
 * handoff/hosting to system AI assistants (such as Gemini).
 *
 * Privacy invariant: videos inside locked Vault sources are strictly excluded
 * from every AppFunction query, search, launch, duplicate scan, and handoff.
 */
@RequiresApi(36)
@AppFunctionServiceEntryPoint(
    serviceName = "VidplayerAppFunctionService",
    appFunctionXmlFileName = "vidplayer_app_functions",
)
abstract class BaseVidplayerAppFunctionService : AppFunctionService(), KoinComponent {

    private val libraryRepository: LibraryRepository by inject()
    private val visualIndexCoordinator: VisualIndexCoordinator by inject()
    private val duplicateFinderEngine: DuplicateFinderEngine by inject()
    private val linkClient: VidplayerLinkClient by inject()
    private val linkHostServer: VidplayerLinkHostServer by inject()
    private val linkBridge: VidplayerLinkBridge by inject()

    /**
     * Searches the user's non-locked Vidplayer video library using on-device AI
     * visual scene search (EmbeddingGemma 2) combined with title and folder
     * matching, returning exact scene timestamps you can jump directly to.
     *
     * @param query Natural-language visual scene description or video title to search for.
     * @param limit Maximum number of ranked video matches to return (1 to 25, defaults to 8).
     * @return Ranked video matches with videoId and matchedTimestampMs, excluding locked Vault videos.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = true)
    suspend fun searchVideos(
        query: String,
        limit: Int? = null,
    ): VideoSearchResponse {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            throw AppFunctionInvalidArgumentException("Search query must not be empty.")
        }
        val clampedLimit = (limit ?: 8).coerceIn(1, 25)
        val lockedSourceIds = resolveLockedSourceIds()

        val allAllowedVideos = libraryRepository.observeVideos(
            sourceId = null,
            query = "",
            sortField = SortField.MODIFIED_AT,
            sortDirection = SortDirection.DESC,
        ).first().filter { it.sourceId !in lockedSourceIds }
        val byId = allAllowedVideos.associateBy { it.id }

        val modelReady = visualIndexCoordinator.modelManager.isModelReady()
        val progress = visualIndexCoordinator.indexProgress.value
        val aiReady = modelReady && progress.totalEmbeddings > 0

        val hits = visualIndexCoordinator.searchByText(
            query = trimmed,
            activeSourceId = null,
            lockedSourceIds = lockedSourceIds,
        )

        val matched = ArrayList<VideoSearchMatch>()
        val seenIds = HashSet<String>()

        for (hit in hits) {
            if (matched.size >= clampedLimit) break
            val video = byId[hit.videoId] ?: continue
            if (video.sourceId in lockedSourceIds) continue
            if (!seenIds.add(video.id)) continue
            matched.add(
                VideoSearchMatch(
                    videoId = video.id,
                    title = video.title,
                    durationMs = video.durationMs,
                    matchedTimestampMs = hit.matchedTimestampMs.coerceAtLeast(0L),
                    matchKind = if (hit.isVisualMatch) "visual" else "title",
                    score = hit.score.coerceIn(0f, 1f),
                    folderName = video.folderPath,
                    isFavorite = video.isFavorite,
                ),
            )
        }

        // Fall back to local title/folder substring matches when visual hits are sparse.
        if (matched.size < clampedLimit) {
            val lower = trimmed.lowercase()
            for (video in allAllowedVideos) {
                if (matched.size >= clampedLimit) break
                if (video.id in seenIds) continue
                val titleMatch = video.title.lowercase().contains(lower)
                val folderMatch = video.folderPath.lowercase().contains(lower)
                if (titleMatch || folderMatch) {
                    seenIds.add(video.id)
                    matched.add(
                        VideoSearchMatch(
                            videoId = video.id,
                            title = video.title,
                            durationMs = video.durationMs,
                            matchedTimestampMs = 0L,
                            matchKind = "title",
                            score = if (titleMatch) 0.72f else 0.50f,
                            folderName = video.folderPath,
                            isFavorite = video.isFavorite,
                        ),
                    )
                }
            }
        }

        return VideoSearchResponse(
            query = trimmed,
            aiVisualSearchReady = aiReady,
            totalIndexedVideos = progress.indexedVideos,
            matches = matched,
        )
    }

    /**
     * Opens Vidplayer and starts playing a specific non-locked video, optionally
     * jumping straight to an exact timestamp in milliseconds.
     *
     * @param videoId The videoId returned by searchVideos or getWatchHistory.
     * @param startPositionMs Optional playback start position in milliseconds (0 to start from beginning or saved progress).
     * @return Launch confirmation including the resolved video title and start timestamp.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = true)
    suspend fun playVideo(
        videoId: String,
        startPositionMs: Long? = null,
    ): PlaybackLaunchResult {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty()) {
            throw AppFunctionInvalidArgumentException("videoId must not be empty.")
        }
        val video = resolveUnlockedVideoOrThrow(cleanId)
        val clampedStartMs = (startPositionMs ?: 0L).coerceAtLeast(0L)
            .let { pos -> if (video.durationMs > 0L) pos.coerceAtMost(video.durationMs) else pos }

        launchPlayer(video, clampedStartMs)
        val tsNote = if (clampedStartMs > 0L) " at ${VideoFormats.formatDurationMs(clampedStartMs)}" else ""
        return PlaybackLaunchResult(
            launched = true,
            videoId = video.id,
            title = video.title,
            startPositionMs = clampedStartMs,
            message = "Playing \"${video.title}\"$tsNote in Vidplayer.",
        )
    }

    /**
     * Resumes the most recently watched non-locked video in Vidplayer from the
     * user's saved playback position.
     *
     * @return Launch confirmation with the resumed video title and timestamp.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = true)
    suspend fun resumeLastWatched(): PlaybackLaunchResult {
        val lockedSourceIds = resolveLockedSourceIds()
        val progressMap = libraryRepository.observeProgressMap().first()
        val continueList = libraryRepository.observeContinueWatching(limit = 20).first()
            .filter { it.sourceId !in lockedSourceIds }
        val recentList = libraryRepository.observeRecentlyWatched(limit = 20).first()
            .filter { it.sourceId !in lockedSourceIds }

        val target = continueList.firstOrNull() ?: recentList.firstOrNull()
            ?: throw AppFunctionElementNotFoundException("No recently watched non-locked videos found in Vidplayer.")

        val savedPos = progressMap[target.id]?.positionMs?.coerceAtLeast(0L) ?: 0L
        launchPlayer(target, savedPos)
        val tsNote = if (savedPos > 0L) " at ${VideoFormats.formatDurationMs(savedPos)}" else ""
        return PlaybackLaunchResult(
            launched = true,
            videoId = target.id,
            title = target.title,
            startPositionMs = savedPos,
            message = "Resuming \"${target.title}\"$tsNote in Vidplayer.",
        )
    }

    /**
     * Lists recently watched non-locked videos in Vidplayer along with their
     * saved playback progress.
     *
     * @param inProgressOnly When true, returns only videos that are partially watched and resumable.
     * @param limit Maximum number of history entries to return (1 to 30, defaults to 10).
     * @return Recent watch history entries excluding any locked Vault videos.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = true)
    suspend fun getWatchHistory(
        inProgressOnly: Boolean? = null,
        limit: Int? = null,
    ): WatchHistoryResponse {
        val clampedLimit = (limit ?: 10).coerceIn(1, 30)
        val lockedSourceIds = resolveLockedSourceIds()
        val progressMap = libraryRepository.observeProgressMap().first()
        val sourceList = if (inProgressOnly == true) {
            libraryRepository.observeContinueWatching(limit = clampedLimit * 2).first()
        } else {
            libraryRepository.observeRecentlyWatched(limit = clampedLimit * 2).first()
        }

        val entries = sourceList
            .filter { it.sourceId !in lockedSourceIds }
            .take(clampedLimit)
            .map { video ->
                val prog = progressMap[video.id]
                val duration = (prog?.durationMs?.takeIf { it > 0L } ?: video.durationMs).coerceAtLeast(0L)
                val pos = (prog?.positionMs ?: 0L).coerceAtLeast(0L)
                val pct = if (duration > 0L) ((pos * 100L) / duration).toInt().coerceIn(0, 100) else 0
                val resumable = prog?.shouldResume() == true
                WatchHistoryEntry(
                    videoId = video.id,
                    title = video.title,
                    positionMs = pos,
                    durationMs = duration,
                    progressPercent = pct,
                    inProgress = resumable,
                )
            }

        return WatchHistoryResponse(entries = entries)
    }

    /**
     * Hands off a non-locked video and timestamp to a paired Mac or Android
     * device over Vidplayer Link so playback continues seamlessly on that device.
     *
     * @param videoId The Vidplayer videoId to send to the paired device.
     * @param positionMs Playback timestamp in milliseconds to start at on the paired device.
     * @param deviceName Optional partial or exact name of a paired device; uses the first paired device if blank.
     * @return Handoff delivery status and target device name.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = true)
    suspend fun handoffVideoToPairedDevice(
        videoId: String,
        positionMs: Long? = null,
        deviceName: String? = null,
    ): LinkHandoffResult {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty()) {
            throw AppFunctionInvalidArgumentException("videoId must not be empty.")
        }
        val video = resolveUnlockedVideoOrThrow(cleanId)
        val peers = linkClient.pairedPeers.value
        if (peers.isEmpty()) {
            throw AppFunctionElementNotFoundException("No paired Vidplayer Link devices found. Pair your Mac or Android device in Vidplayer Link first.")
        }
        val requestedName = deviceName?.trim().orEmpty()
        val targetPeer = if (requestedName.isNotEmpty()) {
            peers.firstOrNull { it.name.contains(requestedName, ignoreCase = true) }
                ?: throw AppFunctionElementNotFoundException("No paired Vidplayer Link device matching \"$requestedName\".")
        } else {
            linkClient.peerForSource(video.sourceId) ?: peers.first()
        }

        val clampedPos = (positionMs ?: 0L).coerceAtLeast(0L)
        val isPeerNative = video.sourceId == targetPeer.id
        val targetVideoId = if (isPeerNative) linkClient.remoteVideoId(video.id, targetPeer.id) else null
        var streamUrl: String? = null
        if (!isPeerNative) {
            if (!linkHostServer.state.value.isRunning) {
                if (!linkBridge.requestHostRunning(true)) {
                    linkHostServer.start()
                }
                delay(350L)
            }
            streamUrl = linkHostServer.streamUrlForLocalVideo(video.id)
                ?: video.uri.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        }

        val sent = linkClient.sendHandoff(
            peer = targetPeer,
            request = LinkHandoffRequestDto(
                videoId = targetVideoId,
                title = video.title,
                positionMs = clampedPos,
                streamUrl = streamUrl,
            ),
        )
        return LinkHandoffResult(
            sent = sent,
            targetDeviceName = targetPeer.name,
            videoId = video.id,
            title = video.title,
            positionMs = clampedPos,
            message = if (sent) {
                "Sent \"${video.title}\" to ${targetPeer.name} at ${VideoFormats.formatDurationMs(clampedPos)}."
            } else {
                "Could not reach ${targetPeer.name} over Vidplayer Link. Ensure both devices are on the same Wi-Fi or Tailscale network."
            },
        )
    }

    /**
     * Enables or disables Vidplayer Link host mode on this Android device so
     * paired Macs or Android devices can browse, search, and stream this library.
     *
     * @param enabled True to start Vidplayer Link hosting, false to stop it.
     * @return Live host status including LAN Wi-Fi and Tailscale URLs.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = true)
    suspend fun setVidplayerLinkHosting(enabled: Boolean): LinkHostStatus {
        if (!linkBridge.requestHostRunning(enabled)) {
            if (enabled) linkHostServer.start() else linkHostServer.stop()
        }
        delay(250L)
        val state = linkHostServer.state.value
        return LinkHostStatus(
            isRunning = state.isRunning,
            deviceName = state.deviceName,
            lanUrl = state.lanUrl.orEmpty(),
            tailscaleUrl = state.tailscaleUrl.orEmpty(),
            pairedDeviceCount = linkClient.pairedPeers.value.size,
        )
    }

    /**
     * Scans all non-locked videos in Vidplayer for exact file copies and
     * visually similar duplicates, returning cluster count and reclaimable space.
     *
     * @return Summary of duplicate video groups and estimated reclaimable bytes.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = true)
    suspend fun scanDuplicateVideos(): DuplicateSummaryResponse {
        val lockedSourceIds = resolveLockedSourceIds()
        val videos = libraryRepository.observeVideos(
            sourceId = null,
            query = "",
            sortField = SortField.MODIFIED_AT,
            sortDirection = SortDirection.DESC,
        ).first().filter { it.sourceId !in lockedSourceIds }

        val groups = duplicateFinderEngine.scan(videos)
        val duplicateFileCount = groups.sumOf { (it.videos.size - 1).coerceAtLeast(0) }
        val reclaimableBytes = groups.sumOf { it.reclaimableBytes }
        val summary = if (groups.isEmpty()) {
            "No duplicate videos found across ${videos.size} non-locked videos."
        } else {
            val mb = reclaimableBytes / (1024L * 1024L)
            "Found ${groups.size} duplicate group(s) ($duplicateFileCount redundant file(s), ~${mb} MB reclaimable)."
        }
        return DuplicateSummaryResponse(
            groupCount = groups.size,
            duplicateFileCount = duplicateFileCount,
            reclaimableBytes = reclaimableBytes,
            message = summary,
        )
    }

    private suspend fun resolveLockedSourceIds(): Set<String> =
        libraryRepository.observeSources().first()
            .filter { it.isLocked }
            .map { it.id }
            .toSet()

    private suspend fun resolveUnlockedVideoOrThrow(videoId: String): VideoItem {
        val lockedSourceIds = resolveLockedSourceIds()
        val video = libraryRepository.getVideoById(videoId)
            ?: throw AppFunctionElementNotFoundException("Video not found in Vidplayer.")
        if (video.sourceId in lockedSourceIds) {
            throw AppFunctionDeniedException("This video is inside a locked Vault source and cannot be accessed by external agents.")
        }
        return video
    }

    private fun launchPlayer(video: VideoItem, startPositionMs: Long) {
        val intent = MainActivity.createAppFunctionPlayIntent(
            context = applicationContext,
            videoId = video.id,
            sourceId = video.sourceId,
            startPositionMs = startPositionMs,
        )
        applicationContext.startActivity(intent)
    }
}

package ebuka.vidplayer.feature.player.impl

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.model.AudioTrackOption
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.PlayerDisplayMode
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.ResizeMode
import ebuka.vidplayer.core.model.SubtitleTrackOption
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.player.LivePlaybackCommand
import ebuka.vidplayer.core.player.LivePlaybackNotificationManager
import ebuka.vidplayer.core.player.PreviewPlayerController
import ebuka.vidplayer.core.player.PreviewState
import ebuka.vidplayer.core.player.VidplayerMediaFactory
import ebuka.vidplayer.feature.player.api.PlayerKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Collections
import java.util.Locale

data class PlayerUiState(
    val activeVideo: VideoItem? = null,
    val isLoading: Boolean = true,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val resumedFromMs: Long = 0L,
    val displayMode: PlayerDisplayMode = PlayerDisplayMode.THEATER,
    val liveNotificationsEnabled: Boolean = true,
    val queueOpen: Boolean = false,
    val controlsLocked: Boolean = false,
    val playbackSpeed: Float = 1f,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val muted: Boolean = false,
    val playerVolume: Float = 1f,
    val seekStepSeconds: Int = 5,
    val errorMessage: String? = null,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val subtitlesDisabled: Boolean = false,
    val activeCues: List<Cue> = emptyList(),
    val queueQuery: String = "",
    val queueVideos: List<VideoItem> = emptyList(),
    val progressMap: Map<String, PlaybackProgress> = emptyMap(),
    val previewState: PreviewState = PreviewState(),
)

private data class PlaybackSnapshot(
    val activeVideo: VideoItem? = null,
    val isLoading: Boolean = true,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val resumedFromMs: Long = 0L,
    val queueOpen: Boolean = false,
    val controlsLocked: Boolean = false,
    val errorMessage: String? = null,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val subtitlesDisabled: Boolean = false,
    val activeCues: List<Cue> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class PlayerViewModel(
    private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val mediaFactory: VidplayerMediaFactory,
    private val previewController: PreviewPlayerController,
    private val liveNotificationManager: LivePlaybackNotificationManager,
) : ViewModel() {

    val player: ExoPlayer = mediaFactory.createMainPlayer()

    val previewPlayer: Player?
        get() = previewController.activePlayer

    private val snapshot = MutableStateFlow(PlaybackSnapshot())
    private val queueQuery = MutableStateFlow("")
    private val activeSourceId = MutableStateFlow<String?>(null)
    private val inFlightThumbnails = Collections.synchronizedSet(HashSet<String>())
    private val failedThumbAttempts = Collections.synchronizedMap(HashMap<String, Pair<Int, Long>>())

    private var loadedKey: PlayerKey? = null
    private var lastSavedSecond: Long = -1L
    private var positionTicker: Job? = null
    private var pendingResumeMs: Long = 0L
    private var liveNotificationsEnabledCache: Boolean = true
    private var currentExternalSubtitles: List<MediaItem.SubtitleConfiguration> = emptyList()

    private val debouncedQueueQuery = queueQuery
        .debounce(200L)
        .distinctUntilChanged()

    private val queueVideos = combine(
        activeSourceId,
        debouncedQueueQuery,
        preferencesRepository.preferences,
    ) { sourceId, query, prefs ->
        Triple(sourceId ?: prefs.activeSourceId, query, prefs)
    }.flatMapLatest { (sourceId, query, prefs) ->
        libraryRepository.observeVideos(
            sourceId = sourceId,
            query = query,
            sortField = prefs.sortField,
            sortDirection = prefs.sortDirection,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList(),
    )

    val uiState: StateFlow<PlayerUiState> = combine(
        snapshot,
        preferencesRepository.preferences,
        queueQuery,
        queueVideos,
        combine(libraryRepository.observeProgressMap(), previewController.state, ::Pair),
    ) { snap, prefs: PlayerPreferences, query, queue, (progressMap, preview) ->
        liveNotificationsEnabledCache = prefs.liveNotificationsEnabled
        PlayerUiState(
            activeVideo = snap.activeVideo,
            isLoading = snap.isLoading,
            isPlaying = snap.isPlaying,
            isBuffering = snap.isBuffering,
            positionMs = snap.positionMs,
            bufferedPositionMs = snap.bufferedPositionMs,
            durationMs = snap.durationMs,
            resumedFromMs = snap.resumedFromMs,
            displayMode = prefs.displayMode,
            liveNotificationsEnabled = prefs.liveNotificationsEnabled,
            queueOpen = snap.queueOpen,
            controlsLocked = snap.controlsLocked,
            playbackSpeed = prefs.playbackSpeed,
            resizeMode = prefs.resizeMode,
            muted = prefs.muted,
            playerVolume = prefs.volume,
            seekStepSeconds = prefs.seekStepSeconds,
            errorMessage = snap.errorMessage,
            audioTracks = snap.audioTracks,
            subtitleTracks = snap.subtitleTracks,
            subtitlesDisabled = snap.subtitlesDisabled,
            activeCues = snap.activeCues,
            queueQuery = query,
            queueVideos = queue,
            progressMap = progressMap,
            previewState = preview,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(),
    )

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            snapshot.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) persistCurrentProgress()
            pushLiveNotification(force = true)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    val dur = player.duration.coerceAtLeast(0L)
                    if (pendingResumeMs > 0L) {
                        val resumeAt = pendingResumeMs
                        pendingResumeMs = 0L
                        if (dur <= 0L || resumeAt < dur - PlaybackProgress.END_THRESHOLD_MS) {
                            player.seekTo(resumeAt)
                            snapshot.update { it.copy(resumedFromMs = resumeAt) }
                        }
                    }
                    snapshot.update {
                        it.copy(
                            isLoading = false,
                            isBuffering = false,
                            durationMs = dur,
                            errorMessage = null,
                        )
                    }
                    pushLiveNotification(force = true)
                }
                Player.STATE_BUFFERING -> {
                    snapshot.update { it.copy(isBuffering = true) }
                }
                Player.STATE_ENDED -> {
                    snapshot.update { it.copy(isPlaying = false, isBuffering = false) }
                    val videoId = snapshot.value.activeVideo?.id
                    if (videoId != null) {
                        viewModelScope.launch { libraryRepository.clearProgress(videoId) }
                    }
                    viewModelScope.launch {
                        if (!preferencesRepository.preferences.first().autoPlayNext || !playNext()) {
                            liveNotificationManager.cancel()
                        }
                    }
                }
                Player.STATE_IDLE -> Unit
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTracksState(tracks)
        }

        override fun onCues(cueGroup: CueGroup) {
            snapshot.update { it.copy(activeCues = cueGroup.cues) }
        }

        override fun onPlayerError(error: PlaybackException) {
            snapshot.update {
                it.copy(
                    isLoading = false,
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = error.localizedMessage ?: "This video format or stream could not be played.",
                )
            }
            liveNotificationManager.cancel()
        }
    }

    init {
        player.addListener(playerListener)
        applyStoredPreferences()
        observeLiveNotificationCommands()
        startPositionTicker()
    }

    fun load(key: PlayerKey) {
        if (loadedKey == key && snapshot.value.activeVideo != null) return
        loadedKey = key
        viewModelScope.launch {
            persistCurrentProgress()
            snapshot.update { it.copy(isLoading = true, errorMessage = null, resumedFromMs = 0L) }

            val video = when {
                !key.externalUri.isNullOrBlank() -> resolveExternalVideo(Uri.parse(key.externalUri))
                key.videoId.isNotBlank() -> libraryRepository.getVideoById(key.videoId)
                else -> null
            }

            if (video == null) {
                snapshot.update {
                    it.copy(
                        activeVideo = null,
                        isLoading = false,
                        errorMessage = "That video could not be found in your library.",
                    )
                }
                return@launch
            }

            activeSourceId.value = key.sourceId ?: video.sourceId.takeIf { it != EXTERNAL_SOURCE_ID }
            openVideoInternal(video)
        }
    }

    fun selectVideo(video: VideoItem) {
        if (snapshot.value.activeVideo?.id == video.id) {
            closeQueue()
            return
        }
        viewModelScope.launch {
            persistCurrentProgress()
            previewController.stopPreview()
            snapshot.update { it.copy(queueOpen = false, resumedFromMs = 0L, errorMessage = null) }
            loadedKey = PlayerKey(videoId = video.id, sourceId = video.sourceId)
            openVideoInternal(video)
        }
    }

    private suspend fun openVideoInternal(video: VideoItem) {
        lastSavedSecond = -1L
        currentExternalSubtitles = discoverSidecarSubtitles(video.uri)
        if (video.sourceId != EXTERNAL_SOURCE_ID) {
            libraryRepository.markVideoViewed(video.id)
        }
        val saved = libraryRepository.getProgress(video.id)
        pendingResumeMs = if (saved?.shouldResume() == true) saved.positionMs else 0L

        snapshot.update {
            it.copy(
                activeVideo = video,
                isLoading = true,
                isBuffering = true,
                positionMs = pendingResumeMs,
                durationMs = video.durationMs,
                resumedFromMs = 0L,
                errorMessage = null,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                activeCues = emptyList(),
            )
        }

        val prefs = preferencesRepository.preferences.first()
        liveNotificationsEnabledCache = prefs.liveNotificationsEnabled
        player.volume = if (prefs.muted) 0f else prefs.volume
        player.playbackParameters = PlaybackParameters(prefs.playbackSpeed)
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(video.uri))
            .setSubtitleConfigurations(currentExternalSubtitles)
            .build()
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
        pushLiveNotification(force = true)
    }

    fun selectAudioTrack(groupIndex: Int, trackIndex: Int) {
        val group = player.currentTracks.groups.getOrNull(groupIndex) ?: return
        if (group.type != C.TRACK_TYPE_AUDIO) return
        val params = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
        player.trackSelectionParameters = params
        refreshTracksState(player.currentTracks)
    }

    fun selectSubtitleTrack(groupIndex: Int?, trackIndex: Int?) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)

        if (groupIndex == null || trackIndex == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            snapshot.update { it.copy(subtitlesDisabled = true, activeCues = emptyList()) }
        } else {
            val group = player.currentTracks.groups.getOrNull(groupIndex) ?: return
            if (group.type != C.TRACK_TYPE_TEXT) return
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .addOverride(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            snapshot.update { it.copy(subtitlesDisabled = false) }
        }
        player.trackSelectionParameters = builder.build()
        refreshTracksState(player.currentTracks)
    }

    fun addExternalSubtitle(subtitleUri: Uri) {
        val video = snapshot.value.activeVideo ?: return
        val displayName = resolveDocumentName(subtitleUri) ?: subtitleUri.lastPathSegment?.substringAfterLast('/') ?: "External subtitle"
        val mimeType = subtitleMimeTypeFor(displayName)
        val config = MediaItem.SubtitleConfiguration.Builder(subtitleUri)
            .setMimeType(mimeType)
            .setLabel(displayName.substringBeforeLast('.'))
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()

        currentExternalSubtitles = currentExternalSubtitles.filterNot { it.uri == subtitleUri } + config

        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.isPlaying
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(video.uri))
            .setSubtitleConfigurations(currentExternalSubtitles)
            .build()

        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
        player.setMediaItem(mediaItem, resumePos)
        player.prepare()
        player.playWhenReady = wasPlaying
    }

    private fun refreshTracksState(tracks: Tracks) {
        val audioOptions = mutableListOf<AudioTrackOption>()
        val subtitleOptions = mutableListOf<SubtitleTrackOption>()
        var audioCounter = 1
        var subCounter = 1

        tracks.groups.forEachIndexed { groupIndex, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (trackIndex in 0 until group.length) {
                        if (!group.isTrackSupported(trackIndex)) continue
                        val format = group.getTrackFormat(trackIndex)
                        audioOptions += AudioTrackOption(
                            groupIndex = groupIndex,
                            trackIndex = trackIndex,
                            label = formatAudioLabel(format, audioCounter++),
                            details = formatAudioDetails(format),
                            isSelected = group.isTrackSelected(trackIndex),
                        )
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (trackIndex in 0 until group.length) {
                        if (!group.isTrackSupported(trackIndex)) continue
                        val format = group.getTrackFormat(trackIndex)
                        subtitleOptions += SubtitleTrackOption(
                            groupIndex = groupIndex,
                            trackIndex = trackIndex,
                            label = formatSubtitleLabel(format, subCounter++),
                            details = formatSubtitleDetails(format),
                            isSelected = group.isTrackSelected(trackIndex),
                        )
                    }
                }
            }
        }

        val textDisabled = C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes
        snapshot.update {
            it.copy(
                audioTracks = audioOptions,
                subtitleTracks = subtitleOptions,
                subtitlesDisabled = textDisabled,
            )
        }
    }

    private fun formatAudioLabel(format: Format, index: Int): String {
        val langName = formatLanguageName(format.language)
        val rawLabel = format.label?.trim().orEmpty()
        return when {
            rawLabel.isNotEmpty() && langName != null && !rawLabel.contains(langName, ignoreCase = true) ->
                "$langName · $rawLabel"
            rawLabel.isNotEmpty() -> rawLabel
            langName != null -> langName
            else -> "Audio Track $index"
        }
    }

    private fun formatAudioDetails(format: Format): String {
        val parts = mutableListOf<String>()
        when (format.channelCount) {
            1 -> parts += "Mono"
            2 -> parts += "Stereo"
            6 -> parts += "5.1"
            8 -> parts += "7.1"
            in 3..32 -> parts += "${format.channelCount}ch"
        }
        format.sampleMimeType?.substringAfter('/')?.uppercase(Locale.ROOT)?.let { codec ->
            parts += codec.removePrefix("MP4A-LATM").ifEmpty { "AAC" }
        }
        if (format.bitrate > 0) {
            parts += "${format.bitrate / 1000} kbps"
        }
        return parts.joinToString(" · ")
    }

    private fun formatSubtitleLabel(format: Format, index: Int): String {
        val langName = formatLanguageName(format.language)
        val rawLabel = format.label?.trim().orEmpty()
        val forcedSuffix = if ((format.selectionFlags and C.SELECTION_FLAG_FORCED) != 0) " (Forced)" else ""
        val base = when {
            rawLabel.isNotEmpty() && langName != null && !rawLabel.contains(langName, ignoreCase = true) ->
                "$langName · $rawLabel"
            rawLabel.isNotEmpty() -> rawLabel
            langName != null -> langName
            else -> "Subtitle Track $index"
        }
        return "$base$forcedSuffix"
    }

    private fun formatSubtitleDetails(format: Format): String {
        val mime = format.sampleMimeType ?: return ""
        return when (mime) {
            MimeTypes.APPLICATION_SUBRIP -> "SRT"
            MimeTypes.TEXT_VTT -> "WebVTT"
            MimeTypes.TEXT_SSA -> "ASS / SSA"
            MimeTypes.APPLICATION_TTML -> "TTML"
            MimeTypes.APPLICATION_PGS -> "PGS"
            MimeTypes.APPLICATION_VOBSUB -> "VobSub"
            MimeTypes.APPLICATION_CEA608, MimeTypes.APPLICATION_CEA708 -> "Closed Captions"
            else -> mime.substringAfter('/').uppercase(Locale.ROOT)
        }
    }

    private fun formatLanguageName(tag: String?): String? {
        val clean = tag?.trim()?.takeIf { it.isNotEmpty() && !it.equals("und", ignoreCase = true) }
            ?: return null
        val display = Locale.forLanguageTag(clean).getDisplayLanguage(Locale.getDefault())
        return display.takeIf { it.isNotBlank() }?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    private fun discoverSidecarSubtitles(videoUriString: String): List<MediaItem.SubtitleConfiguration> {
        val parsed = Uri.parse(videoUriString)
        if (parsed.scheme != "file") return emptyList()
        val videoFile = parsed.path?.let(::File) ?: return emptyList()
        val parent = videoFile.parentFile ?: return emptyList()
        val baseName = videoFile.nameWithoutExtension
        val candidates = parent.listFiles()?.filter { child ->
            child.isFile &&
                child.extension.lowercase(Locale.ROOT) in SUBTITLE_EXTENSIONS &&
                (child.nameWithoutExtension.equals(baseName, ignoreCase = true) ||
                    child.nameWithoutExtension.startsWith("$baseName.", ignoreCase = true))
        }.orEmpty()

        return candidates.map { subFile ->
            val suffix = subFile.nameWithoutExtension
                .removePrefix(baseName)
                .trimStart('.', '_', '-', ' ')
            val label = suffix.ifBlank { "External" }
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subFile))
                .setMimeType(subtitleMimeTypeFor(subFile.name))
                .setLabel("$label (External)")
                .apply {
                    if (suffix.length in 2..3) setLanguage(suffix.lowercase(Locale.ROOT))
                }
                .build()
        }
    }

    private fun subtitleMimeTypeFor(fileName: String): String =
        when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "vtt" -> MimeTypes.TEXT_VTT
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "ttml", "xml", "dfxp" -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }

    private fun resolveDocumentName(uri: Uri): String? = try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    fun togglePlayPause(): Boolean {
        return if (player.isPlaying) {
            player.pause()
            false
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
            true
        }
    }

    fun pausePlayback() {
        if (player.isPlaying) {
            player.pause()
        }
        persistCurrentProgress()
    }

    fun seekTo(positionMs: Long) {
        val duration = player.duration.coerceAtLeast(0L)
        val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        player.seekTo(target)
        snapshot.update { it.copy(positionMs = target) }
        pushLiveNotification(force = true)
    }

    fun seekBy(deltaMs: Long) {
        seekTo(player.currentPosition + deltaMs)
    }

    fun restartFromBeginning() {
        player.seekTo(0L)
        snapshot.update { it.copy(positionMs = 0L, resumedFromMs = 0L) }
        val videoId = snapshot.value.activeVideo?.id
        if (videoId != null) {
            viewModelScope.launch { libraryRepository.clearProgress(videoId) }
        }
    }

    fun retry() {
        val current = snapshot.value.activeVideo ?: return
        viewModelScope.launch { openVideoInternal(current) }
    }

    fun toggleDisplayMode() {
        val next = uiState.value.displayMode.toggled()
        snapshot.update { it.copy(queueOpen = false) }
        viewModelScope.launch { preferencesRepository.setDisplayMode(next) }
    }

    fun setDisplayMode(mode: PlayerDisplayMode) {
        snapshot.update { it.copy(queueOpen = false) }
        viewModelScope.launch { preferencesRepository.setDisplayMode(mode) }
    }

    fun toggleQueue() {
        val nextOpen = !snapshot.value.queueOpen
        if (!nextOpen) previewController.stopPreview()
        snapshot.update { it.copy(queueOpen = nextOpen) }
    }

    fun closeQueue() {
        previewController.stopPreview()
        snapshot.update { it.copy(queueOpen = false) }
    }

    fun toggleControlsLocked() {
        snapshot.update { it.copy(controlsLocked = !it.controlsLocked) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3f)
        player.playbackParameters = PlaybackParameters(clamped)
        viewModelScope.launch { preferencesRepository.setPlaybackSpeed(clamped) }
    }

    fun cycleResizeMode() {
        val next = uiState.value.resizeMode.next()
        viewModelScope.launch { preferencesRepository.setResizeMode(next) }
    }

    fun toggleMute() {
        val nextMuted = !uiState.value.muted
        val vol = uiState.value.playerVolume
        player.volume = if (nextMuted) 0f else vol
        viewModelScope.launch { preferencesRepository.setVolume(vol, nextMuted) }
    }

    fun setPlayerVolume(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        val muted = clamped <= 0.001f
        player.volume = if (muted) 0f else clamped
        viewModelScope.launch { preferencesRepository.setVolume(clamped, muted) }
    }

    fun onQueueQueryChange(query: String) {
        queueQuery.value = query
    }

    fun playNext(): Boolean {
        val activeId = snapshot.value.activeVideo?.id ?: return false
        val list = queueVideos.value
        val index = list.indexOfFirst { it.id == activeId }
        if (index >= 0 && index + 1 < list.size) {
            selectVideo(list[index + 1])
            return true
        }
        return false
    }

    fun playPrevious(): Boolean {
        val activeId = snapshot.value.activeVideo?.id ?: return false
        val list = queueVideos.value
        val index = list.indexOfFirst { it.id == activeId }
        if (index > 0) {
            selectVideo(list[index - 1])
            return true
        }
        return false
    }

    fun startQueuePreview(video: VideoItem) = previewController.startPreview(video.id, video.uri)

    fun beginQueuePreviewScrub() = previewController.beginScrub()

    fun scrubQueuePreview(positionMs: Long) = previewController.scrubTo(positionMs)

    fun endQueuePreviewScrub() = previewController.endScrub()

    fun stopQueuePreview() = previewController.stopPreview()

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

    fun persistCurrentProgress() {
        val video = snapshot.value.activeVideo ?: return
        if (video.sourceId == EXTERNAL_SOURCE_ID) return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.coerceAtLeast(0L)
        if (pos < 1_000L) return
        viewModelScope.launch {
            libraryRepository.saveProgress(video.id, pos, dur)
        }
    }

    private fun observeLiveNotificationCommands() {
        viewModelScope.launch {
            liveNotificationManager.commands.collect { command ->
                val stepMs = uiState.value.seekStepSeconds * 1_000L
                when (command) {
                    LivePlaybackCommand.TOGGLE_PLAY_PAUSE -> togglePlayPause()
                    LivePlaybackCommand.SEEK_BACK -> seekBy(-stepMs)
                    LivePlaybackCommand.SEEK_FORWARD -> seekBy(stepMs)
                    LivePlaybackCommand.NEXT -> playNext()
                    LivePlaybackCommand.DISMISSED -> Unit
                }
            }
        }
    }

    private fun pushLiveNotification(force: Boolean = false) {
        val video = snapshot.value.activeVideo ?: return
        liveNotificationManager.update(
            videoId = video.id,
            title = video.title,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.coerceAtLeast(snapshot.value.durationMs),
            isPlaying = player.isPlaying,
            enabled = liveNotificationsEnabledCache,
            force = force,
        )
    }

    private fun applyStoredPreferences() {
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            liveNotificationsEnabledCache = prefs.liveNotificationsEnabled
            player.volume = if (prefs.muted) 0f else prefs.volume
            player.playbackParameters = PlaybackParameters(prefs.playbackSpeed)
        }
    }

    private fun startPositionTicker() {
        positionTicker?.cancel()
        positionTicker = viewModelScope.launch {
            while (isActive) {
                val pos = player.currentPosition.coerceAtLeast(0L)
                val buffered = player.bufferedPosition.coerceAtLeast(0L)
                val dur = player.duration.coerceAtLeast(snapshot.value.durationMs)
                snapshot.update {
                    it.copy(
                        positionMs = pos,
                        bufferedPositionMs = buffered,
                        durationMs = dur,
                    )
                }
                if (snapshot.value.activeVideo != null) {
                    pushLiveNotification(force = false)
                }
                val sec = pos / 1000L
                if (sec > 0L && sec != lastSavedSecond && sec % 5L == 0L) {
                    lastSavedSecond = sec
                    persistCurrentProgress()
                }
                delay(250L)
            }
        }
    }

    private fun resolveExternalVideo(uri: Uri): VideoItem {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
        var size = 0L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (_: Exception) {
        }
        return VideoItem(
            id = "ext_${uri.toString().hashCode()}",
            sourceId = EXTERNAL_SOURCE_ID,
            fileName = displayName,
            title = VideoFormats.titleFromFileName(displayName),
            uri = uri.toString(),
            sizeBytes = size,
            extension = VideoFormats.extensionFromFileName(displayName),
        )
    }

    override fun onCleared() {
        positionTicker?.cancel()
        persistCurrentProgress()
        liveNotificationManager.cancel()
        previewController.stopPreview()
        player.removeListener(playerListener)
        player.release()
        super.onCleared()
    }

    companion object {
        private const val EXTERNAL_SOURCE_ID = "__external__"
        private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "ttml")
    }
}

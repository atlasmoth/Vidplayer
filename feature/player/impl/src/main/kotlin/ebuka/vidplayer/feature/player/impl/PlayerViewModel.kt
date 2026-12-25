package ebuka.vidplayer.feature.player.impl

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.annotation.OptIn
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
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.network.VidplayerLinkBridge
import ebuka.vidplayer.core.data.network.VidplayerLinkClient
import ebuka.vidplayer.core.data.network.VidplayerLinkHostServer
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.model.AbLoopState
import ebuka.vidplayer.core.model.AudioTrackOption
import ebuka.vidplayer.core.model.CastDeviceOption
import ebuka.vidplayer.core.model.ChapterMarker
import ebuka.vidplayer.core.model.ClipExportState
import ebuka.vidplayer.core.model.EqualizerBandState
import ebuka.vidplayer.core.model.EqualizerPreset
import ebuka.vidplayer.core.model.FolderPlaybackProfile
import ebuka.vidplayer.core.model.LinkHandoffRequestDto
import ebuka.vidplayer.core.model.LinkRemoteCommandDto
import ebuka.vidplayer.core.model.LinkRemotePlaybackStateDto
import ebuka.vidplayer.core.model.PictureFilterConfig
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.PlayerDisplayMode
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.RemoteSubtitleResult
import ebuka.vidplayer.core.model.ResizeMode
import ebuka.vidplayer.core.model.SearchHistoryEntry
import ebuka.vidplayer.core.model.SearchHistoryKind
import ebuka.vidplayer.core.model.SleepTimerMode
import ebuka.vidplayer.core.model.SpeechPackId
import ebuka.vidplayer.core.model.SpeechPackState
import ebuka.vidplayer.core.model.SubtitleGenerationState
import ebuka.vidplayer.core.model.SubtitleStyleConfig
import ebuka.vidplayer.core.model.SubtitleTrackOption
import ebuka.vidplayer.core.model.VideoBookmark
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VideoTrackSelection
import ebuka.vidplayer.core.model.VideoTransformState
import ebuka.vidplayer.core.model.VisualModelStatus
import ebuka.vidplayer.core.model.VisualSearchHit
import ebuka.vidplayer.core.model.VoicePackOption
import ebuka.vidplayer.core.player.AmbientGlowPalette
import ebuka.vidplayer.core.player.AmbientGlowSampler
import ebuka.vidplayer.core.player.AudioEnhancerController
import ebuka.vidplayer.core.player.CastController
import ebuka.vidplayer.core.player.ChapterExtractor
import ebuka.vidplayer.core.player.DelayAudioProcessor
import ebuka.vidplayer.core.player.EqualizerController
import ebuka.vidplayer.core.player.FilmstripExtractor
import ebuka.vidplayer.core.player.FilmstripFrame
import ebuka.vidplayer.core.player.FrameCaptureHelper
import ebuka.vidplayer.core.player.LivePlaybackCommand
import ebuka.vidplayer.core.player.LivePlaybackNotificationManager
import ebuka.vidplayer.core.player.MiniPlayerCoordinator
import ebuka.vidplayer.core.player.PipCommand
import ebuka.vidplayer.core.player.PipController
import ebuka.vidplayer.core.player.PreviewPlayerController
import ebuka.vidplayer.core.player.PreviewState
import ebuka.vidplayer.core.player.SeekPreviewExtractor
import ebuka.vidplayer.core.player.SubtitleSearchService
import ebuka.vidplayer.core.player.VideoClipExporter
import ebuka.vidplayer.core.player.VidplayerMediaFactory
import ebuka.vidplayer.core.search.PlaybackYieldSignal
import ebuka.vidplayer.core.search.VisualIndexCoordinator
import ebuka.vidplayer.core.search.speech.AiDubController
import ebuka.vidplayer.core.search.speech.OfflineSubtitleGenerator
import ebuka.vidplayer.core.search.speech.SpeechModelManager
import ebuka.vidplayer.feature.player.api.PlayerKey
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
import java.util.UUID
import kotlin.math.roundToLong

data class PlayerUiState(
    val activeVideo: VideoItem? = null,
    val isLockedSource: Boolean = false,
    val isLoading: Boolean = true,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val resumedFromMs: Long = 0L,
    val displayMode: PlayerDisplayMode = PlayerDisplayMode.THEATER,
    val liveNotificationsEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = false,
    val queueOpen: Boolean = false,
    val controlsLocked: Boolean = false,
    val playbackSpeed: Float = 1f,
    val isSpeedBoostActive: Boolean = false,
    val speedBoostValue: Float = 2f,
    val resizeMode: ResizeMode = ResizeMode.FIT,
    val muted: Boolean = false,
    val playerVolume: Float = 1f,
    val seekStepSeconds: Int = 5,
    val errorMessage: String? = null,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val subtitlesDisabled: Boolean = false,
    val activeCues: List<Cue> = emptyList(),
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val audioBoostPercent: Int = 100,
    val audioOffsetMs: Long = 0L,
    val eqPreset: EqualizerPreset = EqualizerPreset.OFF,
    val eqBands: List<EqualizerBandState> = emptyList(),
    val pictureConfig: PictureFilterConfig = PictureFilterConfig(),
    val ambientGlow: AmbientGlowPalette = AmbientGlowPalette(),
    val bookmarks: List<VideoBookmark> = emptyList(),
    val onlineSubtitles: List<RemoteSubtitleResult> = emptyList(),
    val isSearchingSubtitles: Boolean = false,
    val subtitleSearchError: String? = null,
    val chapters: List<ChapterMarker> = emptyList(),
    val abLoop: AbLoopState = AbLoopState(),
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    val sleepTimerRemainingMs: Long? = null,
    val seekPreviewBitmap: Bitmap? = null,
    val seekPreviewPositionMs: Long = 0L,
    val filmstripFrames: List<FilmstripFrame> = emptyList(),
    val filmstripScrubEnabled: Boolean = true,
    val skipSilenceEnabled: Boolean = false,
    val videoTransform: VideoTransformState = VideoTransformState(),
    val hasFolderProfile: Boolean = false,
    val dualVideo: VideoItem? = null,
    val dualSyncEnabled: Boolean = true,
    val dualAudioFocus: Int = 0,
    val clipExportState: ClipExportState = ClipExportState(),
    val castDevices: List<CastDeviceOption> = emptyList(),
    val isCasting: Boolean = false,
    val castDeviceName: String? = null,
    val statusBannerMessage: String? = null,
    val queueQuery: String = "",
    val queueVideos: List<VideoItem> = emptyList(),
    val queueVisualHits: Map<String, VisualSearchHit> = emptyMap(),
    val isQueueVectorSearching: Boolean = false,
    val visualSearchReady: Boolean = false,
    val progressMap: Map<String, PlaybackProgress> = emptyMap(),
    val previewState: PreviewState = PreviewState(),
    val aiDubEnabled: Boolean = false,
    val aiDubVoiceId: String = "kokoro_af_bella",
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
)

private data class PlaybackSnapshot(
    val activeVideo: VideoItem? = null,
    val isLockedSource: Boolean = false,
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
    val isSpeedBoostActive: Boolean = false,
    val speedBoostValue: Float = 2f,
    val audioOffsetMs: Long = 0L,
    val subtitleDelayMs: Long = 0L,
    val chapters: List<ChapterMarker> = emptyList(),
    val abLoop: AbLoopState = AbLoopState(),
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    val sleepTimerRemainingMs: Long? = null,
    val seekPreviewPositionMs: Long = 0L,
    val statusBannerMessage: String? = null,
    val onlineSubtitles: List<RemoteSubtitleResult> = emptyList(),
    val isSearchingSubtitles: Boolean = false,
    val subtitleSearchError: String? = null,
    val videoTransform: VideoTransformState = VideoTransformState(),
    val hasFolderProfile: Boolean = false,
    val dualVideo: VideoItem? = null,
    val dualSyncEnabled: Boolean = true,
    val dualAudioFocus: Int = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
)

private data class CastUiSnapshot(
    val devices: List<CastDeviceOption> = emptyList(),
    val isCasting: Boolean = false,
    val connectedDeviceName: String? = null,
    val statusMessage: String? = null,
)

@OptIn(UnstableApi::class)
@kotlin.OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class PlayerViewModel(
    private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val mediaFactory: VidplayerMediaFactory,
    private val previewController: PreviewPlayerController,
    private val liveNotificationManager: LivePlaybackNotificationManager,
    private val seekPreviewExtractor: SeekPreviewExtractor,
    private val filmstripExtractor: FilmstripExtractor,
    private val miniPlayerCoordinator: MiniPlayerCoordinator,
    val pipController: PipController,
    private val frameCaptureHelper: FrameCaptureHelper,
    private val chapterExtractor: ChapterExtractor,
    private val audioEnhancer: AudioEnhancerController,
    private val equalizerController: EqualizerController,
    private val delayAudioProcessor: DelayAudioProcessor,
    private val ambientGlowSampler: AmbientGlowSampler,
    private val subtitleSearchService: SubtitleSearchService,
    private val clipExporter: VideoClipExporter,
    private val castController: CastController,
    private val playbackYieldSignal: PlaybackYieldSignal,
    private val visualIndexCoordinator: VisualIndexCoordinator,
    private val speechModelManager: SpeechModelManager,
    private val offlineSubtitleGenerator: OfflineSubtitleGenerator,
    private val aiDubController: AiDubController,
    private val vidplayerLinkBridge: VidplayerLinkBridge,
    private val vidplayerLinkClient: VidplayerLinkClient,
    private val vidplayerLinkHostServer: VidplayerLinkHostServer,
) : ViewModel() {

    private var _player: ExoPlayer = mediaFactory.createMainPlayer(
        audioProcessors = arrayOf(delayAudioProcessor),
    )
    val player: ExoPlayer
        get() = _player

    private var _secondaryPlayer: ExoPlayer? = null
    val secondaryPlayer: ExoPlayer?
        get() = _secondaryPlayer

    private val mainHandler = Handler(Looper.getMainLooper())
    private var handedOffToMiniPlayer = false
    private var closing = false
    private var progressPersistedOnClose = false

    val previewPlayer: Player?
        get() = previewController.activePlayer

    private val snapshot = MutableStateFlow(PlaybackSnapshot())
    private val _subtitleGenerationState = MutableStateFlow(SubtitleGenerationState())
    val subtitleGenerationState: StateFlow<SubtitleGenerationState> = _subtitleGenerationState.asStateFlow()
    val speechPacks: StateFlow<Map<SpeechPackId, SpeechPackState>> = speechModelManager.packs
    val availableVoices: StateFlow<List<VoicePackOption>> = speechModelManager.availableVoices
    private var subtitleGenJob: Job? = null
    private var audioDuckedForDub = false
    private val queueQuery = MutableStateFlow("")
    private val activeSourceId = MutableStateFlow<String?>(null)
    private val queueVisualHitsFlow = MutableStateFlow<List<VisualSearchHit>>(emptyList())
    private val isQueueVectorSearchingFlow = MutableStateFlow(false)
    private var queueVectorSearchJob: Job? = null
    private var queueHistoryLogJob: Job? = null
    private val inFlightThumbnails = Collections.synchronizedSet(HashSet<String>())
    private val failedThumbAttempts = Collections.synchronizedMap(HashMap<String, Pair<Int, Long>>())

    private var loadedKey: PlayerKey? = null
    val isStandaloneWindow: Boolean
        get() = loadedKey?.isStandaloneWindow == true
    private var lastSavedSecond: Long = -1L
    private var positionTicker: Job? = null
    private var chapterJob: Job? = null
    private var bannerClearJob: Job? = null
    private val pendingCueJobs = Collections.synchronizedList(ArrayList<Job>())
    private var pendingResumeMs: Long = 0L
    private var pendingResumeIsExplicitJump: Boolean = false
    private var pendingSeekTargetMs: Long = -1L
    private var pendingSeekTargetExpiresAtMs: Long = 0L
    private var pendingTrackRestoreVideoId: String? = null
    private var pendingAudioRestore: VideoTrackSelection? = null
    private var pendingSubtitleRestore: VideoTrackSelection? = null
    private var preBoostSpeed: Float = 1f
    private var sleepTimerEndElapsedMs: Long? = null
    private var liveNotificationsEnabledCache: Boolean = true
    private var currentExternalSubtitles: List<MediaItem.SubtitleConfiguration> = emptyList()

    private val debouncedQueueQuery = queueQuery
        .debounce(200L)
        .distinctUntilChanged()

    private val allQueueVideosFlow = combine(
        activeSourceId,
        preferencesRepository.preferences,
    ) { sourceId, prefs ->
        Triple(sourceId ?: prefs.activeSourceId, prefs.sortField, prefs.sortDirection)
    }.distinctUntilChanged().flatMapLatest { (sourceId, sortField, sortDirection) ->
        libraryRepository.observeVideos(
            sourceId = sourceId,
            query = "",
            sortField = sortField,
            sortDirection = sortDirection,
        )
    }

    private val textMatchedQueueVideosFlow = combine(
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
    }

    private val queueBundleFlow = combine(
        allQueueVideosFlow,
        textMatchedQueueVideosFlow,
        queueVisualHitsFlow,
        isQueueVectorSearchingFlow,
        combine(queueQuery, visualIndexCoordinator.modelState, ::Pair),
    ) { allVideos, textMatched, visualHits, isSearching, (liveQuery, modelState) ->
        val merged = if (liveQuery.isNotBlank() && visualHits.isNotEmpty()) {
            val allById = allVideos.associateBy { it.id }
            val seen = HashSet<String>(textMatched.size + visualHits.size)
            val out = ArrayList<VideoItem>(textMatched.size + visualHits.size)
            for (v in textMatched) {
                if (seen.add(v.id)) out += v
            }
            for (hit in visualHits) {
                val matched = allById[hit.videoId]
                if (matched != null && seen.add(matched.id)) {
                    out += matched
                }
            }
            out
        } else {
            textMatched
        }
        val hitsMap = if (liveQuery.isNotBlank() && visualHits.isNotEmpty()) {
            visualHits.associateBy { it.videoId }
        } else {
            emptyMap()
        }
        QueueBundleState(
            query = liveQuery,
            videos = merged,
            visualHits = hitsMap,
            isVectorSearching = isSearching,
            visualSearchReady = modelState.status == VisualModelStatus.READY,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = QueueBundleState(),
    )

    private data class QueueBundleState(
        val query: String = "",
        val videos: List<VideoItem> = emptyList(),
        val visualHits: Map<String, VisualSearchHit> = emptyMap(),
        val isVectorSearching: Boolean = false,
        val visualSearchReady: Boolean = false,
    )

    private val castUiState = combine(
        castController.castDevices,
        castController.isCasting,
        castController.connectedDeviceName,
        castController.statusMessage,
    ) { devices, isCasting, connectedName, message ->
        CastUiSnapshot(devices, isCasting, connectedName, message)
    }

    private val activeVideoIdFlow = MutableStateFlow<String?>(null)

    private val bookmarksFlow = activeVideoIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else libraryRepository.observeBookmarks(id)
    }

    private val extraEffectsFlow = combine(
        equalizerController.bands,
        ambientGlowSampler.palette,
        bookmarksFlow,
        filmstripExtractor.frames,
    ) { eqBands, glow, bookmarks, filmstrip ->
        ExtraEffectsData(eqBands, glow, bookmarks, filmstrip)
    }

    private data class ExtraEffectsData(
        val eqBands: List<EqualizerBandState>,
        val glow: AmbientGlowPalette,
        val bookmarks: List<VideoBookmark>,
        val filmstrip: List<FilmstripFrame>,
    )

    private val secondaryFlows = combine(
        libraryRepository.observeProgressMap(),
        previewController.state,
        clipExporter.state,
        castUiState,
        combine(seekPreviewExtractor.previewBitmap, extraEffectsFlow, ::Pair),
    ) { progressMap, preview, exportState, cast, (seekPreviewBmp, effects) ->
        SecondaryState(
            progressMap = progressMap,
            preview = preview,
            exportState = exportState,
            cast = cast,
            seekPreviewBitmap = seekPreviewBmp,
            eqBands = effects.eqBands,
            ambientGlow = effects.glow,
            bookmarks = effects.bookmarks,
            filmstrip = effects.filmstrip,
        )
    }

    private data class SecondaryState(
        val progressMap: Map<String, PlaybackProgress>,
        val preview: PreviewState,
        val exportState: ClipExportState,
        val cast: CastUiSnapshot,
        val seekPreviewBitmap: Bitmap?,
        val eqBands: List<EqualizerBandState>,
        val ambientGlow: AmbientGlowPalette,
        val bookmarks: List<VideoBookmark>,
        val filmstrip: List<FilmstripFrame>,
    )

    val uiState: StateFlow<PlayerUiState> = combine(
        snapshot,
        preferencesRepository.preferences,
        queueBundleFlow,
        secondaryFlows,
    ) { snap, prefs: PlayerPreferences, queueBundle, secondary ->
        liveNotificationsEnabledCache = prefs.liveNotificationsEnabled
        PlayerUiState(
            activeVideo = snap.activeVideo,
            isLockedSource = snap.isLockedSource,
            isLoading = snap.isLoading,
            isPlaying = snap.isPlaying,
            isBuffering = snap.isBuffering,
            positionMs = snap.positionMs,
            bufferedPositionMs = snap.bufferedPositionMs,
            durationMs = snap.durationMs,
            resumedFromMs = snap.resumedFromMs,
            displayMode = prefs.displayMode,
            liveNotificationsEnabled = prefs.liveNotificationsEnabled,
            backgroundAudioEnabled = prefs.backgroundAudioEnabled,
            queueOpen = snap.queueOpen,
            controlsLocked = snap.controlsLocked,
            playbackSpeed = prefs.playbackSpeed,
            isSpeedBoostActive = snap.isSpeedBoostActive,
            speedBoostValue = snap.speedBoostValue,
            resizeMode = prefs.resizeMode,
            muted = prefs.muted,
            playerVolume = if (prefs.muted) 0f else 1f,
            seekStepSeconds = prefs.seekStepSeconds,
            errorMessage = snap.errorMessage,
            audioTracks = snap.audioTracks,
            subtitleTracks = snap.subtitleTracks,
            subtitlesDisabled = snap.subtitlesDisabled,
            activeCues = snap.activeCues,
            subtitleStyle = SubtitleStyleConfig(
                fontScale = prefs.subtitleFontScale,
                backgroundOpacity = prefs.subtitleBgOpacity,
                bottomMarginDp = prefs.subtitleBottomMarginDp,
                delayMs = snap.subtitleDelayMs,
            ),
            audioBoostPercent = prefs.audioBoostPercent,
            audioOffsetMs = snap.audioOffsetMs,
            eqPreset = prefs.eqPreset,
            eqBands = secondary.eqBands,
            pictureConfig = PictureFilterConfig(
                brightness = prefs.pictureBrightness,
                contrast = prefs.pictureContrast,
                saturation = prefs.pictureSaturation,
                warmth = prefs.pictureWarmth,
                ambientGlowEnabled = prefs.ambientGlowEnabled,
            ),
            ambientGlow = secondary.ambientGlow,
            bookmarks = secondary.bookmarks,
            onlineSubtitles = snap.onlineSubtitles,
            isSearchingSubtitles = snap.isSearchingSubtitles,
            subtitleSearchError = snap.subtitleSearchError,
            chapters = snap.chapters,
            abLoop = snap.abLoop,
            sleepTimerMode = snap.sleepTimerMode,
            sleepTimerRemainingMs = snap.sleepTimerRemainingMs,
            seekPreviewBitmap = secondary.seekPreviewBitmap,
            seekPreviewPositionMs = snap.seekPreviewPositionMs,
            filmstripFrames = secondary.filmstrip,
            filmstripScrubEnabled = prefs.filmstripScrubEnabled,
            skipSilenceEnabled = prefs.skipSilenceEnabled,
            videoTransform = snap.videoTransform,
            hasFolderProfile = snap.hasFolderProfile,
            dualVideo = snap.dualVideo,
            dualSyncEnabled = snap.dualSyncEnabled,
            dualAudioFocus = snap.dualAudioFocus,
            clipExportState = secondary.exportState,
            castDevices = secondary.cast.devices,
            isCasting = secondary.cast.isCasting,
            castDeviceName = secondary.cast.connectedDeviceName,
            statusBannerMessage = snap.statusBannerMessage
                ?: secondary.exportState.lastResultMessage
                ?: secondary.cast.statusMessage,
            queueQuery = queueBundle.query,
            queueVideos = queueBundle.videos,
            queueVisualHits = queueBundle.visualHits,
            isQueueVectorSearching = queueBundle.isVectorSearching,
            visualSearchReady = queueBundle.visualSearchReady,
            progressMap = secondary.progressMap,
            previewState = secondary.preview,
            aiDubEnabled = prefs.aiDubEnabled,
            aiDubVoiceId = prefs.aiDubVoiceId,
            videoWidth = snap.videoWidth,
            videoHeight = snap.videoHeight,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(),
    )

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            audioEnhancer.attachToSession(audioSessionId)
            equalizerController.attachToSession(audioSessionId)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                val effectiveW = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt().coerceAtLeast(1)
                snapshot.update { it.copy(videoWidth = effectiveW, videoHeight = videoSize.height) }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playbackYieldSignal.setMainPlayerActive(isPlaying)
            snapshot.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) {
                aiDubController.stop { ducked -> mainHandler.post { applyDubDucking(ducked) } }
                persistCurrentProgress()
            }
            pushLiveNotification(force = true)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    audioEnhancer.attachToSession(player.audioSessionId)
                    equalizerController.attachToSession(player.audioSessionId)
                    val dur = player.duration.coerceAtLeast(0L)
                    if (pendingResumeMs > 0L) {
                        val resumeAt = pendingResumeMs
                        val isExplicit = pendingResumeIsExplicitJump
                        pendingResumeMs = 0L
                        pendingResumeIsExplicitJump = false
                        if (isExplicit || dur <= 0L || resumeAt < dur - PlaybackProgress.END_THRESHOLD_MS) {
                            player.seekTo(resumeAt.coerceAtMost(if (dur > 0L) (dur - 500L).coerceAtLeast(0L) else resumeAt))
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
                    if (snapshot.value.sleepTimerMode == SleepTimerMode.END_OF_VIDEO) {
                        setSleepTimer(SleepTimerMode.OFF)
                        showTransientBanner("Sleep timer paused at end of video")
                        liveNotificationManager.cancel()
                        return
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
            if (applyPendingTrackRestore(tracks)) {
                return
            }
            refreshTracksState(tracks)
        }

        override fun onCues(cueGroup: CueGroup) {
            val delayMs = snapshot.value.subtitleDelayMs
            if (delayMs <= 0L) {
                snapshot.update { it.copy(activeCues = cueGroup.cues) }
                triggerAiDubIfNeeded(cueGroup.cues)
            } else {
                val cuesCopy = cueGroup.cues
                val job = viewModelScope.launch {
                    delay(delayMs)
                    snapshot.update { it.copy(activeCues = cuesCopy) }
                    triggerAiDubIfNeeded(cuesCopy)
                }
                pendingCueJobs.add(job)
                job.invokeOnCompletion { pendingCueJobs.remove(job) }
            }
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

    private val remoteController = object : VidplayerLinkBridge.RemotePlayerController {
        override fun getRemotePlaybackState(): LinkRemotePlaybackStateDto {
            val snap = snapshot.value
            val active = snap.activeVideo ?: return LinkRemotePlaybackStateDto(isActive = false)
            return LinkRemotePlaybackStateDto(
                isActive = true,
                videoId = active.id,
                title = active.title,
                isPlaying = snap.isPlaying,
                positionMs = snap.positionMs,
                durationMs = snap.durationMs.coerceAtLeast(active.durationMs),
                volume = if (uiState.value.muted) 0.0 else 1.0,
                muted = uiState.value.muted,
                playbackSpeed = uiState.value.playbackSpeed.toDouble(),
            )
        }

        override fun handleRemoteCommand(command: LinkRemoteCommandDto): LinkRemotePlaybackStateDto {
            val latch = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                try {
                    when (command.action.lowercase()) {
                        "play" -> if (!player.isPlaying) togglePlayPause()
                        "pause" -> if (player.isPlaying) togglePlayPause()
                        "toggle" -> togglePlayPause()
                        "seek_by" -> seekBy((command.value ?: 5_000.0).toLong())
                        "seek_to" -> seekTo((command.value ?: 0.0).toLong().coerceAtLeast(0L), exact = true)
                        "next" -> playNext()
                        "previous" -> playPrevious()
                        "toggle_mute" -> toggleMute()
                        "volume" -> {
                            val v = (command.value ?: 1.0).toFloat().coerceIn(0f, 1f)
                            setMuted(v <= 0.01f)
                        }
                        "speed" -> {
                            val s = (command.value ?: 1.0).toFloat().coerceIn(0.25f, 3f)
                            setPlaybackSpeed(s)
                        }
                    }
                } finally {
                    latch.countDown()
                }
            }
            runCatching { latch.await(1_500L, java.util.concurrent.TimeUnit.MILLISECONDS) }
            return getRemotePlaybackState()
        }
    }

    init {
        player.addListener(playerListener)
        applyStoredPreferences()
        observeLiveNotificationCommands()
        observePipCommands()
        startPositionTicker()
    }

    fun load(key: PlayerKey) {
        if (loadedKey == key && snapshot.value.activeVideo != null) return
        loadedKey = key
        if (!key.isStandaloneWindow) {
            vidplayerLinkBridge.registerActivePlayer(remoteController)
        }
        if (key.isStandaloneWindow) {
            val attrs = androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()
            _player.setAudioAttributes(attrs, false)
        }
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
            openVideoInternal(video, overrideStartMs = key.startPositionMs)
        }
    }

    fun findSimilarToCurrentFrame(onNavigateBack: () -> Unit) {
        val video = snapshot.value.activeVideo ?: return
        if (!visualIndexCoordinator.modelManager.isModelReady()) {
            showTransientBanner("Enable Smart Search in the library to find similar scenes")
            return
        }
        val posMs = player.currentPosition.coerceAtLeast(0L)
        viewModelScope.launch {
            val frame = visualIndexCoordinator.extractFrameForSimilarSearch(video.uri, posMs)
            if (frame == null) {
                showTransientBanner("Could not capture current frame for similarity search")
                return@launch
            }
            val label = "Scene · ${video.title} (${VideoFormats.formatDurationMs(posMs)})"
            visualIndexCoordinator.submitFrameSearchFromPlayer(
                label = label,
                bitmap = frame,
                excludeVideoId = video.id,
            )
            onNavigateBack()
        }
    }

    fun selectVideo(video: VideoItem, startPositionMs: Long? = null) {
        if (snapshot.value.activeVideo?.id == video.id) {
            if (startPositionMs != null && startPositionMs > 0L) {
                seekTo(startPositionMs)
            }
            closeQueue()
            return
        }
        viewModelScope.launch {
            persistCurrentProgress()
            subtitleGenJob?.cancel()
            aiDubController.stop { ducked -> mainHandler.post { applyDubDucking(ducked) } }
            previewController.stopPreview()
            snapshot.update { it.copy(queueOpen = false, resumedFromMs = 0L, errorMessage = null) }
            loadedKey = PlayerKey(
                videoId = video.id,
                sourceId = video.sourceId,
                startPositionMs = startPositionMs,
                isStandaloneWindow = isStandaloneWindow,
            )
            openVideoInternal(video, overrideStartMs = startPositionMs)
        }
    }

    private suspend fun openVideoInternal(
        video: VideoItem,
        overrideStartMs: Long? = null,
    ) {
        lastSavedSecond = -1L
        pendingSeekTargetMs = -1L
        pendingSeekTargetExpiresAtMs = 0L
        cancelPendingCues()
        chapterJob?.cancel()
        val savedTrackSelection = preferencesRepository.getVideoTrackSelection(video.id)
        val sidecars = discoverSidecarSubtitles(video.uri).toMutableList()
        val savedExtUriStr = savedTrackSelection?.externalSubtitleUri
        if (!savedExtUriStr.isNullOrBlank()) {
            val extUri = Uri.parse(savedExtUriStr)
            val readable = when (extUri.scheme) {
                "file" -> extUri.path?.let { File(it).exists() } == true
                else -> runCatching {
                    context.contentResolver.openInputStream(extUri)?.use { true } ?: false
                }.getOrDefault(false)
            }
            if (readable && sidecars.none { it.uri == extUri }) {
                val label = savedTrackSelection.externalSubtitleLabel?.ifBlank { null }
                    ?: resolveDocumentName(extUri)?.substringBeforeLast('.')
                    ?: "External subtitle"
                sidecars += MediaItem.SubtitleConfiguration.Builder(extUri)
                    .setMimeType(subtitleMimeTypeFor(resolveDocumentName(extUri) ?: savedExtUriStr))
                    .setLabel(label)
                    .apply {
                        if (!savedTrackSelection.subtitleDisabled) {
                            setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        }
                    }
                    .build()
            }
        }
        currentExternalSubtitles = sidecars
        pendingTrackRestoreVideoId = video.id
        pendingAudioRestore = savedTrackSelection?.takeIf {
            it.audioTrackId != null || it.audioLanguage != null || it.audioLabel != null || it.audioOrdinal != null
        }
        pendingSubtitleRestore = savedTrackSelection?.takeIf { it.subtitleExplicit }
        if (video.sourceId != EXTERNAL_SOURCE_ID) {
            libraryRepository.markVideoViewed(video.id)
        }
        val saved = libraryRepository.getProgress(video.id)
        if (overrideStartMs != null && overrideStartMs > 0L) {
            pendingResumeMs = overrideStartMs
            pendingResumeIsExplicitJump = true
        } else {
            pendingResumeMs = if (saved?.shouldResume() == true) saved.positionMs else 0L
            pendingResumeIsExplicitJump = false
        }
        val sourceLocked = if (video.sourceId != EXTERNAL_SOURCE_ID) {
            libraryRepository.getSourceById(video.sourceId)?.isLocked == true
        } else false
        val folderProfile = if (video.sourceId != EXTERNAL_SOURCE_ID) {
            libraryRepository.getFolderProfile(video.sourceId)
        } else null
        activeVideoIdFlow.value = video.id

        val reclaimed = if (isStandaloneWindow) null else miniPlayerCoordinator.claimPlayerForVideo(video.id)
        if (reclaimed != null) {
            _player.removeListener(playerListener)
            _player.release()
            _player = reclaimed
            _player.addListener(playerListener)
            if (overrideStartMs != null && overrideStartMs > 0L) {
                reclaimed.seekTo(overrideStartMs)
            }
            pendingResumeMs = 0L
            pendingResumeIsExplicitJump = false
        }

        snapshot.update {
            it.copy(
                activeVideo = video,
                isLockedSource = sourceLocked,
                hasFolderProfile = folderProfile != null,
                isLoading = reclaimed == null,
                isBuffering = reclaimed == null,
                isPlaying = reclaimed?.isPlaying ?: false,
                positionMs = reclaimed?.currentPosition?.coerceAtLeast(0L) ?: pendingResumeMs,
                durationMs = reclaimed?.duration?.coerceAtLeast(video.durationMs) ?: video.durationMs,
                resumedFromMs = 0L,
                errorMessage = null,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                activeCues = emptyList(),
                chapters = emptyList(),
                abLoop = AbLoopState(),
                videoTransform = VideoTransformState(),
                isSpeedBoostActive = false,
                onlineSubtitles = emptyList(),
                subtitleSearchError = null,
            )
        }

        val prefs = preferencesRepository.preferences.first()
        liveNotificationsEnabledCache = prefs.liveNotificationsEnabled
        audioEnhancer.setBoostPercent(prefs.audioBoostPercent)
        val effectiveSpeed = folderProfile?.playbackSpeed ?: prefs.playbackSpeed
        val effectiveSkipSilence = folderProfile?.skipSilence ?: prefs.skipSilenceEnabled
        val effectiveEq = folderProfile?.eqPreset ?: prefs.eqPreset
        val effectiveAudioLang = folderProfile?.preferredAudioLang?.ifBlank { prefs.preferredAudioLang } ?: prefs.preferredAudioLang
        val effectiveSubLang = folderProfile?.preferredSubtitleLang?.ifBlank { prefs.preferredSubtitleLang } ?: prefs.preferredSubtitleLang

        equalizerController.applyPreset(effectiveEq)
        applyInitialTrackParameters(
            audioLang = if (pendingAudioRestore == null) effectiveAudioLang else "",
            subtitleLang = if (pendingSubtitleRestore == null) effectiveSubLang else "",
            disableTextInitially = pendingSubtitleRestore?.subtitleDisabled == true,
        )
        player.setSeekParameters(SeekParameters.EXACT)
        player.skipSilenceEnabled = effectiveSkipSilence
        player.volume = if (prefs.muted) 0f else 1f
        player.playbackParameters = PlaybackParameters(effectiveSpeed)

        if (folderProfile != null) {
            preferencesRepository.setPlaybackSpeed(effectiveSpeed)
            preferencesRepository.setSkipSilenceEnabled(effectiveSkipSilence)
            preferencesRepository.setEqualizerPreset(effectiveEq)
            preferencesRepository.setResizeMode(folderProfile.resizeMode)
        }

        if (reclaimed == null) {
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(video.uri))
                .setSubtitleConfigurations(currentExternalSubtitles)
                .build()
            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = !castController.isCasting.value
        } else {
            refreshTracksState(player.currentTracks)
            audioEnhancer.attachToSession(player.audioSessionId)
            equalizerController.attachToSession(player.audioSessionId)
        }
        seekPreviewExtractor.bind(video.uri)
        ambientGlowSampler.bind(video.uri)
        pushLiveNotification(force = true)

        chapterJob = viewModelScope.launch {
            val embedded = chapterExtractor.extractChapters(video.uri, video.durationMs)
            val found = embedded.ifEmpty {
                visualIndexCoordinator.extractVisualSceneChapters(video.id, video.durationMs)
            }
            if (snapshot.value.activeVideo?.id == video.id) {
                snapshot.update { it.copy(chapters = found) }
            }
        }
    }

    fun requestSeekPreview(positionMs: Long) {
        if (snapshot.value.activeVideo == null) return
        snapshot.update { it.copy(seekPreviewPositionMs = positionMs) }
        seekPreviewExtractor.requestFrameAt(positionMs)
    }

    fun clearSeekPreview() {
        seekPreviewExtractor.clearPreview()
        filmstripExtractor.clear()
    }

    fun setSkipSilenceEnabled(enabled: Boolean) {
        player.skipSilenceEnabled = enabled
        viewModelScope.launch { preferencesRepository.setSkipSilenceEnabled(enabled) }
        showTransientBanner(if (enabled) "Skip silence enabled" else "Skip silence off")
    }

    fun setFilmstripScrubEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setFilmstripScrubEnabled(enabled) }
    }

    fun rotateVideoClockwise() {
        snapshot.update { it.copy(videoTransform = it.videoTransform.rotatedClockwise()) }
    }

    fun toggleFlipHorizontal() {
        snapshot.update {
            it.copy(videoTransform = it.videoTransform.copy(flipHorizontal = !it.videoTransform.flipHorizontal))
        }
    }

    fun toggleFlipVertical() {
        snapshot.update {
            it.copy(videoTransform = it.videoTransform.copy(flipVertical = !it.videoTransform.flipVertical))
        }
    }

    fun resetVideoTransform() {
        snapshot.update { it.copy(videoTransform = VideoTransformState()) }
    }

    fun saveCurrentFolderProfile() {
        val video = snapshot.value.activeVideo ?: return
        if (video.sourceId == EXTERNAL_SOURCE_ID) return
        val cur = uiState.value
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            libraryRepository.saveFolderProfile(
                FolderPlaybackProfile(
                    sourceId = video.sourceId,
                    playbackSpeed = cur.playbackSpeed,
                    skipSilence = cur.skipSilenceEnabled,
                    eqPreset = cur.eqPreset,
                    resizeMode = cur.resizeMode,
                    preferredAudioLang = prefs.preferredAudioLang,
                    preferredSubtitleLang = prefs.preferredSubtitleLang,
                ),
            )
            snapshot.update { it.copy(hasFolderProfile = true) }
            showTransientBanner("Saved playback profile for this folder")
        }
    }

    fun clearCurrentFolderProfile() {
        val video = snapshot.value.activeVideo ?: return
        if (video.sourceId == EXTERNAL_SOURCE_ID) return
        viewModelScope.launch {
            libraryRepository.clearFolderProfile(video.sourceId)
            snapshot.update { it.copy(hasFolderProfile = false) }
            showTransientBanner("Cleared folder playback profile")
        }
    }

    fun minimizeToMiniPlayer(): Boolean {
        val video = snapshot.value.activeVideo ?: return false
        closeDualVideo()
        handedOffToMiniPlayer = true
        player.removeListener(playerListener)
        miniPlayerCoordinator.minimize(player, video)
        return true
    }

    fun openDualVideo(video: VideoItem) {
        closeDualVideo()
        val sec = mediaFactory.createDualSecondaryPlayer()
        sec.setMediaItem(MediaItem.fromUri(Uri.parse(video.uri)))
        sec.prepare()
        sec.playWhenReady = player.isPlaying
        _secondaryPlayer = sec
        snapshot.update { it.copy(dualVideo = video, dualAudioFocus = 0) }
        applyDualAudioFocus(0)
        showTransientBanner("Side-by-side: ${video.title}")
    }

    fun closeDualVideo() {
        val sec = _secondaryPlayer
        _secondaryPlayer = null
        if (sec != null) {
            try {
                sec.playWhenReady = false
                sec.stop()
                sec.clearMediaItems()
            } catch (_: Exception) {
            }
            mainHandler.postDelayed({ runCatching { sec.release() } }, PLAYER_RELEASE_DELAY_MS)
        }
        val vol = if (uiState.value.muted) 0f else 1f
        player.volume = if (audioDuckedForDub) vol * 0.22f else vol
        snapshot.update { it.copy(dualVideo = null, dualAudioFocus = 0) }
    }

    fun toggleDualSync() {
        snapshot.update { it.copy(dualSyncEnabled = !it.dualSyncEnabled) }
    }

    fun cycleDualAudioFocus() {
        val next = (snapshot.value.dualAudioFocus + 1) % 3
        snapshot.update { it.copy(dualAudioFocus = next) }
        applyDualAudioFocus(next)
    }

    private fun applyDualAudioFocus(mode: Int) {
        val baseVol = if (uiState.value.muted) 0f else 1f
        when (mode) {
            0 -> {
                player.volume = baseVol
                _secondaryPlayer?.volume = 0f
            }
            1 -> {
                player.volume = 0f
                _secondaryPlayer?.volume = baseVol
            }
            else -> {
                player.volume = baseVol * 0.8f
                _secondaryPlayer?.volume = baseVol * 0.8f
            }
        }
    }

    fun beginTemporarySpeedBoost() {
        if (snapshot.value.isSpeedBoostActive) return
        val current = uiState.value.playbackSpeed
        preBoostSpeed = current
        val boost = if (current >= 2.0f) 3.0f else 2.0f
        player.playbackParameters = PlaybackParameters(boost)
        snapshot.update { it.copy(isSpeedBoostActive = true, speedBoostValue = boost) }
    }

    fun endTemporarySpeedBoost() {
        if (!snapshot.value.isSpeedBoostActive) return
        player.playbackParameters = PlaybackParameters(preBoostSpeed)
        snapshot.update { it.copy(isSpeedBoostActive = false) }
    }

    fun setAudioBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        audioEnhancer.attachToSession(player.audioSessionId)
        audioEnhancer.setBoostPercent(clamped)
        viewModelScope.launch { preferencesRepository.setAudioBoostPercent(clamped) }
    }

    fun setEqualizerPreset(preset: EqualizerPreset) {
        equalizerController.attachToSession(player.audioSessionId)
        equalizerController.applyPreset(preset)
        viewModelScope.launch { preferencesRepository.setEqualizerPreset(preset) }
    }

    fun setEqualizerBandLevel(bandIndex: Int, levelMb: Int) {
        equalizerController.attachToSession(player.audioSessionId)
        equalizerController.setBandLevel(bandIndex, levelMb)
        viewModelScope.launch { preferencesRepository.setEqualizerPreset(EqualizerPreset.CUSTOM) }
    }

    fun updatePictureConfig(config: PictureFilterConfig) {
        viewModelScope.launch { preferencesRepository.setPictureConfig(config) }
    }

    fun resetPictureConfig() {
        val keepGlow = uiState.value.pictureConfig.ambientGlowEnabled
        viewModelScope.launch {
            preferencesRepository.setPictureConfig(PictureFilterConfig(ambientGlowEnabled = keepGlow))
        }
    }

    fun addCurrentBookmark(customLabel: String = "") {
        val video = snapshot.value.activeVideo ?: return
        val pos = player.currentPosition.coerceAtLeast(0L)
        viewModelScope.launch {
            val saved = libraryRepository.addBookmark(video.id, pos, customLabel)
            showTransientBanner("Bookmarked ${saved.label} (${VideoFormats.formatDurationMs(pos)})")
        }
    }

    fun jumpToBookmark(bookmark: VideoBookmark) {
        seekTo(bookmark.positionMs)
        showTransientBanner(bookmark.label)
    }

    fun deleteBookmark(bookmarkId: String) {
        viewModelScope.launch { libraryRepository.deleteBookmark(bookmarkId) }
    }

    fun searchOnlineSubtitles(query: String, languageCode: String = "") {
        val cleanQuery = query.ifBlank { snapshot.value.activeVideo?.title.orEmpty() }
        if (cleanQuery.isBlank()) return
        val lang = languageCode.ifBlank {
            val pref = uiState.value.subtitleStyle
            when (pref.delayMs) {
                else -> "eng"
            }
        }
        snapshot.update { it.copy(isSearchingSubtitles = true, subtitleSearchError = null) }
        viewModelScope.launch {
            subtitleSearchService.search(cleanQuery, lang).fold(
                onSuccess = { results ->
                    snapshot.update {
                        it.copy(
                            isSearchingSubtitles = false,
                            onlineSubtitles = results,
                            subtitleSearchError = if (results.isEmpty()) "No subtitles found for \"$cleanQuery\"" else null,
                        )
                    }
                },
                onFailure = { err ->
                    snapshot.update {
                        it.copy(
                            isSearchingSubtitles = false,
                            subtitleSearchError = err.message ?: "Subtitle search unavailable",
                        )
                    }
                },
            )
        }
    }

    fun generateOfflineSubtitles() {
        val video = snapshot.value.activeVideo ?: return
        if (!speechModelManager.isPackReady(SpeechPackId.STT_MOONSHINE)) {
            speechModelManager.schedulePackDownload(SpeechPackId.STT_MOONSHINE)
            showTransientBanner("Downloading Moonshine subtitle model (28 MB)…")
            return
        }
        if (subtitleGenJob?.isActive == true) return
        subtitleGenJob = viewModelScope.launch {
            _subtitleGenerationState.value = SubtitleGenerationState(
                isGenerating = true,
                progressFraction = 0.02f,
                statusLabel = "Preparing offline transcription…",
            )
            offlineSubtitleGenerator.generateSubtitles(video) { fraction, label ->
                _subtitleGenerationState.update {
                    it.copy(isGenerating = true, progressFraction = fraction, statusLabel = label)
                }
            }.fold(
                onSuccess = { srtUri ->
                    _subtitleGenerationState.value = SubtitleGenerationState(
                        isGenerating = false,
                        progressFraction = 1f,
                        statusLabel = "Subtitles ready & indexed",
                        lastGeneratedPath = srtUri.toString(),
                    )
                    addExternalSubtitle(srtUri)
                    showTransientBanner("Offline subtitles ready & searchable")
                },
                onFailure = { err ->
                    _subtitleGenerationState.value = SubtitleGenerationState(
                        isGenerating = false,
                        errorMessage = err.message ?: "Offline transcription failed",
                    )
                    showTransientBanner(err.message ?: "Subtitle generation failed")
                },
            )
        }
    }

    fun downloadSpeechPack(packId: SpeechPackId) {
        speechModelManager.schedulePackDownload(packId)
        showTransientBanner("Downloading ${packId.displayName}…")
    }

    fun cancelSpeechPackDownload(packId: SpeechPackId) {
        speechModelManager.cancelPackDownload(packId)
    }

    fun deleteSpeechPack(packId: SpeechPackId) {
        if (packId == SpeechPackId.TTS_POCKET || packId == SpeechPackId.TTS_KOKORO) {
            aiDubController.stop { ducked -> mainHandler.post { applyDubDucking(ducked) } }
        }
        speechModelManager.deletePack(packId)
        showTransientBanner("Removed ${packId.displayName}")
    }

    fun setAiDubEnabled(enabled: Boolean) {
        if (!enabled) {
            aiDubController.stop { ducked -> mainHandler.post { applyDubDucking(ducked) } }
        } else if (availableVoices.value.isEmpty()) {
            showTransientBanner("Download Pocket TTS or Kokoro voices below first")
            return
        }
        viewModelScope.launch { preferencesRepository.setAiDubEnabled(enabled) }
        showTransientBanner(if (enabled) "Offline AI subtitle dubbing ON" else "AI dubbing off")
    }

    fun selectAiDubVoice(voiceId: String) {
        viewModelScope.launch { preferencesRepository.setAiDubVoiceId(voiceId) }
        val name = availableVoices.value.firstOrNull { it.id == voiceId }?.displayName ?: "Voice"
        showTransientBanner("Dub voice: $name")
    }

    fun importCustomVoiceClip(uri: Uri, name: String) {
        showTransientBanner("Cloning voice sample…")
        viewModelScope.launch {
            speechModelManager.importCustomVoiceClip(uri, name).fold(
                onSuccess = { voice ->
                    preferencesRepository.setAiDubVoiceId(voice.id)
                    showTransientBanner("Cloned voice \"${voice.displayName}\" ready")
                },
                onFailure = { err ->
                    showTransientBanner(err.message ?: "Could not import voice sample")
                },
            )
        }
    }

    fun handoffToLanServer() {
        val video = snapshot.value.activeVideo ?: return
        val posMs = player.currentPosition.coerceAtLeast(0L)
        viewModelScope.launch {
            val linkPeer = vidplayerLinkClient.peerForSource(video.sourceId)
                ?: vidplayerLinkClient.pairedPeers.value.firstOrNull()
            if (linkPeer != null) {
                val isPeerNative = video.sourceId == linkPeer.id
                val targetVideoId = if (isPeerNative) {
                    vidplayerLinkClient.remoteVideoId(video.id, linkPeer.id)
                } else {
                    null
                }
                var streamUrl: String? = null
                if (!isPeerNative) {
                    if (!vidplayerLinkHostServer.state.value.isRunning) {
                        if (!vidplayerLinkBridge.requestHostRunning(true)) {
                            vidplayerLinkHostServer.start()
                        }
                        delay(300L)
                    }
                    streamUrl = vidplayerLinkHostServer.streamUrlForLocalVideo(video.id)
                        ?: video.uri.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                }
                val ok = vidplayerLinkClient.sendHandoff(
                    linkPeer,
                    LinkHandoffRequestDto(
                        videoId = targetVideoId,
                        title = video.title,
                        positionMs = posMs,
                        streamUrl = streamUrl,
                    ),
                )
                if (ok) {
                    if (player.isPlaying) player.pause()
                    showTransientBanner("Sent to ${linkPeer.name} at ${VideoFormats.formatDurationMs(posMs)}")
                    return@launch
                }
            }
            libraryRepository.handoffVideoToVidsServer(video, posMs).fold(
                onSuccess = { serverName ->
                    if (player.isPlaying) player.pause()
                    showTransientBanner("Handed off to $serverName at ${VideoFormats.formatDurationMs(posMs)}")
                },
                onFailure = { err ->
                    showTransientBanner(err.message ?: "Pair a Mac/Android in Vidplayer Link first")
                },
            )
        }
    }

    private fun triggerAiDubIfNeeded(cues: List<Cue>) {
        if (!uiState.value.aiDubEnabled || !player.isPlaying) return
        val text = cues.mapNotNull { it.text?.toString()?.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (text.isBlank()) return
        val voices = availableVoices.value
        val selected = voices.firstOrNull { it.id == uiState.value.aiDubVoiceId }
            ?: voices.firstOrNull()
            ?: return
        aiDubController.speakSubtitle(
            rawCueText = text,
            voice = selected,
            speed = uiState.value.playbackSpeed.coerceIn(0.85f, 1.4f),
        ) { ducked ->
            mainHandler.post { applyDubDucking(ducked) }
        }
    }

    private fun applyDubDucking(ducked: Boolean) {
        audioDuckedForDub = ducked
        val base = if (uiState.value.muted) 0f else 1f
        _player.volume = if (ducked) (base * 0.22f) else base
    }

    fun downloadOnlineSubtitle(result: RemoteSubtitleResult) {
        showTransientBanner("Downloading ${result.fileName}...")
        viewModelScope.launch {
            subtitleSearchService.download(result).fold(
                onSuccess = { uri ->
                    addExternalSubtitle(uri)
                    showTransientBanner("Loaded ${result.fileName}")
                },
                onFailure = { err ->
                    showTransientBanner(err.message ?: "Failed to download subtitle")
                },
            )
        }
    }

    private fun applyInitialTrackParameters(
        audioLang: String,
        subtitleLang: String,
        disableTextInitially: Boolean,
    ) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, disableTextInitially)
        if (audioLang.isNotBlank()) {
            builder.setPreferredAudioLanguage(audioLang)
        } else {
            builder.setPreferredAudioLanguage(null)
        }
        if (subtitleLang.isNotBlank() && !disableTextInitially) {
            builder.setPreferredTextLanguage(subtitleLang)
        } else {
            builder.setPreferredTextLanguage(null)
        }
        player.trackSelectionParameters = builder.build()
    }

    private fun applyLanguagePreferences(audioLang: String, subtitleLang: String) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (audioLang.isNotBlank()) {
            builder.setPreferredAudioLanguage(audioLang)
        } else {
            builder.setPreferredAudioLanguage(null)
        }
        if (subtitleLang.isNotBlank()) {
            builder.setPreferredTextLanguage(subtitleLang)
        } else {
            builder.setPreferredTextLanguage(null)
        }
        player.trackSelectionParameters = builder.build()
    }

    fun adjustAudioOffsetMs(deltaMs: Long) {
        val next = (snapshot.value.audioOffsetMs + deltaMs).coerceIn(-2_000L, 2_000L)
        delayAudioProcessor.setDelayMs(next)
        snapshot.update { it.copy(audioOffsetMs = next) }
    }

    fun resetAudioOffset() {
        delayAudioProcessor.setDelayMs(0L)
        snapshot.update { it.copy(audioOffsetMs = 0L) }
    }

    fun adjustSubtitleDelayMs(deltaMs: Long) {
        val next = (snapshot.value.subtitleDelayMs + deltaMs).coerceIn(0L, 5_000L)
        cancelPendingCues()
        snapshot.update { it.copy(subtitleDelayMs = next) }
    }

    fun resetSubtitleDelay() {
        cancelPendingCues()
        snapshot.update { it.copy(subtitleDelayMs = 0L) }
    }

    fun setSubtitleFontScale(scale: Float) {
        val cur = uiState.value.subtitleStyle
        viewModelScope.launch {
            preferencesRepository.setSubtitleStyle(scale, cur.backgroundOpacity, cur.bottomMarginDp)
        }
    }

    fun setSubtitleBgOpacity(opacity: Float) {
        val cur = uiState.value.subtitleStyle
        viewModelScope.launch {
            preferencesRepository.setSubtitleStyle(cur.fontScale, opacity, cur.bottomMarginDp)
        }
    }

    fun setSubtitleBottomMarginDp(marginDp: Int) {
        val cur = uiState.value.subtitleStyle
        viewModelScope.launch {
            preferencesRepository.setSubtitleStyle(cur.fontScale, cur.backgroundOpacity, marginDp)
        }
    }

    fun toggleAbLoopPoint() {
        val currentMs = player.currentPosition.coerceAtLeast(0L)
        val next = snapshot.value.abLoop.withNextPoint(currentMs)
        snapshot.update { it.copy(abLoop = next) }
        val startMs = next.startMs
        val endMs = next.endMs
        val msg = when {
            startMs != null && endMs != null && endMs > startMs ->
                "A-B loop active (${VideoFormats.formatDurationMs(startMs)} → ${VideoFormats.formatDurationMs(endMs)})"
            startMs != null -> "Loop point A set at ${VideoFormats.formatDurationMs(startMs)}"
            else -> "A-B loop cleared"
        }
        showTransientBanner(msg)
    }

    fun setAbPointA() {
        val pos = player.currentPosition.coerceAtLeast(0L)
        val existingEnd = snapshot.value.abLoop.endMs?.takeIf { it > pos + 500L }
        snapshot.update { it.copy(abLoop = AbLoopState(startMs = pos, endMs = existingEnd)) }
        showTransientBanner("Point A set at ${VideoFormats.formatDurationMs(pos)}")
    }

    fun setAbPointB() {
        val pos = player.currentPosition.coerceAtLeast(0L)
        val existingStart = snapshot.value.abLoop.startMs ?: (pos - 10_000L).coerceAtLeast(0L)
        if (pos <= existingStart + 500L) {
            showTransientBanner("Point B must be after point A")
            return
        }
        snapshot.update { it.copy(abLoop = AbLoopState(startMs = existingStart, endMs = pos)) }
        showTransientBanner("Looping ${VideoFormats.formatDurationMs(existingStart)} → ${VideoFormats.formatDurationMs(pos)}")
    }

    fun clearAbLoop() {
        snapshot.update { it.copy(abLoop = AbLoopState()) }
    }

    fun jumpToChapter(chapter: ChapterMarker) {
        seekTo(chapter.startMs)
        showTransientBanner(chapter.title)
    }

    fun stepFrame(forward: Boolean) {
        if (player.isPlaying) {
            player.pause()
        }
        val fps = player.videoFormat?.frameRate?.takeIf { it > 1f && it < 240f } ?: 30f
        val stepMs = (1000.0 / fps.toDouble()).roundToLong().coerceIn(16L, 67L)
        val duration = player.duration.coerceAtLeast(0L)
        val target = (player.currentPosition + if (forward) stepMs else -stepMs)
            .let { if (duration > 0L) it.coerceIn(0L, duration) else it.coerceAtLeast(0L) }
        player.setSeekParameters(SeekParameters.EXACT)
        player.seekTo(target)
        snapshot.update { it.copy(positionMs = target) }
    }

    fun captureCurrentFrame() {
        val video = snapshot.value.activeVideo ?: return
        val posMs = player.currentPosition.coerceAtLeast(0L)
        showTransientBanner("Capturing frame...")
        viewModelScope.launch {
            frameCaptureHelper.captureFrame(video.uri, video.title, posMs)
                .onSuccess { savedPath -> showTransientBanner("Saved $savedPath") }
                .onFailure { err -> showTransientBanner(err.message ?: "Could not capture frame") }
        }
    }

    fun setBackgroundAudioEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBackgroundAudioEnabled(enabled) }
        showTransientBanner(if (enabled) "Background audio enabled" else "Background audio off")
    }

    fun setSleepTimer(mode: SleepTimerMode) {
        when (mode) {
            SleepTimerMode.OFF -> {
                sleepTimerEndElapsedMs = null
                snapshot.update { it.copy(sleepTimerMode = SleepTimerMode.OFF, sleepTimerRemainingMs = null) }
            }
            SleepTimerMode.END_OF_VIDEO -> {
                sleepTimerEndElapsedMs = null
                snapshot.update { it.copy(sleepTimerMode = SleepTimerMode.END_OF_VIDEO, sleepTimerRemainingMs = null) }
                showTransientBanner("Sleep timer: pause at end of video")
            }
            else -> {
                val dur = mode.durationMs ?: return
                sleepTimerEndElapsedMs = SystemClock.elapsedRealtime() + dur
                snapshot.update { it.copy(sleepTimerMode = mode, sleepTimerRemainingMs = dur) }
                showTransientBanner("Sleep timer set for ${mode.label}")
            }
        }
    }

    fun exportClip() {
        val video = snapshot.value.activeVideo ?: return
        val duration = player.duration.coerceAtLeast(snapshot.value.durationMs)
        val loop = snapshot.value.abLoop
        val (startMs, endMs) = if (loop.isActive) {
            loop.startMs!! to loop.endMs!!
        } else {
            val pos = player.currentPosition.coerceAtLeast(0L)
            val start = (pos - 7_500L).coerceAtLeast(0L)
            val end = if (duration > 0L) (start + 15_000L).coerceAtMost(duration) else start + 15_000L
            start to end
        }
        clipExporter.exportClip(video.uri, video.title, startMs, endMs)
    }

    fun cancelClipExport() {
        clipExporter.cancel()
    }

    fun startCastDiscovery() {
        castController.startDiscovery()
    }

    fun stopCastDiscovery() {
        castController.stopDiscovery()
    }

    fun castToDevice(routeId: String) {
        val video = snapshot.value.activeVideo ?: return
        val pos = player.currentPosition.coerceAtLeast(0L)
        if (player.isPlaying) {
            player.pause()
        }
        castController.castToDevice(routeId, video, pos)
    }

    fun disconnectCast() {
        castController.disconnect()
    }

    fun dismissStatusBanner() {
        bannerClearJob?.cancel()
        snapshot.update { it.copy(statusBannerMessage = null) }
        clipExporter.clearMessage()
        castController.clearMessage()
    }

    private fun showTransientBanner(message: String) {
        bannerClearJob?.cancel()
        snapshot.update { it.copy(statusBannerMessage = message) }
        bannerClearJob = viewModelScope.launch {
            delay(3_200L)
            snapshot.update { it.copy(statusBannerMessage = null) }
        }
    }

    private fun cancelPendingCues() {
        synchronized(pendingCueJobs) {
            pendingCueJobs.forEach { it.cancel() }
            pendingCueJobs.clear()
        }
    }

    fun selectAudioTrack(groupIndex: Int, trackIndex: Int) {
        val group = player.currentTracks.groups.getOrNull(groupIndex) ?: return
        if (group.type != C.TRACK_TYPE_AUDIO) return
        pendingAudioRestore = null
        val format = group.getTrackFormat(trackIndex)
        val ordinal = computeTrackOrdinal(player.currentTracks, C.TRACK_TYPE_AUDIO, groupIndex, trackIndex)
        val params = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
        player.trackSelectionParameters = params
        refreshTracksState(player.currentTracks)

        val videoId = snapshot.value.activeVideo?.id
        if (videoId != null) {
            viewModelScope.launch {
                preferencesRepository.saveVideoTrackSelection(videoId) { prev ->
                    prev.copy(
                        audioTrackId = format.id,
                        audioLanguage = format.language,
                        audioLabel = format.label,
                        audioOrdinal = ordinal,
                    )
                }
            }
        }
    }

    fun selectSubtitleTrack(groupIndex: Int?, trackIndex: Int?) {
        cancelPendingCues()
        pendingSubtitleRestore = null
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)

        val videoId = snapshot.value.activeVideo?.id
        if (groupIndex == null || trackIndex == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            snapshot.update { it.copy(subtitlesDisabled = true, activeCues = emptyList()) }
            if (videoId != null) {
                viewModelScope.launch {
                    preferencesRepository.saveVideoTrackSelection(videoId) { prev ->
                        prev.copy(
                            subtitleExplicit = true,
                            subtitleDisabled = true,
                            subtitleTrackId = null,
                            subtitleLanguage = null,
                            subtitleLabel = null,
                            subtitleOrdinal = null,
                        )
                    }
                }
            }
        } else {
            val group = player.currentTracks.groups.getOrNull(groupIndex) ?: return
            if (group.type != C.TRACK_TYPE_TEXT) return
            val format = group.getTrackFormat(trackIndex)
            val ordinal = computeTrackOrdinal(player.currentTracks, C.TRACK_TYPE_TEXT, groupIndex, trackIndex)
            val matchingExternal = currentExternalSubtitles.firstOrNull { cfg ->
                !cfg.label.isNullOrBlank() && cfg.label == format.label
            }
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .addOverride(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            snapshot.update { it.copy(subtitlesDisabled = false) }
            if (videoId != null) {
                viewModelScope.launch {
                    preferencesRepository.saveVideoTrackSelection(videoId) { prev ->
                        prev.copy(
                            subtitleExplicit = true,
                            subtitleDisabled = false,
                            subtitleTrackId = format.id,
                            subtitleLanguage = format.language,
                            subtitleLabel = format.label,
                            subtitleOrdinal = ordinal,
                            externalSubtitleUri = matchingExternal?.uri?.toString() ?: prev.externalSubtitleUri,
                            externalSubtitleLabel = matchingExternal?.label ?: prev.externalSubtitleLabel,
                        )
                    }
                }
            }
        }
        player.trackSelectionParameters = builder.build()
        refreshTracksState(player.currentTracks)
    }

    fun addExternalSubtitle(subtitleUri: Uri) {
        val video = snapshot.value.activeVideo ?: return
        val displayName = resolveDocumentName(subtitleUri) ?: subtitleUri.lastPathSegment?.substringAfterLast('/') ?: "External subtitle"
        val cleanLabel = displayName.substringBeforeLast('.')
        val mimeType = subtitleMimeTypeFor(displayName)
        val config = MediaItem.SubtitleConfiguration.Builder(subtitleUri)
            .setMimeType(mimeType)
            .setLabel(cleanLabel)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()

        currentExternalSubtitles = currentExternalSubtitles.filterNot { it.uri == subtitleUri } + config
        pendingSubtitleRestore = null
        viewModelScope.launch {
            preferencesRepository.saveVideoTrackSelection(video.id) { prev ->
                prev.copy(
                    subtitleExplicit = true,
                    subtitleDisabled = false,
                    subtitleTrackId = null,
                    subtitleLanguage = null,
                    subtitleLabel = cleanLabel,
                    subtitleOrdinal = null,
                    externalSubtitleUri = subtitleUri.toString(),
                    externalSubtitleLabel = cleanLabel,
                )
            }
        }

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

    private fun computeTrackOrdinal(
        tracks: Tracks,
        trackType: Int,
        targetGroupIndex: Int,
        targetTrackIndex: Int,
    ): Int {
        var ordinal = 0
        tracks.groups.forEachIndexed { gIdx, group ->
            if (group.type != trackType) return@forEachIndexed
            for (tIdx in 0 until group.length) {
                if (!group.isTrackSupported(tIdx)) continue
                if (gIdx == targetGroupIndex && tIdx == targetTrackIndex) return ordinal
                ordinal++
            }
        }
        return -1
    }

    private fun applyPendingTrackRestore(tracks: Tracks): Boolean {
        val activeId = snapshot.value.activeVideo?.id ?: return false
        if (pendingTrackRestoreVideoId != activeId) return false
        val audioSel = pendingAudioRestore
        val subSel = pendingSubtitleRestore
        if (audioSel == null && subSel == null) return false

        val hasAudioGroups = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
        val hasTextGroups = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }
        val builder = player.trackSelectionParameters.buildUpon()
        var modified = false

        if (audioSel != null && hasAudioGroups) {
            val match = findMatchingTrack(
                tracks = tracks,
                trackType = C.TRACK_TYPE_AUDIO,
                trackId = audioSel.audioTrackId,
                language = audioSel.audioLanguage,
                label = audioSel.audioLabel,
                ordinal = audioSel.audioOrdinal,
            )
            if (match != null) {
                builder
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .addOverride(TrackSelectionOverride(match.first.mediaTrackGroup, match.second))
                modified = true
            }
            pendingAudioRestore = null
        }

        if (subSel != null) {
            if (subSel.subtitleDisabled) {
                builder
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                modified = true
                pendingSubtitleRestore = null
            } else if (hasTextGroups) {
                val match = findMatchingTrack(
                    tracks = tracks,
                    trackType = C.TRACK_TYPE_TEXT,
                    trackId = subSel.subtitleTrackId,
                    language = subSel.subtitleLanguage,
                    label = subSel.subtitleLabel ?: subSel.externalSubtitleLabel,
                    ordinal = subSel.subtitleOrdinal,
                )
                if (match != null) {
                    builder
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .addOverride(TrackSelectionOverride(match.first.mediaTrackGroup, match.second))
                    modified = true
                    pendingSubtitleRestore = null
                } else if (subSel.externalSubtitleUri == null) {
                    pendingSubtitleRestore = null
                }
            }
        }

        if (modified) {
            player.trackSelectionParameters = builder.build()
            refreshTracksState(player.currentTracks)
            return true
        }
        return false
    }

    private fun findMatchingTrack(
        tracks: Tracks,
        trackType: Int,
        trackId: String?,
        language: String?,
        label: String?,
        ordinal: Int?,
    ): Pair<Tracks.Group, Int>? {
        val candidates = ArrayList<Triple<Tracks.Group, Int, Format>>()
        tracks.groups.forEach { group ->
            if (group.type != trackType) return@forEach
            for (tIdx in 0 until group.length) {
                if (!group.isTrackSupported(tIdx)) continue
                candidates += Triple(group, tIdx, group.getTrackFormat(tIdx))
            }
        }
        if (candidates.isEmpty()) return null

        if (!trackId.isNullOrBlank()) {
            candidates.firstOrNull { it.third.id == trackId }?.let { return it.first to it.second }
        }
        if (!label.isNullOrBlank() && !language.isNullOrBlank()) {
            candidates.firstOrNull {
                it.third.label.equals(label, ignoreCase = true) &&
                    it.third.language.equals(language, ignoreCase = true)
            }?.let { return it.first to it.second }
        }
        if (!label.isNullOrBlank()) {
            candidates.firstOrNull { it.third.label.equals(label, ignoreCase = true) }
                ?.let { return it.first to it.second }
        }
        if (!language.isNullOrBlank()) {
            candidates.firstOrNull { it.third.language.equals(language, ignoreCase = true) }
                ?.let { return it.first to it.second }
        }
        if (ordinal != null && ordinal in candidates.indices) {
            val picked = candidates[ordinal]
            return picked.first to picked.second
        }
        return null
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
        if (castController.isCasting.value) {
            val next = !snapshot.value.isPlaying
            castController.syncPlayPause(next)
            snapshot.update { it.copy(isPlaying = next) }
            return next
        }
        return if (player.isPlaying) {
            player.pause()
            if (snapshot.value.dualSyncEnabled) _secondaryPlayer?.pause()
            false
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
            if (snapshot.value.dualSyncEnabled) _secondaryPlayer?.play()
            true
        }
    }

    fun pausePlayback() {
        if (handedOffToMiniPlayer) return
        if (player.isPlaying) {
            player.pause()
        }
        if (snapshot.value.dualSyncEnabled) _secondaryPlayer?.pause()
        persistCurrentProgress()
    }

    fun seekTo(positionMs: Long, exact: Boolean = true) {
        cancelPendingCues()
        val duration = player.duration.coerceAtLeast(0L)
        val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        player.seekTo(target)
        if (exact) {
            pendingSeekTargetMs = target
            pendingSeekTargetExpiresAtMs = SystemClock.elapsedRealtime() + 650L
        } else {
            pendingSeekTargetMs = -1L
            pendingSeekTargetExpiresAtMs = 0L
        }
        if (snapshot.value.dualSyncEnabled) {
            _secondaryPlayer?.let { sec ->
                val secDur = sec.duration.coerceAtLeast(0L)
                sec.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
                sec.seekTo(if (secDur > 0L) target.coerceIn(0L, secDur) else target)
            }
        }
        if (castController.isCasting.value) {
            castController.syncSeek(target)
        }
        snapshot.update { it.copy(positionMs = target) }
        pushLiveNotification(force = true)
    }

    fun seekBy(deltaMs: Long) {
        val now = SystemClock.elapsedRealtime()
        val basePos = if (pendingSeekTargetMs >= 0L && now < pendingSeekTargetExpiresAtMs) {
            pendingSeekTargetMs
        } else {
            player.currentPosition.coerceAtLeast(0L)
        }
        seekTo(basePos + deltaMs, exact = true)
    }

    fun restartFromBeginning() {
        cancelPendingCues()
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
        preBoostSpeed = clamped
        player.playbackParameters = PlaybackParameters(clamped)
        viewModelScope.launch { preferencesRepository.setPlaybackSpeed(clamped) }
    }

    fun cycleResizeMode() {
        val next = uiState.value.resizeMode.next()
        viewModelScope.launch { preferencesRepository.setResizeMode(next) }
    }

    fun toggleMute() {
        setMuted(!uiState.value.muted)
    }

    fun setMuted(muted: Boolean) {
        val base = if (muted) 0f else 1f
        player.volume = if (audioDuckedForDub) base * 0.22f else base
        viewModelScope.launch { preferencesRepository.setVolume(1f, muted) }
    }

    fun onQueueQueryChange(query: String) {
        queueQuery.value = query
        queueVectorSearchJob?.cancel()
        queueHistoryLogJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            queueVisualHitsFlow.value = emptyList()
            isQueueVectorSearchingFlow.value = false
            return
        }
        queueHistoryLogJob = viewModelScope.launch {
            delay(1_600L)
            if (queueQuery.value.trim() == trimmed) {
                preferencesRepository.recordSearchHistory(
                    SearchHistoryEntry(
                        id = "sh_${UUID.randomUUID().toString().take(10)}",
                        kind = SearchHistoryKind.TEXT,
                        label = trimmed,
                        queryText = trimmed,
                        createdAtMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
        if (
            visualIndexCoordinator.modelState.value.status != VisualModelStatus.READY ||
            visualIndexCoordinator.indexProgress.value.totalEmbeddings <= 0
        ) {
            queueVisualHitsFlow.value = emptyList()
            isQueueVectorSearchingFlow.value = false
            return
        }
        queueVectorSearchJob = viewModelScope.launch {
            delay(280L)
            isQueueVectorSearchingFlow.value = true
            val sourceId = activeSourceId.value ?: preferencesRepository.preferences.first().activeSourceId
            val hits = visualIndexCoordinator.searchByText(
                query = trimmed,
                activeSourceId = sourceId,
                lockedSourceIds = emptySet(),
            )
            if (queueQuery.value.trim() == trimmed) {
                queueVisualHitsFlow.value = hits
                isQueueVectorSearchingFlow.value = false
            }
        }
    }

    fun playNext(): Boolean {
        val activeId = snapshot.value.activeVideo?.id ?: return false
        val list = queueBundleFlow.value.videos
        val index = list.indexOfFirst { it.id == activeId }
        if (index >= 0 && index + 1 < list.size) {
            selectVideo(list[index + 1])
            return true
        }
        return false
    }

    fun playPrevious(): Boolean {
        val activeId = snapshot.value.activeVideo?.id ?: return false
        val list = queueBundleFlow.value.videos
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

    fun persistCurrentProgress(useAppScope: Boolean = false) {
        val video = snapshot.value.activeVideo ?: return
        if (video.sourceId == EXTERNAL_SOURCE_ID) return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.coerceAtLeast(0L)
        if (pos < 1_000L) return
        val scope = if (useAppScope) closeCleanupScope else viewModelScope
        scope.launch {
            libraryRepository.saveProgress(video.id, pos, dur)
        }
    }

    fun prepareForClose() {
        if (closing) return
        closing = true
        playbackYieldSignal.setMainPlayerActive(false)
        positionTicker?.cancel()
        chapterJob?.cancel()
        bannerClearJob?.cancel()
        cancelPendingCues()
        if (!progressPersistedOnClose) {
            progressPersistedOnClose = true
            persistCurrentProgress(useAppScope = true)
        }
        if (!handedOffToMiniPlayer) {
            liveNotificationManager.cancel()
            player.removeListener(playerListener)
            player.playWhenReady = false
            player.volume = 0f
            player.stop()
            player.clearMediaItems()
        }
    }

    private fun observeLiveNotificationCommands() {
        viewModelScope.launch {
            liveNotificationManager.commands.collect { command ->
                if (isStandaloneWindow) return@collect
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

    private fun observePipCommands() {
        viewModelScope.launch {
            pipController.commands.collect { command ->
                if (isStandaloneWindow) return@collect
                val stepMs = uiState.value.seekStepSeconds * 1_000L
                when (command) {
                    PipCommand.TOGGLE_PLAY_PAUSE -> togglePlayPause()
                    PipCommand.SEEK_BACK -> seekBy(-stepMs)
                    PipCommand.SEEK_FORWARD -> seekBy(stepMs)
                }
            }
        }
    }

    private fun pushLiveNotification(force: Boolean = false) {
        if (isStandaloneWindow) return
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
            preBoostSpeed = prefs.playbackSpeed
            audioEnhancer.setBoostPercent(prefs.audioBoostPercent)
            equalizerController.applyPreset(prefs.eqPreset)
            applyLanguagePreferences(prefs.preferredAudioLang, prefs.preferredSubtitleLang)
            player.skipSilenceEnabled = prefs.skipSilenceEnabled
            player.volume = if (prefs.muted) 0f else 1f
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

                val loop = snapshot.value.abLoop
                if (loop.isActive && player.isPlaying && pos >= loop.endMs!!) {
                    player.seekTo(loop.startMs!!)
                }

                var remainingSleep: Long? = snapshot.value.sleepTimerRemainingMs
                val sleepEnd = sleepTimerEndElapsedMs
                if (sleepEnd != null) {
                    val left = sleepEnd - SystemClock.elapsedRealtime()
                    if (left <= 0L) {
                        sleepTimerEndElapsedMs = null
                        remainingSleep = null
                        if (player.isPlaying) player.pause()
                        snapshot.update {
                            it.copy(
                                sleepTimerMode = SleepTimerMode.OFF,
                                sleepTimerRemainingMs = null,
                            )
                        }
                        showTransientBanner("Sleep timer paused playback")
                    } else {
                        remainingSleep = left
                    }
                }

                snapshot.update {
                    it.copy(
                        positionMs = pos,
                        bufferedPositionMs = buffered,
                        durationMs = dur,
                        sleepTimerRemainingMs = remainingSleep,
                    )
                }
                if (snapshot.value.activeVideo != null) {
                    pushLiveNotification(force = false)
                    val cur = uiState.value
                    if (player.isPlaying && cur.pictureConfig.ambientGlowEnabled && cur.displayMode == PlayerDisplayMode.THEATER) {
                        ambientGlowSampler.requestSample(pos)
                    }
                }
                val sec = pos / 1000L
                if (sec > 0L && sec != lastSavedSecond && sec % 5L == 0L) {
                    lastSavedSecond = sec
                    persistCurrentProgress()
                }
                delay(180L)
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
        vidplayerLinkBridge.unregisterActivePlayer(remoteController)
        if (!closing) {
            prepareForClose()
        }
        subtitleGenJob?.cancel()
        aiDubController.stop { ducked -> mainHandler.post { applyDubDucking(ducked) } }
        previewController.stopPreview()
        audioEnhancer.release()
        equalizerController.release()
        seekPreviewExtractor.release()
        filmstripExtractor.release()
        ambientGlowSampler.release()
        castController.stopDiscovery()
        closeDualVideo()
        if (!handedOffToMiniPlayer) {
            val playerToRelease = _player
            mainHandler.postDelayed(
                { runCatching { playerToRelease.release() } },
                PLAYER_RELEASE_DELAY_MS,
            )
        }
        super.onCleared()
    }

    companion object {
        private const val EXTERNAL_SOURCE_ID = "__external__"
        private const val PLAYER_RELEASE_DELAY_MS = 250L
        private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "ttml")
        private val closeCleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

package ebuka.vidplayer.feature.player.impl

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.compose.ContentFrame
import coil3.compose.AsyncImage
import ebuka.vidplayer.core.designsystem.adaptive.rememberAdaptiveMetrics
import ebuka.vidplayer.core.designsystem.components.ExpressiveHudPill
import ebuka.vidplayer.core.designsystem.components.ExpressiveStatusCard
import ebuka.vidplayer.core.designsystem.components.ExpressiveVerticalGauge
import ebuka.vidplayer.core.model.ChapterMarker
import ebuka.vidplayer.core.model.EqualizerPreset
import ebuka.vidplayer.core.model.PictureFilterConfig
import ebuka.vidplayer.core.model.PlayerDisplayMode
import ebuka.vidplayer.core.model.ResizeMode
import ebuka.vidplayer.core.model.SleepTimerMode
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.navigation.VidplayerTransitionKeys
import ebuka.vidplayer.core.navigation.isVidplayerSharedTransitionActive
import ebuka.vidplayer.core.navigation.vidplayerSharedBounds
import ebuka.vidplayer.core.player.FilmstripFrame
import ebuka.vidplayer.feature.player.api.PlayerKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.io.File
import java.util.Locale
import android.graphics.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerScreen(
    key: PlayerKey,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val speechPacks by viewModel.speechPacks.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val subtitleGenerationState by viewModel.subtitleGenerationState.collectAsStateWithLifecycle()
    val metrics = rememberAdaptiveMetrics()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val sharedIsInPip by viewModel.pipController.isInPipMode.collectAsStateWithLifecycle()
    var localIsInPip by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    DisposableEffect(activity, key.isStandaloneWindow) {
        val componentActivity = activity as? androidx.activity.ComponentActivity
        if (key.isStandaloneWindow && componentActivity != null) {
            val listener = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> { info ->
                localIsInPip = info.isInPictureInPictureMode
            }
            componentActivity.addOnPictureInPictureModeChangedListener(listener)
            onDispose { componentActivity.removeOnPictureInPictureModeChangedListener(listener) }
        } else {
            onDispose {}
        }
    }
    val isInPip = if (key.isStandaloneWindow) localIsInPip else sharedIsInPip

    val queueListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var lastAnchoredVideoId by remember { mutableStateOf<String?>(null) }

    var controlsVisible by remember { mutableStateOf(true) }
    var hudState by remember { mutableStateOf<GestureHudState>(GestureHudState.None) }
    var isSliderScrubbing by remember { mutableStateOf(false) }
    var sliderPositionMs by remember { mutableLongStateOf(0L) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var trackSheetOpen by remember { mutableStateOf(false) }
    var toolsSheetOpen by remember { mutableStateOf(false) }
    var castSheetOpen by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }

    var videoZoom by remember(state.activeVideo?.id) { mutableFloatStateOf(1f) }
    var videoPanX by remember(state.activeVideo?.id) { mutableFloatStateOf(0f) }
    var videoPanY by remember(state.activeVideo?.id) { mutableFloatStateOf(0f) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }

    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.addExternalSubtitle(uri)
        }
    }

    val voiceSamplePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val label = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Custom voice"
            viewModel.importCustomVoiceClip(uri, label)
        }
    }

    var currentBrightness by remember {
        mutableFloatStateOf(readInitialBrightness(activity, context))
    }
    var currentVolumeFraction by remember {
        mutableFloatStateOf(readSystemVolumeFraction(audioManager))
    }

    val isFullscreen = state.displayMode == PlayerDisplayMode.FULLSCREEN

    LaunchedEffect(key) {
        viewModel.load(key)
    }

    LaunchedEffect(state.queueQuery) {
        if (state.queueQuery.isNotBlank()) {
            queueListState.scrollToItem(0)
        }
    }

    LaunchedEffect(state.queueOpen, state.activeVideo?.id, state.queueVideos.size, state.queueQuery) {
        val activeId = state.activeVideo?.id ?: return@LaunchedEffect
        if (!state.queueOpen || state.queueQuery.isNotBlank()) return@LaunchedEffect
        if (lastAnchoredVideoId == activeId) return@LaunchedEffect

        val activeIndex = state.queueVideos.indexOfFirst { it.id == activeId }
        if (activeIndex >= 0) {
            queueListState.scrollToItem((activeIndex - 2).coerceAtLeast(0))
            lastAnchoredVideoId = activeId
        }
    }

    val locateActiveInQueue: () -> Unit = {
        val activeId = state.activeVideo?.id
        if (activeId != null) {
            if (state.queueQuery.isNotBlank()) {
                lastAnchoredVideoId = null
                viewModel.onQueueQueryChange("")
            } else {
                val activeIndex = state.queueVideos.indexOfFirst { it.id == activeId }
                if (activeIndex >= 0) {
                    lastAnchoredVideoId = activeId
                    coroutineScope.launch {
                        queueListState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
                    }
                }
            }
        }
    }

    LaunchedEffect(
        controlsVisible,
        state.isPlaying,
        state.controlsLocked,
        isSliderScrubbing,
        speedMenuExpanded,
        trackSheetOpen,
        toolsSheetOpen,
        castSheetOpen,
    ) {
        if (
            controlsVisible &&
            state.isPlaying &&
            !state.controlsLocked &&
            !isSliderScrubbing &&
            !speedMenuExpanded &&
            !trackSheetOpen &&
            !toolsSheetOpen &&
            !castSheetOpen
        ) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(hudState) {
        if (hudState is GestureHudState.TapAction) {
            delay(750L)
            hudState = GestureHudState.None
        }
    }

    DisposableEffect(lifecycleOwner, activity, state.backgroundAudioEnabled, state.isCasting) {
        val observer = LifecycleEventObserver { _, event ->
            if (
                event == Lifecycle.Event.ON_STOP &&
                activity?.isInPictureInPictureMode != true &&
                !state.backgroundAudioEnabled &&
                !state.isCasting
            ) {
                viewModel.pausePlayback()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val restoreWindowChrome: () -> Unit = {
        activity?.window?.let { win ->
            WindowCompat.getInsetsController(win, win.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
            val params = win.attributes
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
            win.attributes = params
        }
    }

    val handleClose: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            viewModel.prepareForClose()
            restoreWindowChrome()
            onBack()
        }
    }

    DisposableEffect(activity, isFullscreen, isInPip, key.isStandaloneWindow) {
        val window = activity?.window
        val inMultiWindow = activity?.isInMultiWindowMode == true
        if (window != null && !isClosing && !isInPip && !inMultiWindow) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val params = window.attributes
                params.layoutInDisplayCutoutMode = if (isFullscreen) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
                window.attributes = params
            }
        }
        onDispose {
            if (!isClosing && !isInPip && !inMultiWindow) {
                restoreWindowChrome()
            }
        }
    }

    DisposableEffect(activity, state.isLockedSource) {
        val window = activity?.window
        if (window != null && state.isLockedSource) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (state.isLockedSource) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    DisposableEffect(activity, state.isPlaying) {
        val window = activity?.window
        if (window != null) {
            if (state.isPlaying) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    BackHandler(enabled = !isClosing) {
        when {
            state.queueOpen -> viewModel.closeQueue()
            videoZoom > 1.01f -> {
                videoZoom = 1f
                videoPanX = 0f
                videoPanY = 0f
            }
            isFullscreen -> viewModel.setDisplayMode(PlayerDisplayMode.THEATER)
            else -> handleClose()
        }
    }

    val contentScale = if (isFullscreen) {
        ContentScale.Crop
    } else {
        when (state.resizeMode) {
            ResizeMode.FIT -> ContentScale.Fit
            ResizeMode.FILL -> ContentScale.Crop
            ResizeMode.ZOOM -> ContentScale.FillBounds
        }
    }

    val applyBrightness: (Float) -> Unit = { fraction ->
        val clamped = fraction.coerceIn(0.02f, 1f)
        currentBrightness = clamped
        activity?.window?.let { win ->
            val attrs = win.attributes
            attrs.screenBrightness = clamped
            win.attributes = attrs
        }
        hudState = GestureHudState.Brightness(clamped)
    }

    val applyVolume: (Float) -> Unit = { fraction ->
        val clamped = fraction.coerceIn(0f, 1f)
        currentVolumeFraction = clamped
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetIndex = (clamped * maxVol).roundToInt().coerceIn(0, maxVol)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
        if (targetIndex > 0 && state.muted) {
            viewModel.setMuted(false)
        }
        hudState = GestureHudState.Volume(clamped)
    }

    val applyZoomPan: (Float, Float, Float) -> Unit = { zoomDelta, panXDelta, panYDelta ->
        val nextZoom = (videoZoom * zoomDelta).coerceIn(1f, 4f)
        if (nextZoom <= 1.01f) {
            videoZoom = 1f
            videoPanX = 0f
            videoPanY = 0f
        } else {
            val maxPanX = (stageSize.width * (nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
            val maxPanY = (stageSize.height * (nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
            videoZoom = nextZoom
            videoPanX = (videoPanX + panXDelta).coerceIn(-maxPanX, maxPanX)
            videoPanY = (videoPanY + panYDelta).coerceIn(-maxPanY, maxPanY)
        }
    }

    LaunchedEffect(
        activity,
        state.activeVideo?.id,
        state.activeVideo?.title,
        state.isPlaying,
        state.isCasting,
        isClosing,
        state.videoWidth,
        state.videoHeight,
        state.seekStepSeconds,
        key.isStandaloneWindow,
    ) {
        if (!key.isStandaloneWindow) {
            viewModel.pipController.updatePlayback(
                activity = activity,
                isPlayerActive = state.activeVideo != null && !isClosing,
                isPlaying = state.isPlaying,
                isCasting = state.isCasting,
                isClosing = isClosing,
                videoWidth = state.videoWidth,
                videoHeight = state.videoHeight,
                seekStepSeconds = state.seekStepSeconds,
                title = state.activeVideo?.title,
            )
        }
    }

    DisposableEffect(activity, key.isStandaloneWindow) {
        onDispose {
            if (!key.isStandaloneWindow) {
                viewModel.pipController.reset(activity)
            }
        }
    }

    val enterPip: () -> Unit = {
        if (activity != null) {
            if (key.isStandaloneWindow) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val ratio = if (state.videoWidth > 0 && state.videoHeight > 0) {
                        val raw = state.videoWidth.toFloat() / state.videoHeight.toFloat()
                        if (raw in 0.42f..2.39f) Rational(state.videoWidth, state.videoHeight) else Rational(16, 9)
                    } else {
                        Rational(16, 9)
                    }
                    runCatching {
                        activity.enterPictureInPictureMode(
                            PictureInPictureParams.Builder().setAspectRatio(ratio).build(),
                        )
                    }
                }
            } else {
                viewModel.pipController.enterPip(activity)
            }
        }
    }

    val seekStepMs = state.seekStepSeconds * 1000L
    val useDockedSidebar = metrics.dockQueueSidebar && !isFullscreen && !isInPip

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Spacebar -> {
                        val playing = viewModel.togglePlayPause()
                        hudState = GestureHudState.TapAction(if (playing) "Play" else "Pause")
                        true
                    }
                    Key.DirectionLeft -> {
                        viewModel.seekBy(-seekStepMs)
                        hudState = GestureHudState.TapAction("−${state.seekStepSeconds}s", isSeekForward = false)
                        true
                    }
                    Key.DirectionRight -> {
                        viewModel.seekBy(seekStepMs)
                        hudState = GestureHudState.TapAction("+${state.seekStepSeconds}s", isSeekForward = true)
                        true
                    }
                    Key.Comma -> {
                        viewModel.stepFrame(forward = false)
                        true
                    }
                    Key.Period -> {
                        viewModel.stepFrame(forward = true)
                        true
                    }
                    Key.T, Key.F -> {
                        viewModel.toggleDisplayMode()
                        true
                    }
                    Key.Q -> {
                        viewModel.toggleQueue()
                        true
                    }
                    Key.VolumeUp -> {
                        if (state.muted) viewModel.setMuted(false)
                        false
                    }
                    Key.Escape -> {
                        when {
                            state.queueOpen -> viewModel.closeQueue()
                            isFullscreen -> viewModel.setDisplayMode(PlayerDisplayMode.THEATER)
                            else -> handleClose()
                        }
                        true
                    }
                    else -> false
                }
            },
    ) {
        val sharedTransitionActive = isVidplayerSharedTransitionActive()
        val stageTransitionKey = remember(key.videoId, key.transitionOrigin, key.isStandaloneWindow, isInPip) {
            val origin = key.transitionOrigin
            if (!key.isStandaloneWindow && !isInPip && !origin.isNullOrBlank() && key.videoId.isNotBlank()) {
                VidplayerTransitionKeys.videoStage(key.videoId, origin)
            } else {
                null
            }
        }
        VideoStage(
            state = state,
            viewModel = viewModel,
            previewThumbnailPath = key.previewThumbnailPath,
            sharedTransitionActive = sharedTransitionActive,
            contentScale = contentScale,
            controlsVisible = controlsVisible && !isInPip && !isClosing && !sharedTransitionActive,
            isClosing = isClosing,
            hudState = if (isInPip || isClosing || sharedTransitionActive) GestureHudState.None else hudState,
            isSliderScrubbing = isSliderScrubbing,
            sliderPositionMs = sliderPositionMs,
            speedMenuExpanded = speedMenuExpanded,
            videoZoom = videoZoom,
            videoPanX = videoPanX,
            videoPanY = videoPanY,
            onStageSizeChanged = { stageSize = it },
            onResetZoom = {
                videoZoom = 1f
                videoPanX = 0f
                videoPanY = 0f
            },
            onSpeedMenuExpandedChange = { speedMenuExpanded = it },
            currentBrightnessProvider = { currentBrightness },
            currentVolumeProvider = { readSystemVolumeFraction(audioManager) },
            onSingleTap = { controlsVisible = !controlsVisible },
            onDoubleTapLeft = {
                viewModel.seekBy(-seekStepMs)
                hudState = GestureHudState.TapAction("−${state.seekStepSeconds}s", isSeekForward = false)
            },
            onDoubleTapCenter = {
                val playing = viewModel.togglePlayPause()
                hudState = GestureHudState.TapAction(if (playing) "Play" else "Pause")
            },
            onDoubleTapRight = {
                viewModel.seekBy(seekStepMs)
                hudState = GestureHudState.TapAction("+${state.seekStepSeconds}s", isSeekForward = true)
            },
            onScrubStart = { viewModel.pausePlayback() },
            onScrubUpdate = { target, delta ->
                sliderPositionMs = target
                viewModel.seekTo(target, exact = false)
                viewModel.requestSeekPreview(target)
                hudState = GestureHudState.Scrub(target, delta)
            },
            onScrubEnd = { wasPlaying ->
                hudState = GestureHudState.None
                viewModel.clearSeekPreview()
                viewModel.seekTo(sliderPositionMs, exact = true)
                if (wasPlaying) viewModel.player.play()
            },
            onBrightnessChange = applyBrightness,
            onVolumeChange = applyVolume,
            onVerticalDragEnd = { hudState = GestureHudState.None },
            onLongPressSpeedStart = viewModel::beginTemporarySpeedBoost,
            onLongPressSpeedEnd = viewModel::endTemporarySpeedBoost,
            onZoomPan = applyZoomPan,
            onSliderScrubChange = { pos ->
                isSliderScrubbing = true
                sliderPositionMs = pos
                viewModel.requestSeekPreview(pos)
            },
            onSliderScrubFinish = {
                viewModel.seekTo(sliderPositionMs)
                viewModel.clearSeekPreview()
                isSliderScrubbing = false
            },
            onBack = handleClose,
            onMinimizeToMiniPlayer = {
                if (!isClosing && viewModel.minimizeToMiniPlayer()) {
                    isClosing = true
                    restoreWindowChrome()
                    onBack()
                }
            },
            onEnterPip = enterPip,
            onOpenTracks = { trackSheetOpen = true },
            onOpenTools = { toolsSheetOpen = true },
            onOpenCast = { castSheetOpen = true },
            isInPip = isInPip,
            isTabletopMode = metrics.isTabletopMode,
            modifier = Modifier
                .fillMaxSize()
                .vidplayerSharedBounds(
                    key = stageTransitionKey,
                    clipShape = RoundedCornerShape(0.dp),
                ),
        )

        if (useDockedSidebar && !isInPip) {
            AnimatedVisibility(
                visible = state.queueOpen,
                modifier = Modifier.align(Alignment.CenterEnd),
                enter = slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
                    initialOffsetX = { it },
                ) + fadeIn(tween(durationMillis = 180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    targetOffsetX = { it },
                ) + fadeOut(tween(durationMillis = 180, easing = FastOutSlowInEasing)),
            ) {
                DockedExpressiveQueueSidebar(
                    activeVideo = state.activeVideo,
                    queueVideos = state.queueVideos,
                    queueQuery = state.queueQuery,
                    queueVisualHits = state.queueVisualHits,
                    isQueueVectorSearching = state.isQueueVectorSearching,
                    visualSearchReady = state.visualSearchReady,
                    progressMap = state.progressMap,
                    previewState = state.previewState,
                    previewPlayer = viewModel.previewPlayer,
                    listState = queueListState,
                    width = metrics.queueSidebarWidth,
                    onQueryChange = viewModel::onQueueQueryChange,
                    onSelectVideo = viewModel::selectVideo,
                    onEnsureThumbnail = viewModel::ensureThumbnail,
                    onStartPreview = viewModel::startQueuePreview,
                    onStopPreview = viewModel::stopQueuePreview,
                    onBeginPreviewScrub = viewModel::beginQueuePreviewScrub,
                    onScrubPreview = viewModel::scrubQueuePreview,
                    onEndPreviewScrub = viewModel::endQueuePreviewScrub,
                    onLocateActive = locateActiveInQueue,
                    onClose = viewModel::closeQueue,
                    modifier = Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(12.dp),
                )
            }
        }

        if (!useDockedSidebar && !isInPip) {
            ModalExpressiveQueueSidebar(
                open = state.queueOpen,
                activeVideo = state.activeVideo,
                queueVideos = state.queueVideos,
                queueQuery = state.queueQuery,
                queueVisualHits = state.queueVisualHits,
                isQueueVectorSearching = state.isQueueVectorSearching,
                visualSearchReady = state.visualSearchReady,
                progressMap = state.progressMap,
                previewState = state.previewState,
                previewPlayer = viewModel.previewPlayer,
                listState = queueListState,
                sidebarWidth = metrics.queueSidebarWidth,
                onQueryChange = viewModel::onQueueQueryChange,
                onSelectVideo = viewModel::selectVideo,
                onEnsureThumbnail = viewModel::ensureThumbnail,
                onStartPreview = viewModel::startQueuePreview,
                onStopPreview = viewModel::stopQueuePreview,
                onBeginPreviewScrub = viewModel::beginQueuePreviewScrub,
                onScrubPreview = viewModel::scrubQueuePreview,
                onEndPreviewScrub = viewModel::endQueuePreviewScrub,
                onLocateActive = locateActiveInQueue,
                onClose = viewModel::closeQueue,
            )
        }

        if (trackSheetOpen && !isInPip) {
            TrackSelectorSheet(
                videoTitle = state.activeVideo?.title.orEmpty(),
                audioTracks = state.audioTracks,
                subtitleTracks = state.subtitleTracks,
                subtitlesDisabled = state.subtitlesDisabled,
                subtitleStyle = state.subtitleStyle,
                onlineSubtitles = state.onlineSubtitles,
                isSearchingSubtitles = state.isSearchingSubtitles,
                subtitleSearchError = state.subtitleSearchError,
                speechPacks = speechPacks,
                availableVoices = availableVoices,
                subtitleGenerationState = subtitleGenerationState,
                aiDubEnabled = state.aiDubEnabled,
                aiDubVoiceId = state.aiDubVoiceId,
                onSelectAudio = viewModel::selectAudioTrack,
                onSelectSubtitle = viewModel::selectSubtitleTrack,
                onPickExternalSubtitle = {
                    trackSheetOpen = false
                    subtitlePickerLauncher.launch(
                        arrayOf(
                            "application/x-subrip",
                            "text/vtt",
                            "text/plain",
                            "application/ttml+xml",
                            "*/*",
                        ),
                    )
                },
                onGenerateOfflineSubtitles = viewModel::generateOfflineSubtitles,
                onDownloadSpeechPack = viewModel::downloadSpeechPack,
                onCancelSpeechPackDownload = viewModel::cancelSpeechPackDownload,
                onToggleAiDub = viewModel::setAiDubEnabled,
                onSelectAiDubVoice = viewModel::selectAiDubVoice,
                onCloneCustomVoice = {
                    voiceSamplePickerLauncher.launch(arrayOf("audio/*", "video/*"))
                },
                onSearchOnlineSubtitles = { q -> viewModel.searchOnlineSubtitles(q) },
                onDownloadOnlineSubtitle = viewModel::downloadOnlineSubtitle,
                onSubtitleFontScaleChange = viewModel::setSubtitleFontScale,
                onSubtitleBgOpacityChange = viewModel::setSubtitleBgOpacity,
                onSubtitleBottomMarginChange = viewModel::setSubtitleBottomMarginDp,
                onAdjustSubtitleDelay = viewModel::adjustSubtitleDelayMs,
                onResetSubtitleDelay = viewModel::resetSubtitleDelay,
                onDismiss = { trackSheetOpen = false },
            )
        }

        if (toolsSheetOpen && !isInPip) {
            PlayerToolsSheet(
                positionMs = state.positionMs,
                abLoop = state.abLoop,
                clipExportState = state.clipExportState,
                audioBoostPercent = state.audioBoostPercent,
                audioOffsetMs = state.audioOffsetMs,
                eqPreset = state.eqPreset,
                eqBands = state.eqBands,
                pictureConfig = state.pictureConfig,
                bookmarks = state.bookmarks,
                skipSilenceEnabled = state.skipSilenceEnabled,
                filmstripScrubEnabled = state.filmstripScrubEnabled,
                videoTransform = state.videoTransform,
                hasFolderProfile = state.hasFolderProfile,
                dualVideo = state.dualVideo,
                dualSyncEnabled = state.dualSyncEnabled,
                dualAudioFocus = state.dualAudioFocus,
                queueVideos = state.queueVideos,
                backgroundAudioEnabled = state.backgroundAudioEnabled,
                sleepTimerMode = state.sleepTimerMode,
                sleepTimerRemainingMs = state.sleepTimerRemainingMs,
                chapters = state.chapters,
                onStepFrameBack = { viewModel.stepFrame(forward = false) },
                onStepFrameForward = { viewModel.stepFrame(forward = true) },
                onCaptureFrame = viewModel::captureCurrentFrame,
                onFindSimilarScene = {
                    viewModel.findSimilarToCurrentFrame(onNavigateBack = handleClose)
                },
                onHandoffToLan = viewModel::handoffToLanServer,
                onAddBookmark = viewModel::addCurrentBookmark,
                onJumpToBookmark = viewModel::jumpToBookmark,
                onDeleteBookmark = viewModel::deleteBookmark,
                onRotateClockwise = viewModel::rotateVideoClockwise,
                onToggleFlipH = viewModel::toggleFlipHorizontal,
                onToggleFlipV = viewModel::toggleFlipVertical,
                onResetTransform = viewModel::resetVideoTransform,
                onToggleSkipSilence = viewModel::setSkipSilenceEnabled,
                onToggleFilmstripScrub = viewModel::setFilmstripScrubEnabled,
                onSaveFolderProfile = viewModel::saveCurrentFolderProfile,
                onClearFolderProfile = viewModel::clearCurrentFolderProfile,
                onOpenDualVideo = viewModel::openDualVideo,
                onCloseDualVideo = viewModel::closeDualVideo,
                onToggleDualSync = viewModel::toggleDualSync,
                onCycleDualAudioFocus = viewModel::cycleDualAudioFocus,
                onSetPointA = viewModel::setAbPointA,
                onSetPointB = viewModel::setAbPointB,
                onClearAbLoop = viewModel::clearAbLoop,
                onExportClip = viewModel::exportClip,
                onCancelExport = viewModel::cancelClipExport,
                onAudioBoostChange = viewModel::setAudioBoostPercent,
                onAdjustAudioOffset = viewModel::adjustAudioOffsetMs,
                onResetAudioOffset = viewModel::resetAudioOffset,
                onSelectEqPreset = viewModel::setEqualizerPreset,
                onEqBandChange = viewModel::setEqualizerBandLevel,
                onPictureConfigChange = viewModel::updatePictureConfig,
                onResetPictureConfig = viewModel::resetPictureConfig,
                onBackgroundAudioChange = viewModel::setBackgroundAudioEnabled,
                onSleepTimerSelect = viewModel::setSleepTimer,
                onJumpToChapter = viewModel::jumpToChapter,
                onDismiss = { toolsSheetOpen = false },
            )
        }

        if (castSheetOpen && !isInPip) {
            CastDevicesSheet(
                devices = state.castDevices,
                isCasting = state.isCasting,
                connectedDeviceName = state.castDeviceName,
                onStartDiscovery = viewModel::startCastDiscovery,
                onStopDiscovery = viewModel::stopCastDiscovery,
                onSelectDevice = viewModel::castToDevice,
                onDisconnect = viewModel::disconnectCast,
                onDismiss = { castSheetOpen = false },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VideoStage(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    previewThumbnailPath: String?,
    sharedTransitionActive: Boolean,
    contentScale: ContentScale,
    controlsVisible: Boolean,
    isClosing: Boolean,
    hudState: GestureHudState,
    isSliderScrubbing: Boolean,
    sliderPositionMs: Long,
    speedMenuExpanded: Boolean,
    videoZoom: Float,
    videoPanX: Float,
    videoPanY: Float,
    onStageSizeChanged: (IntSize) -> Unit,
    onResetZoom: () -> Unit,
    onSpeedMenuExpandedChange: (Boolean) -> Unit,
    currentBrightnessProvider: () -> Float,
    currentVolumeProvider: () -> Float,
    onSingleTap: () -> Unit,
    onDoubleTapLeft: () -> Unit,
    onDoubleTapCenter: () -> Unit,
    onDoubleTapRight: () -> Unit,
    onScrubStart: () -> Unit,
    onScrubUpdate: (Long, Long) -> Unit,
    onScrubEnd: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onVerticalDragEnd: () -> Unit,
    onLongPressSpeedStart: () -> Unit,
    onLongPressSpeedEnd: () -> Unit,
    onZoomPan: (Float, Float, Float) -> Unit,
    onSliderScrubChange: (Long) -> Unit,
    onSliderScrubFinish: () -> Unit,
    onBack: () -> Unit,
    onMinimizeToMiniPlayer: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenTracks: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenCast: () -> Unit,
    isInPip: Boolean,
    isTabletopMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val isFullscreen = state.displayMode == PlayerDisplayMode.FULLSCREEN
    var hoverScrubPositionMs by remember { mutableStateOf<Long?>(null) }

    val leftGlowColor by animateColorAsState(
        targetValue = Color(state.ambientGlow.leftArgb),
        animationSpec = tween(durationMillis = 1_400),
        label = "ambientGlowLeft",
    )
    val rightGlowColor by animateColorAsState(
        targetValue = Color(state.ambientGlow.rightArgb),
        animationSpec = tween(durationMillis = 1_400),
        label = "ambientGlowRight",
    )

    val videoRenderEffect = remember(state.pictureConfig) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !state.pictureConfig.isDefault) {
            val matrix = buildPictureColorMatrix(state.pictureConfig)
            RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix)).asComposeRenderEffect()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clipToBounds()
            .onSizeChanged(onStageSizeChanged)
            .playerGestureSurface(
                enabled = !state.controlsLocked && state.errorMessage == null,
                durationMsProvider = { state.durationMs },
                currentPositionProvider = { viewModel.player.currentPosition.coerceAtLeast(0L) },
                isPlayingProvider = { viewModel.player.isPlaying },
                brightnessProvider = currentBrightnessProvider,
                volumeProvider = currentVolumeProvider,
                isZoomedProvider = { videoZoom > 1.01f },
                onSingleTap = onSingleTap,
                onDoubleTapLeft = onDoubleTapLeft,
                onDoubleTapCenter = onDoubleTapCenter,
                onDoubleTapRight = onDoubleTapRight,
                onScrubStart = onScrubStart,
                onScrubUpdate = onScrubUpdate,
                onScrubEnd = onScrubEnd,
                onBrightnessChange = onBrightnessChange,
                onVolumeChange = onVolumeChange,
                onVerticalDragEnd = onVerticalDragEnd,
                onLongPressSpeedStart = onLongPressSpeedStart,
                onLongPressSpeedEnd = onLongPressSpeedEnd,
                onZoomPan = onZoomPan,
            ),
    ) {
        if (!isFullscreen && !isInPip && state.pictureConfig.ambientGlowEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                leftGlowColor.copy(alpha = 0.52f),
                                Color(0xFF04070A),
                                rightGlowColor.copy(alpha = 0.52f),
                            ),
                        ),
                    ),
            )
        }

        val flipH = if (state.videoTransform.flipHorizontal) -1f else 1f
        val flipV = if (state.videoTransform.flipVertical) -1f else 1f
        val rotationDeg = state.videoTransform.rotationDegrees.toFloat()

        val secondaryPlayer = viewModel.secondaryPlayer
        val dualVideo = state.dualVideo
        val posterPath = state.activeVideo?.thumbnailPath ?: previewThumbnailPath
        val posterModel = remember(posterPath) {
            val p = posterPath ?: return@remember null
            if (p.startsWith("http://") || p.startsWith("https://")) p else File(p)
        }

        if (posterModel != null && (sharedTransitionActive || state.isBuffering || state.videoWidth <= 0 || isClosing)) {
            AsyncImage(
                model = posterModel,
                contentDescription = state.activeVideo?.title,
                contentScale = if (sharedTransitionActive) ContentScale.Crop else contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (!isClosing && !sharedTransitionActive) {
            if (isTabletopMode && !isInPip && dualVideo == null) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clipToBounds(),
                    ) {
                        ContentFrame(
                            player = viewModel.player,
                            contentScale = contentScale,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = videoZoom * flipH
                                    scaleY = videoZoom * flipV
                                    rotationZ = rotationDeg
                                    translationX = videoPanX
                                    translationY = videoPanY
                                    renderEffect = videoRenderEffect
                                },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(Color(0xFF070C12)),
                    )
                }
            } else if (dualVideo != null && secondaryPlayer != null && !isInPip) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds(),
                    ) {
                        ContentFrame(
                            player = viewModel.player,
                            contentScale = contentScale,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = videoZoom * flipH
                                    scaleY = videoZoom * flipV
                                    rotationZ = rotationDeg
                                    translationX = videoPanX
                                    translationY = videoPanY
                                    renderEffect = videoRenderEffect
                                },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds(),
                    ) {
                        ContentFrame(
                            player = secondaryPlayer,
                            contentScale = contentScale,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Surface(
                            onClick = viewModel::closeDualVideo,
                            shape = CircleShape,
                            color = Color(0xBB0D141C),
                            contentColor = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .padding(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = dualVideo.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(120.dp),
                                )
                                Icon(Icons.Rounded.Close, contentDescription = "Close dual video", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            } else {
                val stageContext = LocalContext.current
                val stageActivity = remember(stageContext) { stageContext.findActivity() }
                ContentFrame(
                    player = viewModel.player,
                    contentScale = contentScale,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coords ->
                            if (!viewModel.isStandaloneWindow) {
                                val b = coords.boundsInWindow()
                                if (b.width > 1f && b.height > 1f) {
                                    viewModel.pipController.updateSourceRect(
                                        stageActivity,
                                        Rect(
                                            b.left.roundToInt(),
                                            b.top.roundToInt(),
                                            b.right.roundToInt(),
                                            b.bottom.roundToInt(),
                                        ),
                                    )
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = videoZoom * flipH
                            scaleY = videoZoom * flipV
                            rotationZ = rotationDeg
                            translationX = videoPanX
                            translationY = videoPanY
                            renderEffect = videoRenderEffect
                        },
                )
            }
        }

        if (state.isCasting && state.castDeviceName != null && !isInPip) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB805080C)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.CastConnected,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = "Casting to ${state.castDeviceName}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        FilledTonalButton(
                            onClick = viewModel::disconnectCast,
                            shape = CircleShape,
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stop casting")
                        }
                    }
                }
            }
        }

        SubtitleOverlay(
            cues = state.activeCues,
            controlsVisible = controlsVisible && !state.controlsLocked,
            isInPip = isInPip,
            styleConfig = state.subtitleStyle,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        if (state.isBuffering && state.errorMessage == null && !state.isCasting) {
            LoadingIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp),
            )
        }

        AnimatedVisibility(
            visible = state.isSpeedBoostActive && !isInPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp),
        ) {
            ExpressiveHudPill {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "${state.speedBoostValue}x",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = videoZoom > 1.01f && !isInPip && !state.isSpeedBoostActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (controlsVisible) 82.dp else 18.dp),
        ) {
            AssistChip(
                onClick = onResetZoom,
                leadingIcon = {
                    Icon(
                        Icons.Rounded.ZoomOutMap,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                label = {
                    Text("${String.format(Locale.US, "%.1f", videoZoom)}x · Reset")
                },
                shape = CircleShape,
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = Color(0xCC0D141C),
                    labelColor = Color.White,
                ),
            )
        }

        AnimatedVisibility(
            visible = state.statusBannerMessage != null && !isInPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (controlsVisible) 124.dp else 64.dp),
        ) {
            state.statusBannerMessage?.let { msg ->
                AssistChip(
                    onClick = viewModel::dismissStatusBanner,
                    label = { Text(msg, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    shape = CircleShape,
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = Color(0xDD111B24),
                        labelColor = Color.White,
                    ),
                )
            }
        }

        AnimatedVisibility(
            visible = state.controlsLocked && controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(16.dp),
        ) {
            FilledTonalButton(
                onClick = viewModel::toggleControlsLocked,
                shape = CircleShape,
            ) {
                Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Unlock")
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !state.controlsLocked && state.errorMessage == null,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xDD000000), Color.Transparent),
                            ),
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = Color(0xCC16161B),
                            contentColor = Color.White,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.activeVideo?.title.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = state.activeVideo?.let {
                                val sizeStr = if (it.sizeBytes > 0L) VideoFormats.formatBytes(it.sizeBytes) else ""
                                val extStr = it.extension.uppercase()
                                val boostStr = if (state.audioBoostPercent > 100) "Boost ${state.audioBoostPercent}%" else ""
                                listOf(state.displayMode.label, sizeStr, extStr, boostStr)
                                    .filter { part -> part.isNotBlank() }
                                    .joinToString(" · ")
                            }.orEmpty()
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.72f),
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color(0xCC16161B),
                            contentColor = Color.White,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                IconButton(onClick = onOpenCast) {
                                    Icon(
                                        imageVector = if (state.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                        contentDescription = "Cast",
                                        tint = if (state.isCasting) MaterialTheme.colorScheme.primary else Color.White,
                                    )
                                }
                                IconButton(onClick = onMinimizeToMiniPlayer) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Mini player")
                                }
                                IconButton(onClick = onEnterPip) {
                                    Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "PiP")
                                }
                                FilledIconToggleButton(
                                    checked = state.queueOpen,
                                    onCheckedChange = { viewModel.toggleQueue() },
                                    colors = IconButtonDefaults.filledIconToggleButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = Color.White,
                                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Queue")
                                }
                                IconButton(onClick = viewModel::toggleDisplayMode) {
                                    Icon(
                                        imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        contentDescription = if (isFullscreen) "Switch to Theater mode" else "Switch to Fullscreen",
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.resumedFromMs > 0L) {
                            AssistChip(
                                onClick = viewModel::restartFromBeginning,
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Replay,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                label = {
                                    Text("Resumed ${VideoFormats.formatDurationMs(state.resumedFromMs)} · Restart")
                                },
                                shape = CircleShape,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = Color(0xAA0D141C),
                                    labelColor = Color.White,
                                ),
                            )
                        }

                        val loopStartMs = state.abLoop.startMs
                        val loopEndMs = state.abLoop.endMs
                        if (loopStartMs != null) {
                            val loopText = if (loopEndMs != null && loopEndMs > loopStartMs) {
                                "A-B ${VideoFormats.formatDurationMs(loopStartMs)} → ${VideoFormats.formatDurationMs(loopEndMs)}"
                            } else {
                                "Point A ${VideoFormats.formatDurationMs(loopStartMs)}"
                            }
                            AssistChip(
                                onClick = viewModel::clearAbLoop,
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Repeat,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                label = { Text("$loopText · Clear") },
                                shape = CircleShape,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = Color(0xAA0D141C),
                                    labelColor = Color.White,
                                ),
                            )
                        }

                        if (state.backgroundAudioEnabled) {
                            AssistChip(
                                onClick = onOpenTools,
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Headphones,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                label = { Text("Bg Audio") },
                                shape = CircleShape,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = Color(0xAA0D141C),
                                    labelColor = Color.White,
                                ),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xE0000000)),
                            ),
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val durationMs = state.durationMs.coerceAtLeast(1L)
                    val shownPositionMs = if (isSliderScrubbing) sliderPositionMs else state.positionMs
                    val previewTargetMs = when {
                        isSliderScrubbing -> sliderPositionMs
                        hoverScrubPositionMs != null -> hoverScrubPositionMs
                        else -> null
                    }

                    if (previewTargetMs != null) {
                        val thumbFraction = (previewTargetMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                        ) {
                            val cardWidth = 224.dp.coerceAtMost(maxWidth)
                            val timeLabelPadding = 48.dp
                            val usableTrack = (maxWidth - timeLabelPadding * 2).coerceAtLeast(1.dp)
                            val idealCenter = timeLabelPadding + usableTrack * thumbFraction
                            val xOffset = (idealCenter - cardWidth / 2f).coerceIn(0.dp, (maxWidth - cardWidth).coerceAtLeast(0.dp))
                            Box(modifier = Modifier.offset(x = xOffset)) {
                                SeekPreviewThumbnailCard(
                                    bitmap = state.seekPreviewBitmap,
                                    positionMs = previewTargetMs,
                                    chapterTitle = findChapterTitle(state.chapters, previewTargetMs),
                                    cardWidth = cardWidth,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = VideoFormats.formatDurationMs(shownPositionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .pointerInput(durationMs) {
                                    awaitPointerEventScope {
                                        var lastHoverRequestWallMs = 0L
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            when (event.type) {
                                                PointerEventType.Enter, PointerEventType.Move -> {
                                                    val posX = event.changes.firstOrNull()?.position?.x ?: continue
                                                    val ratio = (posX / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                    val targetMs = (ratio * durationMs).toLong()
                                                    hoverScrubPositionMs = targetMs
                                                    val now = System.currentTimeMillis()
                                                    if (now - lastHoverRequestWallMs >= 65L) {
                                                        lastHoverRequestWallMs = now
                                                        viewModel.requestSeekPreview(targetMs)
                                                    }
                                                }
                                                PointerEventType.Exit -> {
                                                    hoverScrubPositionMs = null
                                                    if (!isSliderScrubbing) viewModel.clearSeekPreview()
                                                }
                                                else -> Unit
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Slider(
                                value = shownPositionMs.coerceIn(0L, durationMs).toFloat(),
                                onValueChange = { onSliderScrubChange(it.toLong()) },
                                onValueChangeFinished = onSliderScrubFinish,
                                valueRange = 0f..durationMs.toFloat(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                                ),
                            )
                            if (state.chapters.isNotEmpty() || state.abLoop.startMs != null || state.bookmarks.isNotEmpty()) {
                                val accentColor = MaterialTheme.colorScheme.tertiary
                                val bookmarkColor = Color(0xFFFFCA62)
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp)
                                        .height(10.dp),
                                ) {
                                    val w = size.width
                                    val midY = size.height / 2f
                                    state.chapters.forEach { ch ->
                                        if (ch.startMs > 0L && ch.startMs < durationMs) {
                                            val x = (ch.startMs.toFloat() / durationMs.toFloat()) * w
                                            drawLine(
                                                color = Color.White.copy(alpha = 0.78f),
                                                start = Offset(x, midY - 4.dp.toPx()),
                                                end = Offset(x, midY + 4.dp.toPx()),
                                                strokeWidth = 2.dp.toPx(),
                                            )
                                        }
                                    }
                                    state.bookmarks.forEach { bm ->
                                        val bx = (bm.positionMs.coerceIn(0L, durationMs).toFloat() / durationMs.toFloat()) * w
                                        drawCircle(bookmarkColor, radius = 3.2.dp.toPx(), center = Offset(bx, midY))
                                    }
                                    val aMs = state.abLoop.startMs
                                    val bMs = state.abLoop.endMs
                                    if (aMs != null) {
                                        val ax = (aMs.coerceIn(0L, durationMs).toFloat() / durationMs.toFloat()) * w
                                        drawCircle(accentColor, radius = 3.5.dp.toPx(), center = Offset(ax, midY))
                                        if (bMs != null && bMs > aMs) {
                                            val bx = (bMs.coerceIn(0L, durationMs).toFloat() / durationMs.toFloat()) * w
                                            drawLine(
                                                color = accentColor.copy(alpha = 0.85f),
                                                start = Offset(ax, midY),
                                                end = Offset(bx, midY),
                                                strokeWidth = 3.dp.toPx(),
                                            )
                                            drawCircle(accentColor, radius = 3.5.dp.toPx(), center = Offset(bx, midY))
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = VideoFormats.formatDurationMs(state.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                    }

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val hasActiveTool = state.abLoop.isActive ||
                            state.audioBoostPercent > 100 ||
                            state.audioOffsetMs != 0L ||
                            state.eqPreset != EqualizerPreset.OFF ||
                            !state.pictureConfig.isDefault ||
                            !state.videoTransform.isDefault ||
                            state.skipSilenceEnabled ||
                            state.dualVideo != null ||
                            state.bookmarks.isNotEmpty() ||
                            state.backgroundAudioEnabled ||
                            state.sleepTimerMode != SleepTimerMode.OFF ||
                            state.clipExportState.isExporting

                        HorizontalFloatingToolbar(
                            expanded = true,
                            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                                toolbarContainerColor = Color(0xDC16161B),
                                toolbarContentColor = Color.White,
                            ),
                            leadingContent = {
                                IconButton(onClick = viewModel::toggleControlsLocked) {
                                    Icon(Icons.Rounded.Lock, contentDescription = "Lock controls")
                                }
                                Box {
                                    IconButton(onClick = { onSpeedMenuExpandedChange(true) }) {
                                        Icon(Icons.Rounded.Speed, contentDescription = "Speed")
                                    }
                                    DropdownMenu(
                                        expanded = speedMenuExpanded,
                                        onDismissRequest = { onSpeedMenuExpandedChange(false) },
                                    ) {
                                        listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = "${speed}x",
                                                        fontWeight = if (state.playbackSpeed == speed) FontWeight.Bold else FontWeight.Normal,
                                                    )
                                                },
                                                onClick = {
                                                    onSpeedMenuExpandedChange(false)
                                                    viewModel.setPlaybackSpeed(speed)
                                                },
                                            )
                                        }
                                    }
                                }
                                IconButton(onClick = onOpenTracks) {
                                    Icon(
                                        Icons.Rounded.Subtitles,
                                        contentDescription = "Audio and subtitles",
                                        tint = if (!state.subtitlesDisabled && state.subtitleTracks.any { it.isSelected }) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.White
                                        },
                                    )
                                }
                                IconButton(onClick = { viewModel.playPrevious() }) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous")
                                }
                                IconButton(onClick = { viewModel.seekBy(-(state.seekStepSeconds * 1000L)) }) {
                                    Icon(Icons.Rounded.FastRewind, contentDescription = "Rewind")
                                }
                            },
                            trailingContent = {
                                IconButton(onClick = { viewModel.seekBy(state.seekStepSeconds * 1000L) }) {
                                    Icon(Icons.Rounded.FastForward, contentDescription = "Forward")
                                }
                                IconButton(onClick = { viewModel.playNext() }) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next")
                                }
                                IconButton(onClick = onOpenTools) {
                                    Icon(
                                        Icons.Rounded.Tune,
                                        contentDescription = "Player tools",
                                        tint = if (hasActiveTool) MaterialTheme.colorScheme.primary else Color.White,
                                    )
                                }
                                if (!isFullscreen) {
                                    IconButton(onClick = viewModel::cycleResizeMode) {
                                        Icon(
                                            Icons.Rounded.AspectRatio,
                                            contentDescription = "Aspect ${state.resizeMode.label}",
                                        )
                                    }
                                } else {
                                    IconButton(onClick = viewModel::toggleDisplayMode) {
                                        Icon(
                                            imageVector = Icons.Rounded.FullscreenExit,
                                            contentDescription = "Theater mode",
                                        )
                                    }
                                }
                                IconButton(onClick = viewModel::toggleMute) {
                                    Icon(
                                        imageVector = if (state.muted) Icons.AutoMirrored.Rounded.VolumeOff
                                        else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = if (state.muted) "Unmute" else "Mute",
                                    )
                                }
                            },
                        ) {
                            val playCorner by animateDpAsState(
                                targetValue = if (state.isPlaying) 15.dp else 28.dp,
                                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                label = "playMorphCorner",
                            )
                            FilledIconButton(
                                onClick = { viewModel.togglePlayPause() },
                                modifier = Modifier
                                    .width(64.dp)
                                    .height(48.dp),
                                shape = RoundedCornerShape(playCorner),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        when (val hud = hudState) {
            GestureHudState.None -> Unit
            is GestureHudState.Scrub -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.seekPreviewBitmap != null) {
                        SeekPreviewThumbnailCard(
                            bitmap = state.seekPreviewBitmap,
                            positionMs = hud.targetMs,
                            chapterTitle = findChapterTitle(state.chapters, hud.targetMs),
                        )
                    }
                    ExpressiveHudPill {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = VideoFormats.formatDurationMs(hud.targetMs),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                            )
                            Text(
                                text = VideoFormats.formatSignedDeltaMs(hud.deltaMs),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            is GestureHudState.Brightness -> {
                val icon = when {
                    hud.fraction < 0.33f -> Icons.Rounded.BrightnessLow
                    hud.fraction < 0.67f -> Icons.Rounded.BrightnessMedium
                    else -> Icons.Rounded.BrightnessHigh
                }
                ExpressiveVerticalGauge(
                    icon = icon,
                    label = "Brightness",
                    fraction = hud.fraction,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 24.dp),
                )
            }
            is GestureHudState.Volume -> {
                val icon = when {
                    hud.fraction <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
                    hud.fraction < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                }
                ExpressiveVerticalGauge(
                    icon = icon,
                    label = "Volume",
                    fraction = hud.fraction,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 24.dp),
                )
            }
            is GestureHudState.TapAction -> {
                val align = when (hud.isSeekForward) {
                    false -> Alignment.CenterStart
                    true -> Alignment.CenterEnd
                    null -> Alignment.Center
                }
                ExpressiveHudPill(
                    modifier = Modifier
                        .align(align)
                        .padding(horizontal = 32.dp),
                ) {
                    Text(
                        text = hud.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                }
            }
        }

        if (state.errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xDD05080C))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                ExpressiveStatusCard(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Playback failed",
                    message = state.errorMessage,
                    primaryActionLabel = "Retry",
                    onPrimaryAction = viewModel::retry,
                    secondaryActionLabel = "Back to library",
                    onSecondaryAction = onBack,
                    isError = true,
                )
            }
        }
    }
}

@Composable
private fun SeekPreviewThumbnailCard(
    bitmap: Bitmap?,
    positionMs: Long,
    chapterTitle: String?,
    cardWidth: androidx.compose.ui.unit.Dp = 224.dp,
) {
    Column(
        modifier = Modifier.width(cardWidth),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF0C1219),
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)),
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF141E28)),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Color(0xCC060A0F),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp),
                ) {
                    Text(
                        text = VideoFormats.formatDurationMs(positionMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                    )
                }
            }
        }
        if (!chapterTitle.isNullOrBlank()) {
            Surface(
                shape = CircleShape,
                color = Color(0xC8080D13),
            ) {
                Text(
                    text = chapterTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

private fun buildPictureColorMatrix(config: PictureFilterConfig): ColorMatrix {
    val result = ColorMatrix()

    if (config.saturation != 1f) {
        val sat = ColorMatrix().apply { setSaturation(config.saturation.coerceIn(0f, 2f)) }
        result.postConcat(sat)
    }

    val contrast = config.contrast.coerceIn(0.6f, 1.6f)
    val brightnessOffset = config.brightness.coerceIn(-0.4f, 0.4f) * 255f
    val translate = ((-0.5f * contrast + 0.5f) * 255f) + brightnessOffset
    val warmth = config.warmth.coerceIn(-0.4f, 0.4f)
    val rScale = (contrast * (1f + warmth * 0.35f)).coerceAtLeast(0.2f)
    val gScale = contrast
    val bScale = (contrast * (1f - warmth * 0.45f)).coerceAtLeast(0.2f)

    val adjust = ColorMatrix(
        floatArrayOf(
            rScale, 0f, 0f, 0f, translate,
            0f, gScale, 0f, 0f, translate,
            0f, 0f, bScale, 0f, translate,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    result.postConcat(adjust)
    return result
}

private fun findChapterTitle(chapters: List<ChapterMarker>, positionMs: Long): String? {
    if (chapters.isEmpty()) return null
    return chapters.lastOrNull { it.startMs <= positionMs }?.title
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun readInitialBrightness(activity: Activity?, context: Context): Float {
    val windowValue = activity?.window?.attributes?.screenBrightness ?: -1f
    if (windowValue in 0f..1f) return windowValue
    val systemValue = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(128)
    return (systemValue / 255f).coerceIn(0.05f, 1f)
}

private fun readSystemVolumeFraction(audioManager: AudioManager): Float {
    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    return (current.toFloat() / max.toFloat()).coerceIn(0f, 1f)
}

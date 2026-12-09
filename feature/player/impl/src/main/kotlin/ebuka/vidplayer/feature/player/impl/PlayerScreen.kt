package ebuka.vidplayer.feature.player.impl

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.compose.ContentFrame
import ebuka.vidplayer.core.designsystem.adaptive.rememberAdaptiveMetrics
import ebuka.vidplayer.core.designsystem.components.ExpressiveHudPill
import ebuka.vidplayer.core.designsystem.components.ExpressiveStatusCard
import ebuka.vidplayer.core.designsystem.components.ExpressiveVerticalGauge
import ebuka.vidplayer.core.model.ResizeMode
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.feature.player.api.PlayerKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerScreen(
    key: PlayerKey,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val metrics = rememberAdaptiveMetrics()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val queueListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var lastAnchoredVideoId by remember { mutableStateOf<String?>(null) }

    var controlsVisible by remember { mutableStateOf(true) }
    var hudState by remember { mutableStateOf<GestureHudState>(GestureHudState.None) }
    var isSliderScrubbing by remember { mutableStateOf(false) }
    var sliderPositionMs by remember { mutableLongStateOf(0L) }
    var speedMenuExpanded by remember { mutableStateOf(false) }

    var currentBrightness by remember {
        mutableFloatStateOf(readInitialBrightness(activity, context))
    }
    var currentVolumeFraction by remember {
        mutableFloatStateOf(readSystemVolumeFraction(audioManager))
    }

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

    LaunchedEffect(controlsVisible, state.isPlaying, state.controlsLocked, isSliderScrubbing, speedMenuExpanded) {
        if (controlsVisible && state.isPlaying && !state.controlsLocked && !isSliderScrubbing && !speedMenuExpanded) {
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

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.pausePlayback()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(activity, state.theaterMode) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (state.theaterMode) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val win = activity?.window
            if (win != null) {
                WindowCompat.getInsetsController(win, win.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
                val params = win.attributes
                params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                win.attributes = params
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

    BackHandler(enabled = state.queueOpen || state.theaterMode) {
        when {
            state.queueOpen -> viewModel.closeQueue()
            state.theaterMode -> viewModel.toggleTheater()
        }
    }

    val contentScale = when (state.resizeMode) {
        ResizeMode.FIT -> ContentScale.Fit
        ResizeMode.FILL -> ContentScale.Crop
        ResizeMode.ZOOM -> ContentScale.FillBounds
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
        viewModel.setPlayerVolume(if (clamped > 0f) 1f else 0f)
        hudState = GestureHudState.Volume(clamped)
    }

    val enterPip: () -> Unit = {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            runCatching { activity.enterPictureInPictureMode(params) }
        }
    }

    val seekStepMs = state.seekStepSeconds * 1000L

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (state.theaterMode) Color.Black else MaterialTheme.colorScheme.background)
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
                    Key.T -> {
                        viewModel.toggleTheater()
                        true
                    }
                    Key.Q -> {
                        viewModel.toggleQueue()
                        true
                    }
                    Key.Escape -> {
                        when {
                            state.queueOpen -> viewModel.closeQueue()
                            state.theaterMode -> viewModel.toggleTheater()
                            else -> onBack()
                        }
                        true
                    }
                    else -> false
                }
            },
    ) {
        val useDockedSidebar = metrics.dockQueueSidebar && !state.theaterMode

        if (state.theaterMode) {
            VideoStage(
                state = state,
                viewModel = viewModel,
                contentScale = contentScale,
                controlsVisible = controlsVisible,
                hudState = hudState,
                isSliderScrubbing = isSliderScrubbing,
                sliderPositionMs = sliderPositionMs,
                speedMenuExpanded = speedMenuExpanded,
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
                    viewModel.seekTo(target)
                    hudState = GestureHudState.Scrub(target, delta)
                },
                onScrubEnd = { wasPlaying ->
                    hudState = GestureHudState.None
                    if (wasPlaying) viewModel.player.play()
                },
                onBrightnessChange = applyBrightness,
                onVolumeChange = applyVolume,
                onVerticalDragEnd = { hudState = GestureHudState.None },
                onSliderScrubChange = { pos ->
                    isSliderScrubbing = true
                    sliderPositionMs = pos
                },
                onSliderScrubFinish = {
                    viewModel.seekTo(sliderPositionMs)
                    isSliderScrubbing = false
                },
                onBack = onBack,
                onEnterPip = enterPip,
                showTopBarInStage = true,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    NormalModeHeader(
                        state = state,
                        onBack = onBack,
                        onToggleQueue = viewModel::toggleQueue,
                        onToggleTheater = viewModel::toggleTheater,
                        onEnterPip = enterPip,
                    )

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val wideLandscape = maxWidth > 700.dp
                        val stageModifier = if (wideLandscape) {
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 320.dp, max = 560.dp)
                                .aspectRatio(16f / 9f, matchHeightConstraintsFirst = true)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.large)
                                .background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(modifier = stageModifier) {
                                VideoStage(
                                    state = state,
                                    viewModel = viewModel,
                                    contentScale = contentScale,
                                    controlsVisible = controlsVisible,
                                    hudState = hudState,
                                    isSliderScrubbing = isSliderScrubbing,
                                    sliderPositionMs = sliderPositionMs,
                                    speedMenuExpanded = speedMenuExpanded,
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
                                        viewModel.seekTo(target)
                                        hudState = GestureHudState.Scrub(target, delta)
                                    },
                                    onScrubEnd = { wasPlaying ->
                                        hudState = GestureHudState.None
                                        if (wasPlaying) viewModel.player.play()
                                    },
                                    onBrightnessChange = applyBrightness,
                                    onVolumeChange = applyVolume,
                                    onVerticalDragEnd = { hudState = GestureHudState.None },
                                    onSliderScrubChange = { pos ->
                                        isSliderScrubbing = true
                                        sliderPositionMs = pos
                                    },
                                    onSliderScrubFinish = {
                                        viewModel.seekTo(sliderPositionMs)
                                        isSliderScrubbing = false
                                    },
                                    onBack = onBack,
                                    onEnterPip = enterPip,
                                    showTopBarInStage = false,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }

                    NormalModeMetadataFooter(
                        state = state,
                        onRestart = viewModel::restartFromBeginning,
                    )
                }

                if (useDockedSidebar) {
                    AnimatedVisibility(
                        visible = state.queueOpen,
                        enter = slideInHorizontally(
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                            initialOffsetX = { it / 2 },
                        ) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                        exit = slideOutHorizontally(
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            targetOffsetX = { it / 2 },
                        ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                    ) {
                        DockedExpressiveQueueSidebar(
                            activeVideo = state.activeVideo,
                            queueVideos = state.queueVideos,
                            queueQuery = state.queueQuery,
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
                        )
                    }
                }
            }
        }

        if (!useDockedSidebar) {
            ModalExpressiveQueueSidebar(
                open = state.queueOpen,
                activeVideo = state.activeVideo,
                queueVideos = state.queueVideos,
                queueQuery = state.queueQuery,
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
    }
}

@Composable
private fun NormalModeHeader(
    state: PlayerUiState,
    onBack: () -> Unit,
    onToggleQueue: () -> Unit,
    onToggleTheater: () -> Unit,
    onEnterPip: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FilledTonalIconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to library")
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "NOW PLAYING",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = state.activeVideo?.title ?: "Loading…",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FilledTonalIconButton(onClick = onEnterPip) {
            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture-in-picture")
        }
        FilledTonalIconButton(onClick = onToggleTheater) {
            Icon(Icons.Rounded.Fullscreen, contentDescription = "Theater mode")
        }
        FilledIconToggleButton(
            checked = state.queueOpen,
            onCheckedChange = { onToggleQueue() },
        ) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Toggle queue")
        }
    }
}

@Composable
private fun NormalModeMetadataFooter(
    state: PlayerUiState,
    onRestart: () -> Unit,
) {
    val video = state.activeVideo ?: return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.resumedFromMs > 0L && state.errorMessage == null) {
            AssistChip(
                onClick = onRestart,
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                label = {
                    Text("Resumed from ${VideoFormats.formatDurationMs(state.resumedFromMs)} · Tap to restart")
                },
                shape = CircleShape,
            )
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (video.sizeBytes > 0L) {
                        Text(
                            text = VideoFormats.formatBytes(video.sizeBytes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (video.createdAtMs > 0L) {
                        Text(
                            text = "·  Added ${VideoFormats.formatDate(video.createdAtMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = video.fileName,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Drag horizontally to scrub · Left edge brightness · Right edge volume · Double-tap sides to seek",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VideoStage(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    contentScale: ContentScale,
    controlsVisible: Boolean,
    hudState: GestureHudState,
    isSliderScrubbing: Boolean,
    sliderPositionMs: Long,
    speedMenuExpanded: Boolean,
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
    onSliderScrubChange: (Long) -> Unit,
    onSliderScrubFinish: () -> Unit,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    showTopBarInStage: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(Color.Black)
            .playerGestureSurface(
                enabled = !state.controlsLocked && state.errorMessage == null,
                durationMsProvider = { state.durationMs },
                currentPositionProvider = { viewModel.player.currentPosition.coerceAtLeast(0L) },
                isPlayingProvider = { viewModel.player.isPlaying },
                brightnessProvider = currentBrightnessProvider,
                volumeProvider = currentVolumeProvider,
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
            ),
    ) {
        ContentFrame(
            player = viewModel.player,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )

        if (state.isBuffering && state.errorMessage == null) {
            LoadingIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp),
            )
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
                if (showTopBarInStage) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xD6000000), Color.Transparent),
                                ),
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalIconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
                                "${VideoFormats.formatBytes(it.sizeBytes)} · ${it.extension.uppercase()}"
                            }.orEmpty()
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.72f),
                                )
                            }
                        }
                        FilledTonalIconButton(onClick = onEnterPip) {
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "PiP")
                        }
                        FilledTonalIconButton(onClick = viewModel::toggleQueue) {
                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Queue")
                        }
                        FilledTonalIconButton(onClick = viewModel::toggleTheater) {
                            Icon(Icons.Rounded.FullscreenExit, contentDescription = "Exit theater")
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
                        .then(if (showTopBarInStage) Modifier.navigationBarsPadding() else Modifier)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val durationMs = state.durationMs.coerceAtLeast(1L)
                    val shownPositionMs = if (isSliderScrubbing) sliderPositionMs else state.positionMs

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
                        Slider(
                            value = shownPositionMs.coerceIn(0L, durationMs).toFloat(),
                            onValueChange = { onSliderScrubChange(it.toLong()) },
                            onValueChangeFinished = onSliderScrubFinish,
                            valueRange = 0f..durationMs.toFloat(),
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                            ),
                        )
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
                        HorizontalFloatingToolbar(
                            expanded = true,
                            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                                toolbarContainerColor = Color(0xCC121C26),
                                toolbarContentColor = Color.White,
                            ),
                            leadingContent = {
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
                                IconButton(onClick = viewModel::cycleResizeMode) {
                                    Icon(Icons.Rounded.AspectRatio, contentDescription = "Aspect ${state.resizeMode.label}")
                                }
                                IconButton(onClick = viewModel::toggleMute) {
                                    Icon(
                                        imageVector = if (state.muted) Icons.AutoMirrored.Rounded.VolumeOff
                                        else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = if (state.muted) "Unmute" else "Mute",
                                    )
                                }
                                IconButton(onClick = viewModel::toggleControlsLocked) {
                                    Icon(Icons.Rounded.Lock, contentDescription = "Lock controls")
                                }
                                if (!showTopBarInStage) {
                                    IconButton(onClick = viewModel::toggleTheater) {
                                        Icon(Icons.Rounded.Fullscreen, contentDescription = "Theater mode")
                                    }
                                }
                            },
                        ) {
                            FilledIconButton(
                                onClick = { viewModel.togglePlayPause() },
                                modifier = Modifier.width(56.dp),
                                shape = if (state.isPlaying) RoundedCornerShape(16.dp) else CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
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
                ExpressiveHudPill(modifier = Modifier.align(Alignment.Center)) {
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

package ebuka.vidplayer.feature.player.impl

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.compose.AsyncImage
import ebuka.vidplayer.core.designsystem.components.ExpressiveLazyListScrollbar
import ebuka.vidplayer.core.designsystem.components.ExpressiveScrollToTopFab
import ebuka.vidplayer.core.model.PlaybackProgress
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualSearchHit
import ebuka.vidplayer.core.player.PreviewState
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModalExpressiveQueueSidebar(
    open: Boolean,
    activeVideo: VideoItem?,
    queueVideos: List<VideoItem>,
    queueQuery: String,
    queueVisualHits: Map<String, VisualSearchHit>,
    isQueueVectorSearching: Boolean,
    visualSearchReady: Boolean,
    progressMap: Map<String, PlaybackProgress>,
    previewState: PreviewState,
    previewPlayer: Player?,
    listState: LazyListState,
    sidebarWidth: Dp,
    onQueryChange: (String) -> Unit,
    onSelectVideo: (VideoItem, Long?) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
    onStartPreview: (VideoItem) -> Unit,
    onStopPreview: () -> Unit,
    onBeginPreviewScrub: () -> Unit,
    onScrubPreview: (Long) -> Unit,
    onEndPreviewScrub: () -> Unit,
    onLocateActive: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = fadeOut(tween(durationMillis = 180, easing = FastOutSlowInEasing)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(onClick = onClose),
            )
        }

        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                initialOffsetX = { it },
            ),
            exit = slideOutHorizontally(
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                targetOffsetX = { it },
            ),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = sidebarWidth)
                    .fillMaxWidth(0.88f)
                    .pointerInput(Unit) {
                        var dragAccumulated = 0f
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (dragAccumulated > 90f) onClose()
                                dragAccumulated = 0f
                            },
                            onDragCancel = { dragAccumulated = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                if (dragAmount > 0f) dragAccumulated += dragAmount
                            },
                        )
                    },
                shape = RoundedCornerShape(topStart = 32.dp, bottomStart = 32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 4.dp,
            ) {
                QueueSidebarContent(
                    activeVideo = activeVideo,
                    queueVideos = queueVideos,
                    queueQuery = queueQuery,
                    queueVisualHits = queueVisualHits,
                    isQueueVectorSearching = isQueueVectorSearching,
                    visualSearchReady = visualSearchReady,
                    progressMap = progressMap,
                    previewState = previewState,
                    previewPlayer = previewPlayer,
                    listState = listState,
                    onQueryChange = onQueryChange,
                    onSelectVideo = onSelectVideo,
                    onEnsureThumbnail = onEnsureThumbnail,
                    onStartPreview = onStartPreview,
                    onStopPreview = onStopPreview,
                    onBeginPreviewScrub = onBeginPreviewScrub,
                    onScrubPreview = onScrubPreview,
                    onEndPreviewScrub = onEndPreviewScrub,
                    onLocateActive = onLocateActive,
                    onClose = onClose,
                    modifier = Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                )
            }
        }
    }
}

@Composable
fun DockedExpressiveQueueSidebar(
    activeVideo: VideoItem?,
    queueVideos: List<VideoItem>,
    queueQuery: String,
    queueVisualHits: Map<String, VisualSearchHit>,
    isQueueVectorSearching: Boolean,
    visualSearchReady: Boolean,
    progressMap: Map<String, PlaybackProgress>,
    previewState: PreviewState,
    previewPlayer: Player?,
    listState: LazyListState,
    width: Dp,
    onQueryChange: (String) -> Unit,
    onSelectVideo: (VideoItem, Long?) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
    onStartPreview: (VideoItem) -> Unit,
    onStopPreview: () -> Unit,
    onBeginPreviewScrub: () -> Unit,
    onScrubPreview: (Long) -> Unit,
    onEndPreviewScrub: () -> Unit,
    onLocateActive: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .pointerInput(Unit) {
                var dragAccumulated = 0f
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragAccumulated > 90f) onClose()
                        dragAccumulated = 0f
                    },
                    onDragCancel = { dragAccumulated = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        if (dragAmount > 0f) dragAccumulated += dragAmount
                    },
                )
            },
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
        shadowElevation = 14.dp,
    ) {
        QueueSidebarContent(
            activeVideo = activeVideo,
            queueVideos = queueVideos,
            queueQuery = queueQuery,
            queueVisualHits = queueVisualHits,
            isQueueVectorSearching = isQueueVectorSearching,
            visualSearchReady = visualSearchReady,
            progressMap = progressMap,
            previewState = previewState,
            previewPlayer = previewPlayer,
            listState = listState,
            onQueryChange = onQueryChange,
            onSelectVideo = onSelectVideo,
            onEnsureThumbnail = onEnsureThumbnail,
            onStartPreview = onStartPreview,
            onStopPreview = onStopPreview,
            onBeginPreviewScrub = onBeginPreviewScrub,
            onScrubPreview = onScrubPreview,
            onEndPreviewScrub = onEndPreviewScrub,
            onLocateActive = onLocateActive,
            onClose = onClose,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QueueSidebarContent(
    activeVideo: VideoItem?,
    queueVideos: List<VideoItem>,
    queueQuery: String,
    queueVisualHits: Map<String, VisualSearchHit>,
    isQueueVectorSearching: Boolean,
    visualSearchReady: Boolean,
    progressMap: Map<String, PlaybackProgress>,
    previewState: PreviewState,
    previewPlayer: Player?,
    listState: LazyListState,
    onQueryChange: (String) -> Unit,
    onSelectVideo: (VideoItem, Long?) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
    onStartPreview: (VideoItem) -> Unit,
    onStopPreview: () -> Unit,
    onBeginPreviewScrub: () -> Unit,
    onScrubPreview: (Long) -> Unit,
    onEndPreviewScrub: () -> Unit,
    onLocateActive: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFiltered = queueQuery.isNotBlank()
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var refocusTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(refocusTick) {
        if (refocusTick > 0) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    val activeIsListed = remember(activeVideo?.id, queueVideos) {
        activeVideo != null && queueVideos.any { it.id == activeVideo.id }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && previewState.activeVideoId != null) {
            onStopPreview()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Up next",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (isFiltered) {
                        "${queueVideos.size} ${if (queueVideos.size == 1) "match" else "matches"}"
                    } else {
                        "${queueVideos.size} videos in queue"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (activeVideo != null) {
                    IconButton(onClick = onLocateActive) {
                        Icon(
                            Icons.Rounded.MyLocation,
                            contentDescription = "Locate now playing",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                FilledTonalIconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close queue")
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(46.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (queueQuery.isEmpty()) {
                        Text(
                            text = if (visualSearchReady) "Search queue or scenes…" else "Search queue…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = queueQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester),
                    )
                }
                if (isQueueVectorSearching) {
                    CircularWavyProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                if (queueQuery.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            onQueryChange("")
                            searchFocusRequester.requestFocus()
                            keyboardController?.show()
                            refocusTick++
                        },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear queue search",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 10.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
            if (activeVideo != null && !activeIsListed) {
                item(key = "pinned_now_playing") {
                    Surface(
                        onClick = onLocateActive,
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = "NOW PLAYING",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = activeVideo.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = VideoFormats.formatBytes(activeVideo.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                                )
                            }
                        }
                    }
                }
            }

            items(
                items = queueVideos,
                key = { it.id },
            ) { video ->
                val isActive = video.id == activeVideo?.id
                val isPreviewing = previewState.activeVideoId == video.id
                val visualHit = queueVisualHits[video.id]
                val jumpMs = visualHit?.takeIf { it.isVisualMatch && it.matchedTimestampMs > 0L }?.matchedTimestampMs
                QueueVideoRow(
                    video = video,
                    isActive = isActive,
                    progressFraction = progressMap[video.id]?.progressFraction() ?: 0f,
                    visualHit = visualHit,
                    isPreviewing = isPreviewing,
                    previewPlayer = if (isPreviewing) previewPlayer else null,
                    previewState = previewState,
                    onClick = { onSelectVideo(video, jumpMs) },
                    onEnsureThumbnail = { onEnsureThumbnail(video) },
                    onStartPreview = { onStartPreview(video) },
                    onStopPreview = onStopPreview,
                    onBeginPreviewScrub = onBeginPreviewScrub,
                    onScrubPreview = onScrubPreview,
                    onEndPreviewScrub = onEndPreviewScrub,
                )
            }

            if (queueVideos.isEmpty()) {
                item(key = "empty_queue") {
                    Text(
                        text = if (isFiltered) {
                            "Nothing in the queue matches \"${queueQuery.trim()}\"."
                        } else {
                            "The queue is empty."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 32.dp),
                    )
                }
            } else {
                item(key = "queue_footer") {
                    Text(
                        text = "HOLD ANY ROW TO PREVIEW",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            }

            ExpressiveLazyListScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(vertical = 6.dp, horizontal = 2.dp),
            )

            val queueScope = rememberCoroutineScope()
            val showQueueScrollTop by remember(listState) {
                derivedStateOf { listState.firstVisibleItemIndex >= 6 }
            }
            ExpressiveScrollToTopFab(
                visible = showQueueScrollTop,
                compact = true,
                onClick = {
                    queueScope.launch {
                        if (listState.firstVisibleItemIndex > 30) {
                            listState.scrollToItem(12)
                        }
                        listState.animateScrollToItem(0)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 14.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun QueueVideoRow(
    video: VideoItem,
    isActive: Boolean,
    progressFraction: Float,
    visualHit: VisualSearchHit?,
    isPreviewing: Boolean,
    previewPlayer: Player?,
    previewState: PreviewState,
    onClick: () -> Unit,
    onEnsureThumbnail: () -> Unit,
    onStartPreview: () -> Unit,
    onStopPreview: () -> Unit,
    onBeginPreviewScrub: () -> Unit,
    onScrubPreview: (Long) -> Unit,
    onEndPreviewScrub: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val showLiveVideo = isPreviewing && previewPlayer != null && !previewState.hasError
    val hue = remember(video.id) { VideoFormats.hueForId(video.id) }
    val gradient = remember(hue) {
        Brush.linearGradient(
            listOf(
                Color.hsl(hue, 0.36f, 0.22f),
                Color.hsl((hue + 48f) % 360f, 0.42f, 0.09f),
            ),
        )
    }

    LaunchedEffect(video.id, video.thumbnailPath) {
        if (video.thumbnailPath == null) onEnsureThumbnail()
    }

    val containerColor = when {
        isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        isPreviewing -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val border = when {
        isPreviewing -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        else -> null
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(video.id) {
                var hoverJob: Job? = null
                var entered = false
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                hoverJob?.cancel()
                                hoverJob = scope.launch {
                                    delay(180L)
                                    entered = true
                                    onStartPreview()
                                }
                            }
                            PointerEventType.Exit -> {
                                hoverJob?.cancel()
                                hoverJob = null
                                if (entered) {
                                    entered = false
                                    onStopPreview()
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            },
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = border,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isPreviewing) onStopPreview() else onStartPreview()
                    },
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(if (showLiveVideo) 112.dp else 84.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(gradient),
                ) {
                    val thumbModel = remember(video.thumbnailPath) {
                        val p = video.thumbnailPath ?: return@remember null
                        if (p.startsWith("http://") || p.startsWith("https://")) p else File(p)
                    }
                    if (thumbModel != null) {
                        AsyncImage(
                            model = thumbModel,
                            contentDescription = video.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (showLiveVideo) {
                        PlayerSurface(
                            player = previewPlayer,
                            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (progressFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color(0x88000000)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progressFraction)
                                    .height(3.dp)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isActive) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (video.durationMs > 0L) {
                            Text(
                                text = VideoFormats.formatDurationMs(video.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = VideoFormats.formatBytes(video.sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (visualHit != null) {
                        val pct = (visualHit.score * 100f).roundToInt().coerceIn(1, 99)
                        val badgeLabel = if (visualHit.isVisualMatch && visualHit.matchedTimestampMs >= 0L) {
                            "${VideoFormats.formatDurationMs(visualHit.matchedTimestampMs)} · $pct%"
                        } else {
                            "$pct% match"
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }

                if (isActive) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Now playing",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (showLiveVideo) {
                val durationMs = previewState.durationMs.coerceAtLeast(1L)
                Spacer(Modifier.height(6.dp))
                Slider(
                    value = previewState.positionMs.coerceIn(0L, durationMs).toFloat(),
                    onValueChange = { target ->
                        if (!previewState.isScrubbing) onBeginPreviewScrub()
                        onScrubPreview(target.toLong())
                    },
                    onValueChangeFinished = onEndPreviewScrub,
                    valueRange = 0f..durationMs.toFloat(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
            }
        }
    }
}

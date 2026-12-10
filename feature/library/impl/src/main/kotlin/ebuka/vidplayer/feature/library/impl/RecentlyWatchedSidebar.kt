package ebuka.vidplayer.feature.library.impl

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextAlign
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
import ebuka.vidplayer.core.player.PreviewState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private enum class RecentQueueTab(val label: String) {
    IN_PROGRESS("In progress"),
    ALL_RECENT("All recent"),
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecentlyWatchedSidebar(
    open: Boolean,
    continueWatching: List<VideoItem>,
    recentlyWatched: List<VideoItem>,
    progressMap: Map<String, PlaybackProgress>,
    previewState: PreviewState,
    previewPlayer: Player?,
    sidebarWidth: Dp,
    isCompactScreen: Boolean,
    onSelectVideo: (VideoItem) -> Unit,
    onInspectVideo: (VideoItem) -> Unit,
    onClearProgress: (String) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
    onStartPreview: (VideoItem) -> Unit,
    onStopPreview: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(onClick = onClose),
            )
        }

        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
                initialOffsetX = { it },
            ) + fadeIn(tween(160)),
            exit = slideOutHorizontally(
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                targetOffsetX = { it },
            ) + fadeOut(tween(170, easing = FastOutSlowInEasing)),
        ) {
            val panelModifier = if (isCompactScreen) {
                Modifier
                    .fillMaxHeight()
                    .widthIn(max = sidebarWidth)
                    .fillMaxWidth(0.90f)
            } else {
                Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(12.dp)
                    .width(sidebarWidth)
                    .fillMaxHeight()
            }

            Surface(
                modifier = panelModifier.pointerInput(Unit) {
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
                shape = if (isCompactScreen) {
                    RoundedCornerShape(topStart = 32.dp, bottomStart = 32.dp)
                } else {
                    RoundedCornerShape(30.dp)
                },
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 14.dp,
            ) {
                RecentlyWatchedSidebarContent(
                    continueWatching = continueWatching,
                    recentlyWatched = recentlyWatched,
                    progressMap = progressMap,
                    previewState = previewState,
                    previewPlayer = previewPlayer,
                    applySystemBarPadding = isCompactScreen,
                    onSelectVideo = { video ->
                        onStopPreview()
                        onClose()
                        onSelectVideo(video)
                    },
                    onInspectVideo = onInspectVideo,
                    onClearProgress = onClearProgress,
                    onEnsureThumbnail = onEnsureThumbnail,
                    onStartPreview = onStartPreview,
                    onStopPreview = onStopPreview,
                    onClose = {
                        onStopPreview()
                        onClose()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecentlyWatchedSidebarContent(
    continueWatching: List<VideoItem>,
    recentlyWatched: List<VideoItem>,
    progressMap: Map<String, PlaybackProgress>,
    previewState: PreviewState,
    previewPlayer: Player?,
    applySystemBarPadding: Boolean,
    onSelectVideo: (VideoItem) -> Unit,
    onInspectVideo: (VideoItem) -> Unit,
    onClearProgress: (String) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
    onStartPreview: (VideoItem) -> Unit,
    onStopPreview: () -> Unit,
    onClose: () -> Unit,
) {
    var activeTab by remember { mutableStateOf(RecentQueueTab.IN_PROGRESS) }
    var searchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val baseList = if (activeTab == RecentQueueTab.IN_PROGRESS) continueWatching else recentlyWatched
    val filteredVideos = remember(baseList, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) baseList
        else baseList.filter {
            it.title.contains(q, ignoreCase = true) || it.fileName.contains(q, ignoreCase = true)
        }
    }

    LaunchedEffect(activeTab, searchQuery) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && previewState.activeVideoId != null) {
            onStopPreview()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (applySystemBarPadding) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 14.dp, top = 18.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Recently watched",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${continueWatching.size} in progress · ${recentlyWatched.size} recent",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalIconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Close recently watched")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            val tabs = RecentQueueTab.entries
            tabs.forEachIndexed { idx, tab ->
                val shapes = if (idx == 0) {
                    ButtonGroupDefaults.connectedLeadingButtonShapes()
                } else {
                    ButtonGroupDefaults.connectedTrailingButtonShapes()
                }
                val count = if (tab == RecentQueueTab.IN_PROGRESS) continueWatching.size else recentlyWatched.size
                FilledTonalToggleButton(
                    checked = activeTab == tab,
                    onCheckedChange = { activeTab = tab },
                    shapes = shapes,
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("${tab.label} ($count)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .height(44.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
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
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search recently watched…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 18.dp, top = 10.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = filteredVideos,
                    key = { "recent_${activeTab.name}_${it.id}" },
                ) { video ->
                    val progress = progressMap[video.id]
                    val isPreviewing = previewState.activeVideoId == video.id
                    RecentQueueRow(
                        video = video,
                        progress = progress,
                        isPreviewing = isPreviewing,
                        previewPlayer = if (isPreviewing) previewPlayer else null,
                        previewState = previewState,
                        showMarkDone = activeTab == RecentQueueTab.IN_PROGRESS,
                        onClick = { onSelectVideo(video) },
                        onInspect = { onInspectVideo(video) },
                        onMarkDone = { onClearProgress(video.id) },
                        onEnsureThumbnail = { onEnsureThumbnail(video) },
                        onStartPreview = { onStartPreview(video) },
                        onStopPreview = onStopPreview,
                    )
                }

                if (filteredVideos.isEmpty()) {
                    item(key = "empty_recent") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(34.dp),
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "No recent videos match \"${searchQuery.trim()}\"."
                                } else if (activeTab == RecentQueueTab.IN_PROGRESS) {
                                    "You're all caught up — no videos in progress."
                                } else {
                                    "Videos you watch will appear here."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            ExpressiveLazyListScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(vertical = 6.dp, horizontal = 2.dp),
            )

            val showScrollTop by remember(listState) {
                derivedStateOf { listState.firstVisibleItemIndex >= 6 }
            }
            ExpressiveScrollToTopFab(
                visible = showScrollTop,
                compact = true,
                onClick = {
                    scope.launch {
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
private fun RecentQueueRow(
    video: VideoItem,
    progress: PlaybackProgress?,
    isPreviewing: Boolean,
    previewPlayer: Player?,
    previewState: PreviewState,
    showMarkDone: Boolean,
    onClick: () -> Unit,
    onInspect: () -> Unit,
    onMarkDone: () -> Unit,
    onEnsureThumbnail: () -> Unit,
    onStartPreview: () -> Unit,
    onStopPreview: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val showLiveVideo = isPreviewing && previewPlayer != null && !previewState.hasError
    val fraction = progress?.progressFraction() ?: 0f
    val remainingMs = if (progress != null && progress.durationMs > progress.positionMs) {
        progress.durationMs - progress.positionMs
    } else 0L

    val hue = remember(video.id) { VideoFormats.hueForId(video.id) }
    val gradient = remember(hue) {
        Brush.linearGradient(
            listOf(
                Color.hsl(hue, 0.28f, 0.20f),
                Color.hsl((hue + 42f) % 360f, 0.34f, 0.10f),
            ),
        )
    }

    LaunchedEffect(video.id, video.thumbnailPath) {
        if (video.thumbnailPath == null) onEnsureThumbnail()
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
                                    delay(220L)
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
        shape = RoundedCornerShape(18.dp),
        color = if (isPreviewing) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = if (isPreviewing) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isPreviewing) onStopPreview() else onStartPreview()
                    },
                )
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(if (showLiveVideo) 118.dp else 98.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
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
                } else {
                    if (video.durationMs > 0L) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xC809090B),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp),
                        ) {
                            Text(
                                text = VideoFormats.formatDurationMs(video.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                            )
                        }
                    }
                    if (fraction > 0.01f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color.Black.copy(alpha = 0.5f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                                    .height(3.dp)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val statusText = remember(remainingMs, fraction, video.lastViewedAtMs) {
                    when {
                        remainingMs > 0L && fraction > 0.01f ->
                            "${VideoFormats.formatDurationMs(remainingMs)} left · ${(fraction * 100).toInt()}%"
                        video.lastViewedAtMs > 0L ->
                            "Watched · ${VideoFormats.formatDate(video.lastViewedAtMs)}"
                        else ->
                            VideoFormats.formatBytes(video.sizeBytes)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (remainingMs > 0L) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (remainingMs > 0L) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showMarkDone) {
                    IconButton(
                        onClick = onMarkDone,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Mark finished",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onInspect,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Video options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

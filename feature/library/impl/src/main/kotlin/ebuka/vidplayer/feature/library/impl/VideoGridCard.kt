package ebuka.vidplayer.feature.library.impl

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.compose.AsyncImage
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VisualSearchHit
import ebuka.vidplayer.core.navigation.VidplayerTransitionKeys
import ebuka.vidplayer.core.navigation.VidplayerTransitionOrigins
import ebuka.vidplayer.core.navigation.vidplayerSharedBounds
import ebuka.vidplayer.core.player.PreviewState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun VideoGridCard(
    video: VideoItem,
    progressFraction: Float,
    isPreviewing: Boolean,
    previewPlayer: Player?,
    previewState: PreviewState,
    visualHit: VisualSearchHit? = null,
    onOpen: () -> Unit,
    onInspect: () -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    onRequestThumbnail: () -> Unit,
    onStartPreview: () -> Unit,
    onStopPreview: () -> Unit,
    onBeginPreviewScrub: () -> Unit,
    onScrubPreview: (Long) -> Unit,
    onEndPreviewScrub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestIsPreviewing by rememberUpdatedState(isPreviewing)
    val latestPreviewDuration by rememberUpdatedState(previewState.durationMs)
    val latestOnStartPreview by rememberUpdatedState(onStartPreview)
    val latestOnStopPreview by rememberUpdatedState(onStopPreview)
    val latestOnScrubPreview by rememberUpdatedState(onScrubPreview)
    val hue = remember(video.id) { VideoFormats.hueForId(video.id) }
    val posterGradient = remember(hue) {
        Brush.linearGradient(
            colors = listOf(
                Color.hsl(hue, 0.28f, 0.20f),
                Color.hsl((hue + 42f) % 360f, 0.34f, 0.10f),
            ),
        )
    }

    LaunchedEffect(video.id, video.thumbnailPath) {
        if (video.thumbnailPath == null) {
            onRequestThumbnail()
        }
    }

    val previewRingColor by animateColorAsState(
        targetValue = if (isPreviewing) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        label = "cardPreviewRing",
    )

    val posterShape = RoundedCornerShape(20.dp)
    val showLiveVideo = isPreviewing && previewPlayer != null && !previewState.hasError

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (isPreviewing) onStopPreview() else onStartPreview()
                },
            )
            .pointerInput(video.id) {
                var hoverJob: Job? = null
                var hoverActive = false
                var anchorX: Float? = null
                var scrubUnlocked = false
                var lastScrubMs = 0L
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                anchorX = event.changes.firstOrNull()?.position?.x
                                scrubUnlocked = false
                                hoverJob?.cancel()
                                hoverJob = scope.launch {
                                    delay(260L)
                                    hoverActive = true
                                    latestOnStartPreview()
                                }
                            }
                            PointerEventType.Move -> {
                                val change = event.changes.firstOrNull()
                                if (change != null && latestIsPreviewing && hoverActive) {
                                    if (!scrubUnlocked) {
                                        val startX = anchorX
                                        if (startX == null) {
                                            anchorX = change.position.x
                                        } else if (kotlin.math.abs(change.position.x - startX) >= 28f) {
                                            scrubUnlocked = true
                                        }
                                    }
                                    if (scrubUnlocked) {
                                        val dur = latestPreviewDuration
                                        val w = size.width.toFloat()
                                        if (dur > 0L && w > 0f) {
                                            val ratio = (change.position.x / w).coerceIn(0f, 1f)
                                            val target = (dur * ratio).toLong()
                                            if (kotlin.math.abs(target - lastScrubMs) > 450L) {
                                                lastScrubMs = target
                                                latestOnScrubPreview(target)
                                            }
                                        }
                                    }
                                }
                            }
                            PointerEventType.Exit -> {
                                hoverJob?.cancel()
                                hoverJob = null
                                anchorX = null
                                scrubUnlocked = false
                                if (hoverActive) {
                                    hoverActive = false
                                    latestOnStopPreview()
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
            .padding(bottom = 4.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .vidplayerSharedBounds(
                    key = VidplayerTransitionKeys.videoStage(video.id, VidplayerTransitionOrigins.GRID),
                    clipShape = posterShape,
                ),
            shape = posterShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = if (isPreviewing) BorderStroke(2.dp, previewRingColor) else null,
            tonalElevation = if (isPreviewing) 6.dp else 0.dp,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(posterGradient),
            ) {
                val thumbModel = remember(video.thumbnailPath) {
                    val path = video.thumbnailPath ?: return@remember null
                    if (path.startsWith("http://") || path.startsWith("https://")) path else File(path)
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
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.55f to Color.Transparent,
                                1.0f to Color(0xAD09090B),
                            ),
                        ),
                )

                if (!showLiveVideo && video.isFavorite) {
                    Surface(
                        onClick = onToggleFavorite,
                        shape = CircleShape,
                        color = Color(0xB80E0E12),
                        contentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Favorite",
                            modifier = Modifier
                                .padding(6.dp)
                                .size(14.dp),
                        )
                    }
                }

                if (video.durationMs > 0L) {
                    OverlayBadge(
                        text = VideoFormats.formatDurationMs(video.durationMs),
                        modifier = Modifier
                            .align(if (showLiveVideo) Alignment.TopEnd else Alignment.BottomEnd)
                            .padding(8.dp),
                    )
                }

                if (!showLiveVideo && visualHit != null) {
                    VisualMatchBadge(
                        hit = visualHit,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp),
                    )
                }

                if (showLiveVideo) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "PREVIEW",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                        Surface(
                            onClick = onStopPreview,
                            shape = CircleShape,
                            color = Color(0xC009090B),
                            contentColor = Color.White,
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Stop preview",
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(14.dp),
                            )
                        }
                    }

                    val durationMs = previewState.durationMs.coerceAtLeast(1L)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color(0xD009090B)),
                                ),
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Slider(
                            value = (previewState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { fraction ->
                                if (!previewState.isScrubbing) onBeginPreviewScrub()
                                onScrubPreview((fraction * durationMs).toLong())
                            },
                            onValueChangeFinished = onEndPreviewScrub,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp),
                        )
                    }
                } else if (progressFraction > 0.01f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .background(Color.Black.copy(alpha = 0.45f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                .height(3.5.dp)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 0.dp, top = 9.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaLine = remember(video.createdAtMs, video.sizeBytes, video.extension) {
                    listOfNotNull(
                        VideoFormats.formatDate(video.createdAtMs).takeIf { it.isNotEmpty() },
                        video.sizeBytes.takeIf { it > 0L }?.let(VideoFormats::formatBytes),
                        video.extension.takeIf { it.isNotBlank() }?.uppercase(),
                    ).joinToString(" · ")
                }
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun VisualMatchBadge(
    hit: VisualSearchHit,
    modifier: Modifier = Modifier,
) {
    val pct = (hit.score * 100f).toInt().coerceIn(1, 99)
    val label = if (hit.isVisualMatch && hit.matchedTimestampMs > 0L) {
        "${VideoFormats.formatDurationMs(hit.matchedTimestampMs)} · $pct%"
    } else {
        "$pct% match"
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.96f),
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            )
        }
    }
}

@Composable
private fun OverlayBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Color(0xC809090B),
        contentColor = Color(0xFFF5F4F8),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun VideoListRow(
    video: VideoItem,
    progressFraction: Float,
    detailed: Boolean,
    isCompactScreen: Boolean,
    isPreviewing: Boolean,
    previewPlayer: Player?,
    previewState: PreviewState,
    visualHit: VisualSearchHit? = null,
    onOpen: () -> Unit,
    onInspect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRequestThumbnail: () -> Unit,
    onStartPreview: () -> Unit,
    onStopPreview: () -> Unit,
    onBeginPreviewScrub: () -> Unit,
    onScrubPreview: (Long) -> Unit,
    onEndPreviewScrub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestIsPreviewing by rememberUpdatedState(isPreviewing)
    val latestPreviewDuration by rememberUpdatedState(previewState.durationMs)
    val latestOnStartPreview by rememberUpdatedState(onStartPreview)
    val latestOnStopPreview by rememberUpdatedState(onStopPreview)
    val latestOnScrubPreview by rememberUpdatedState(onScrubPreview)
    val hue = remember(video.id) { VideoFormats.hueForId(video.id) }
    val posterGradient = remember(hue) {
        Brush.linearGradient(
            colors = listOf(
                Color.hsl(hue, 0.28f, 0.20f),
                Color.hsl((hue + 42f) % 360f, 0.34f, 0.10f),
            ),
        )
    }

    LaunchedEffect(video.id, video.thumbnailPath) {
        if (video.thumbnailPath == null) {
            onRequestThumbnail()
        }
    }

    val previewRingColor by animateColorAsState(
        targetValue = if (isPreviewing) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        label = "listRowBorder",
    )

    val rowShape = RoundedCornerShape(if (detailed) 22.dp else 18.dp)
    val showLiveVideo = isPreviewing && previewPlayer != null && !previewState.hasError
    val thumbWidth = when {
        detailed && isCompactScreen -> 148.dp
        detailed -> 208.dp
        isCompactScreen -> 108.dp
        else -> 136.dp
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(video.id) {
                var hoverJob: Job? = null
                var hoverActive = false
                var anchorX: Float? = null
                var scrubUnlocked = false
                var lastScrubMs = 0L
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                anchorX = event.changes.firstOrNull()?.position?.x
                                scrubUnlocked = false
                                hoverJob?.cancel()
                                hoverJob = scope.launch {
                                    delay(260L)
                                    hoverActive = true
                                    latestOnStartPreview()
                                }
                            }
                            PointerEventType.Move -> {
                                val change = event.changes.firstOrNull()
                                if (change != null && latestIsPreviewing && hoverActive) {
                                    if (!scrubUnlocked) {
                                        val startX = anchorX
                                        if (startX == null) {
                                            anchorX = change.position.x
                                        } else if (kotlin.math.abs(change.position.x - startX) >= 28f) {
                                            scrubUnlocked = true
                                        }
                                    }
                                    if (scrubUnlocked) {
                                        val dur = latestPreviewDuration
                                        val w = size.width.toFloat()
                                        if (dur > 0L && w > 0f) {
                                            val ratio = (change.position.x / w).coerceIn(0f, 1f)
                                            val target = (dur * ratio).toLong()
                                            if (kotlin.math.abs(target - lastScrubMs) > 450L) {
                                                lastScrubMs = target
                                                latestOnScrubPreview(target)
                                            }
                                        }
                                    }
                                }
                            }
                            PointerEventType.Exit -> {
                                hoverJob?.cancel()
                                hoverJob = null
                                anchorX = null
                                scrubUnlocked = false
                                if (hoverActive) {
                                    hoverActive = false
                                    latestOnStopPreview()
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            },
        shape = rowShape,
        color = if (isPreviewing) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (isPreviewing) BorderStroke(1.5.dp, previewRingColor) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isPreviewing) onStopPreview() else onStartPreview()
                    },
                )
                .padding(if (detailed) 12.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val listThumbShape = RoundedCornerShape(if (detailed) 14.dp else 12.dp)
            Box(
                modifier = Modifier
                    .width(thumbWidth)
                    .aspectRatio(16f / 9f)
                    .vidplayerSharedBounds(
                        key = VidplayerTransitionKeys.videoStage(video.id, VidplayerTransitionOrigins.LIST),
                        clipShape = listThumbShape,
                    )
                    .clip(listThumbShape)
                    .background(posterGradient),
            ) {
                val thumbModel = remember(video.thumbnailPath) {
                    val path = video.thumbnailPath ?: return@remember null
                    if (path.startsWith("http://") || path.startsWith("https://")) path else File(path)
                }
                if (thumbModel != null) {
                    AsyncImage(
                        model = thumbModel,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (!showLiveVideo && visualHit != null) {
                    VisualMatchBadge(
                        hit = visualHit,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp),
                    )
                }
                if (showLiveVideo) {
                    PlayerSurface(
                        player = previewPlayer,
                        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (detailed) {
                        val durationMs = previewState.durationMs.coerceAtLeast(1L)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color(0xCC09090B)),
                                    ),
                                )
                                .padding(horizontal = 4.dp),
                        ) {
                            Slider(
                                value = (previewState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                                onValueChange = { fraction ->
                                    if (!previewState.isScrubbing) onBeginPreviewScrub()
                                    onScrubPreview((fraction * durationMs).toLong())
                                },
                                onValueChangeFinished = onEndPreviewScrub,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(22.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = onStopPreview,
                        shape = CircleShape,
                        color = Color(0xC009090B),
                        contentColor = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Stop preview",
                            modifier = Modifier
                                .padding(3.dp)
                                .size(12.dp),
                        )
                    }
                } else {
                    if (video.durationMs > 0L) {
                        OverlayBadge(
                            text = VideoFormats.formatDurationMs(video.durationMs),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(5.dp),
                        )
                    }
                    if (progressFraction > 0.01f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                    .height(3.dp)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (detailed) 6.dp else 4.dp),
            ) {
                Text(
                    text = video.title,
                    style = if (detailed) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (detailed) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val dateText = remember(video.createdAtMs) { VideoFormats.formatDate(video.createdAtMs) }
                val sizeText = remember(video.sizeBytes) {
                    if (video.sizeBytes > 0L) VideoFormats.formatBytes(video.sizeBytes) else ""
                }
                val extText = remember(video.extension) { video.extension.uppercase() }

                if (detailed) {
                    if (video.folderPath.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = video.folderPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (extText.isNotBlank()) {
                            DetailMetaChip(text = extText)
                        }
                        if (sizeText.isNotBlank()) {
                            DetailMetaChip(text = sizeText)
                        }
                        if (dateText.isNotBlank()) {
                            DetailMetaChip(text = dateText)
                        }
                        if (progressFraction > 0.01f) {
                            DetailMetaChip(
                                text = "${(progressFraction * 100).toInt()}% watched",
                                highlight = true,
                            )
                        }
                    }
                } else {
                    val subtitle = remember(dateText, sizeText, extText, progressFraction) {
                        listOfNotNull(
                            dateText.takeIf { it.isNotBlank() },
                            sizeText.takeIf { it.isNotBlank() },
                            extText.takeIf { it.isNotBlank() },
                            if (progressFraction > 0.01f) "${(progressFraction * 100).toInt()}%" else null,
                        ).joinToString(" · ")
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (detailed || video.isFavorite) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = if (video.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (video.isFavorite) "Remove favorite" else "Favorite",
                            tint = if (video.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onInspect,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Video options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailMetaChip(
    text: String,
    highlight: Boolean = false,
) {
    Surface(
        shape = CircleShape,
        color = if (highlight) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (highlight) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

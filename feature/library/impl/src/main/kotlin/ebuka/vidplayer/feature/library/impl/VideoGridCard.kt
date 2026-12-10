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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
    val hue = remember(video.id) { VideoFormats.hueForId(video.id) }
    val posterGradient = remember(hue) {
        Brush.linearGradient(
            colors = listOf(
                Color.hsl(hue, 0.36f, 0.22f),
                Color.hsl((hue + 48f) % 360f, 0.42f, 0.09f),
            ),
        )
    }

    LaunchedEffect(video.id, video.thumbnailPath) {
        if (video.thumbnailPath == null) {
            onRequestThumbnail()
        }
    }

    val borderColor by animateColorAsState(
        targetValue = if (isPreviewing) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
        },
        label = "cardBorder",
    )

    val cardShape = MaterialTheme.shapes.large
    val showLiveVideo = isPreviewing && previewPlayer != null && !previewState.hasError

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(video.id) {
                var hoverJob: Job? = null
                var hoverActive = false
                var lastHoverScrubWallMs = 0L
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                hoverJob?.cancel()
                                hoverJob = scope.launch {
                                    delay(180L)
                                    hoverActive = true
                                    onStartPreview()
                                }
                            }
                            PointerEventType.Move -> {
                                if (hoverActive && latestIsPreviewing) {
                                    val dur = latestPreviewDuration
                                    val now = System.currentTimeMillis()
                                    if (dur > 0L && now - lastHoverScrubWallMs >= 95L) {
                                        val posX = event.changes.firstOrNull()?.position?.x ?: continue
                                        val ratio = (posX / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        lastHoverScrubWallMs = now
                                        onScrubPreview((ratio * dur).toLong())
                                    }
                                }
                            }
                            PointerEventType.Exit -> {
                                hoverJob?.cancel()
                                hoverJob = null
                                if (hoverActive) {
                                    hoverActive = false
                                    onStopPreview()
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            },
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(if (isPreviewing) 1.5.dp else 1.dp, borderColor),
        tonalElevation = if (isPreviewing) 4.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isPreviewing) onStopPreview() else onStartPreview()
                    },
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(posterGradient),
            ) {
                Text(
                    text = video.extension.uppercase().ifBlank { "VID" },
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.align(Alignment.Center),
                )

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
                            .padding(4.dp),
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
                    PlayerSurface(
                        player = previewPlayer,
                        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (video.isFavorite && !showLiveVideo) {
                    Surface(
                        onClick = onToggleFavorite,
                        shape = CircleShape,
                        color = Color(0xB805080C),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Favorite",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(5.dp)
                                .size(14.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(if (showLiveVideo) Alignment.TopEnd else Alignment.BottomEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (video.durationMs > 0L) {
                        OverlayBadge(text = VideoFormats.formatDurationMs(video.durationMs))
                    }
                    if (video.sizeBytes > 0L) {
                        OverlayBadge(text = VideoFormats.formatBytes(video.sizeBytes))
                    }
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
                            color = Color(0xB8000000),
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
                                    listOf(Color.Transparent, Color(0xCC000000)),
                                ),
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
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
                                .height(26.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                            ),
                        )
                    }
                } else if (progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .background(Color(0x88000000)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .height(3.5.dp)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val dateText = remember(video.createdAtMs) { VideoFormats.formatDate(video.createdAtMs) }
                    if (dateText.isNotEmpty()) {
                        Text(
                            text = dateText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onInspect,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Video options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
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
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(11.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
private fun OverlayBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = Color(0xB805080C),
        contentColor = Color(0xFFE8EEF4),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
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
    val hue = remember(video.id) { VideoFormats.hueForId(video.id) }
    val posterGradient = remember(hue) {
        Brush.linearGradient(
            colors = listOf(
                Color.hsl(hue, 0.36f, 0.22f),
                Color.hsl((hue + 48f) % 360f, 0.42f, 0.09f),
            ),
        )
    }

    LaunchedEffect(video.id, video.thumbnailPath) {
        if (video.thumbnailPath == null) onRequestThumbnail()
    }

    val borderColor by animateColorAsState(
        targetValue = if (isPreviewing) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
        },
        label = "listRowBorder",
    )

    val thumbWidth = when {
        detailed && !isCompactScreen -> 200.dp
        detailed -> 144.dp
        !isCompactScreen -> 132.dp
        else -> 112.dp
    }
    val rowShape = if (detailed) MaterialTheme.shapes.large else MaterialTheme.shapes.medium
    val showLiveVideo = isPreviewing && previewPlayer != null && !previewState.hasError

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(video.id) {
                var hoverJob: Job? = null
                var hoverActive = false
                var lastHoverScrubWallMs = 0L
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                hoverJob?.cancel()
                                hoverJob = scope.launch {
                                    delay(180L)
                                    hoverActive = true
                                    onStartPreview()
                                }
                            }
                            PointerEventType.Move -> {
                                if (hoverActive && latestIsPreviewing) {
                                    val dur = latestPreviewDuration
                                    val now = System.currentTimeMillis()
                                    if (dur > 0L && now - lastHoverScrubWallMs >= 95L) {
                                        val posX = event.changes.firstOrNull()?.position?.x ?: continue
                                        val ratio = (posX / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        lastHoverScrubWallMs = now
                                        onScrubPreview((ratio * dur).toLong())
                                    }
                                }
                            }
                            PointerEventType.Exit -> {
                                hoverJob?.cancel()
                                hoverJob = null
                                if (hoverActive) {
                                    hoverActive = false
                                    onStopPreview()
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            },
        shape = rowShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(if (isPreviewing) 1.5.dp else 1.dp, borderColor),
        tonalElevation = if (isPreviewing) 4.dp else 1.dp,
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
                .padding(if (detailed) 12.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(thumbWidth)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(if (detailed) 12.dp else 9.dp))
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
                            .padding(4.dp),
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
                                        listOf(Color.Transparent, Color(0xCC000000)),
                                    ),
                                )
                                .padding(horizontal = 4.dp),
                        ) {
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
                                    .height(22.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                                ),
                            )
                        }
                    }
                } else {
                    if (video.durationMs > 0L) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(5.dp),
                        ) {
                            OverlayBadge(text = VideoFormats.formatDurationMs(video.durationMs))
                        }
                    }
                    if (progressFraction > 0f) {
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
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (detailed) 5.dp else 3.dp),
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
                    val folderLabel = video.folderPath
                    if (folderLabel.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = folderLabel,
                                style = MaterialTheme.typography.labelSmall,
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
                            DetailMetaPill(text = extText, highlighted = true)
                        }
                        if (sizeText.isNotBlank()) {
                            DetailMetaPill(text = sizeText)
                        }
                        if (dateText.isNotBlank()) {
                            Text(
                                text = dateText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val viewedText = remember(video.lastViewedAtMs) {
                        if (video.lastViewedAtMs > 0L) "Watched ${VideoFormats.formatDate(video.lastViewedAtMs)}" else ""
                    }
                    if (viewedText.isNotBlank() || progressFraction > 0f) {
                        val status = buildString {
                            if (progressFraction > 0f) append("${(progressFraction * 100).toInt()}% watched")
                            if (progressFraction > 0f && viewedText.isNotBlank()) append(" · ")
                            if (viewedText.isNotBlank()) append(viewedText)
                        }
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    val compactMeta = remember(sizeText, extText, dateText) {
                        listOf(extText, sizeText, dateText).filter { it.isNotBlank() }.joinToString(" · ")
                    }
                    if (compactMeta.isNotBlank()) {
                        Text(
                            text = compactMeta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (detailed || video.isFavorite) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (video.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (video.isFavorite) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onInspect,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Video options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailMetaPill(
    text: String,
    highlighted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

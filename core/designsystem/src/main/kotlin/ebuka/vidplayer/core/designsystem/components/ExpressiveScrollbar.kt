package ebuka.vidplayer.core.designsystem.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class ScrollMetrics(
    val canScroll: Boolean,
    val fraction: Float,
    val thumbRatio: Float,
    val totalItems: Int,
)

@Composable
fun ExpressiveLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val metrics by remember(listState) {
        derivedStateOf {
            val layout = listState.layoutInfo
            val total = layout.totalItemsCount
            val visible = layout.visibleItemsInfo
            if (total <= 0 || visible.isEmpty() || visible.size >= total && !listState.canScrollForward && !listState.canScrollBackward) {
                ScrollMetrics(false, 0f, 1f, total)
            } else {
                val first = visible.first()
                val avgItemHeight = visible.sumOf { it.size }.toFloat() / visible.size.coerceAtLeast(1)
                val firstProgress = if (avgItemHeight > 0f) {
                    first.index + (-first.offset / avgItemHeight).coerceIn(0f, 1f)
                } else {
                    first.index.toFloat()
                }
                val scrollableItems = (total - visible.size).coerceAtLeast(1).toFloat()
                val fraction = (firstProgress / scrollableItems).coerceIn(0f, 1f)
                val ratio = (visible.size.toFloat() / total.toFloat()).coerceIn(0.06f, 0.55f)
                ScrollMetrics(true, fraction, ratio, total)
            }
        }
    }

    val scope = rememberCoroutineScope()
    ExpressiveScrollbarTrack(
        metrics = metrics,
        isScrolling = listState.isScrollInProgress,
        onScrubToFraction = { frac ->
            val target = (frac * (metrics.totalItems - 1).coerceAtLeast(0)).roundToInt()
            scope.launch { listState.scrollToItem(target) }
        },
        modifier = modifier,
    )
}

@Composable
fun ExpressiveLazyGridScrollbar(
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val metrics by remember(gridState) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            val total = layout.totalItemsCount
            val visible = layout.visibleItemsInfo
            if (total <= 0 || visible.isEmpty() || (!gridState.canScrollForward && !gridState.canScrollBackward)) {
                ScrollMetrics(false, 0f, 1f, total)
            } else {
                val first = visible.first()
                val avgRowHeight = visible.maxOf { it.size.height }.coerceAtLeast(1).toFloat()
                val rowFraction = (-first.offset.y / avgRowHeight).coerceIn(0f, 1f)
                val spanApprox = visible.count { it.offset.y == first.offset.y }.coerceAtLeast(1)
                val currentPos = first.index + rowFraction * spanApprox
                val scrollable = (total - visible.size).coerceAtLeast(1).toFloat()
                val fraction = (currentPos / scrollable).coerceIn(0f, 1f)
                val ratio = (visible.size.toFloat() / total.toFloat()).coerceIn(0.06f, 0.55f)
                ScrollMetrics(true, fraction, ratio, total)
            }
        }
    }

    val scope = rememberCoroutineScope()
    ExpressiveScrollbarTrack(
        metrics = metrics,
        isScrolling = gridState.isScrollInProgress,
        onScrubToFraction = { frac ->
            val target = (frac * (metrics.totalItems - 1).coerceAtLeast(0)).roundToInt()
            scope.launch { gridState.scrollToItem(target) }
        },
        modifier = modifier,
    )
}

@Composable
private fun ExpressiveScrollbarTrack(
    metrics: ScrollMetrics,
    isScrolling: Boolean,
    onScrubToFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!metrics.canScroll) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var recentlyActive by remember { mutableStateOf(false) }
    var trackHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(isScrolling, isDragging) {
        if (isScrolling || isDragging) {
            recentlyActive = true
        } else {
            delay(1_200L)
            recentlyActive = false
        }
    }

    val isActive = isScrolling || isDragging || recentlyActive
    val alpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0.36f,
        animationSpec = tween(durationMillis = if (isActive) 120 else 420),
        label = "scrollbarAlpha",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 9.dp else if (isActive) 6.dp else 4.dp,
        animationSpec = tween(durationMillis = 150),
        label = "scrollbarWidth",
    )

    val density = LocalDensity.current
    val minThumbPx = with(density) { 44.dp.toPx() }
    val activeFraction = if (isDragging) dragFraction else metrics.fraction

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(28.dp)
            .padding(vertical = 8.dp)
            .onSizeChanged { trackHeightPx = it.height }
            .pointerInput(metrics.totalItems, trackHeightPx) {
                if (trackHeightPx <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isDragging = true
                    val thumbH = (trackHeightPx * metrics.thumbRatio).coerceAtLeast(minThumbPx).coerceAtMost(trackHeightPx.toFloat())
                    val usable = (trackHeightPx - thumbH).coerceAtLeast(1f)

                    fun updateFromY(y: Float) {
                        val frac = ((y - thumbH * 0.5f) / usable).coerceIn(0f, 1f)
                        dragFraction = frac
                        onScrubToFraction(frac)
                    }

                    updateFromY(down.position.y)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        updateFromY(change.position.y)
                    }
                    isDragging = false
                }
            },
        contentAlignment = Alignment.TopEnd,
    ) {
        if (trackHeightPx > 0) {
            val thumbHeightPx = (trackHeightPx * metrics.thumbRatio)
                .coerceAtLeast(minThumbPx)
                .coerceAtMost(trackHeightPx.toFloat())
            val maxOffsetPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
            val offsetY = (activeFraction * maxOffsetPx).roundToInt()
            val thumbHeightDp = with(density) { thumbHeightPx.toDp() }

            if (isDragging) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 5.dp)
                        .fillMaxHeight()
                        .width(3.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
                )
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(x = 0, y = offsetY) }
                    .padding(end = 4.dp)
                    .width(thumbWidth)
                    .height(thumbHeightDp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(
                        if (isDragging || isScrolling) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.White.copy(alpha = 0.55f)
                        },
                    ),
            )
        }
    }
}

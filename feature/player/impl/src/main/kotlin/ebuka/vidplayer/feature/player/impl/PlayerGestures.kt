package ebuka.vidplayer.feature.player.impl

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs
import kotlin.math.hypot

sealed interface GestureHudState {
    data object None : GestureHudState
    data class Scrub(val targetMs: Long, val deltaMs: Long) : GestureHudState
    data class Brightness(val fraction: Float) : GestureHudState
    data class Volume(val fraction: Float) : GestureHudState
    data class TapAction(val label: String, val isSeekForward: Boolean? = null) : GestureHudState
}

private enum class DragMode {
    NONE,
    HORIZONTAL_SCRUB,
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME,
    LONG_PRESS_SPEED,
    PINCH_ZOOM,
    ZOOM_PAN,
}

fun Modifier.playerGestureSurface(
    enabled: Boolean,
    durationMsProvider: () -> Long,
    currentPositionProvider: () -> Long,
    isPlayingProvider: () -> Boolean,
    brightnessProvider: () -> Float,
    volumeProvider: () -> Float,
    isZoomedProvider: () -> Boolean = { false },
    onSingleTap: () -> Unit,
    onDoubleTapLeft: () -> Unit,
    onDoubleTapCenter: () -> Unit,
    onDoubleTapRight: () -> Unit,
    onScrubStart: () -> Unit,
    onScrubUpdate: (targetMs: Long, deltaMs: Long) -> Unit,
    onScrubEnd: (wasPlaying: Boolean) -> Unit,
    onBrightnessChange: (fraction: Float) -> Unit,
    onVolumeChange: (fraction: Float) -> Unit,
    onVerticalDragEnd: () -> Unit,
    onLongPressSpeedStart: () -> Unit = {},
    onLongPressSpeedEnd: () -> Unit = {},
    onZoomPan: (zoomDelta: Float, panX: Float, panY: Float) -> Unit = { _, _, _ -> },
): Modifier = pointerInput(enabled) {
    if (!enabled) return@pointerInput

    val slop = viewConfiguration.touchSlop
    val doubleTapTimeoutMs = 280L
    val longPressHoldMs = 420L
    var lastTapTimeMs = 0L
    var lastTapX = 0f

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val startX = down.position.x
        val startY = down.position.y
        val downTimeMs = System.currentTimeMillis()
        val width = size.width.toFloat().coerceAtLeast(1f)
        val height = size.height.toFloat().coerceAtLeast(1f)

        var mode = DragMode.NONE
        var totalDx = 0f
        var totalDy = 0f
        var startPositionMs = 0L
        var wasPlayingBeforeScrub = false
        var startBrightness = 0.5f
        var startVolume = 0.5f

        while (true) {
            val event = if (mode == DragMode.NONE) {
                val remainingMs = (longPressHoldMs - (System.currentTimeMillis() - downTimeMs)).coerceAtLeast(1L)
                withTimeoutOrNull(remainingMs) { awaitPointerEvent() }
            } else {
                awaitPointerEvent()
            }

            if (event == null) {
                if (mode == DragMode.NONE && hypot(totalDx, totalDy) <= slop) {
                    mode = DragMode.LONG_PRESS_SPEED
                    onLongPressSpeedStart()
                }
                continue
            }

            val pressedChanges = event.changes.filter { it.pressed }

            if (pressedChanges.size >= 2) {
                if (mode == DragMode.LONG_PRESS_SPEED) {
                    onLongPressSpeedEnd()
                } else if (mode == DragMode.HORIZONTAL_SCRUB) {
                    onScrubEnd(wasPlayingBeforeScrub)
                } else if (mode == DragMode.LEFT_BRIGHTNESS || mode == DragMode.RIGHT_VOLUME) {
                    onVerticalDragEnd()
                }
                mode = DragMode.PINCH_ZOOM
                val zoomDelta = event.calculateZoom()
                val panDelta = event.calculatePan()
                if (zoomDelta != 1f || panDelta != Offset.Zero) {
                    onZoomPan(zoomDelta, panDelta.x, panDelta.y)
                }
                event.changes.forEach { it.consume() }
                continue
            }

            if (mode == DragMode.PINCH_ZOOM) {
                event.changes.forEach { it.consume() }
                if (pressedChanges.isEmpty()) break
                continue
            }

            val change = event.changes.firstOrNull { it.id == down.id } ?: run {
                if (mode == DragMode.LONG_PRESS_SPEED) onLongPressSpeedEnd()
                break
            }

            if (!change.pressed) {
                when (mode) {
                    DragMode.HORIZONTAL_SCRUB -> onScrubEnd(wasPlayingBeforeScrub)
                    DragMode.LEFT_BRIGHTNESS, DragMode.RIGHT_VOLUME -> onVerticalDragEnd()
                    DragMode.LONG_PRESS_SPEED -> onLongPressSpeedEnd()
                    DragMode.ZOOM_PAN, DragMode.PINCH_ZOOM -> Unit
                    DragMode.NONE -> {
                        val moved = hypot(totalDx, totalDy)
                        val elapsed = System.currentTimeMillis() - downTimeMs
                        if (moved <= slop && elapsed <= longPressHoldMs) {
                            val now = System.currentTimeMillis()
                            val isDoubleTap = (now - lastTapTimeMs) <= doubleTapTimeoutMs &&
                                abs(startX - lastTapX) <= width * 0.25f

                            if (isDoubleTap) {
                                lastTapTimeMs = 0L
                                val ratioX = startX / width
                                when {
                                    ratioX < 1f / 3f -> onDoubleTapLeft()
                                    ratioX > 2f / 3f -> onDoubleTapRight()
                                    else -> onDoubleTapCenter()
                                }
                            } else {
                                lastTapTimeMs = now
                                lastTapX = startX
                                onSingleTap()
                            }
                        }
                    }
                }
                break
            }

            if (mode == DragMode.LONG_PRESS_SPEED) {
                change.consume()
                continue
            }

            val delta = change.positionChange()
            totalDx += delta.x
            totalDy += delta.y

            if (mode == DragMode.NONE && (abs(totalDx) > slop || abs(totalDy) > slop)) {
                if (isZoomedProvider()) {
                    mode = DragMode.ZOOM_PAN
                } else if (abs(totalDx) >= abs(totalDy)) {
                    val duration = durationMsProvider()
                    if (duration > 0L) {
                        mode = DragMode.HORIZONTAL_SCRUB
                        startPositionMs = currentPositionProvider()
                        wasPlayingBeforeScrub = isPlayingProvider()
                        onScrubStart()
                    }
                } else if (startX < width * 0.5f) {
                    mode = DragMode.LEFT_BRIGHTNESS
                    startBrightness = brightnessProvider()
                } else {
                    mode = DragMode.RIGHT_VOLUME
                    startVolume = volumeProvider()
                }
            }

            when (mode) {
                DragMode.HORIZONTAL_SCRUB -> {
                    change.consume()
                    val duration = durationMsProvider()
                    if (duration > 0L) {
                        val scrubSpan = minOf(duration, 180_000L).coerceAtLeast(30_000L)
                        val deltaMs = ((totalDx / width) * scrubSpan).toLong()
                        val target = (startPositionMs + deltaMs).coerceIn(0L, duration)
                        onScrubUpdate(target, target - startPositionMs)
                    }
                }
                DragMode.LEFT_BRIGHTNESS -> {
                    change.consume()
                    val deltaFraction = -totalDy / (height * 0.65f)
                    onBrightnessChange((startBrightness + deltaFraction).coerceIn(0.02f, 1f))
                }
                DragMode.RIGHT_VOLUME -> {
                    change.consume()
                    val deltaFraction = -totalDy / (height * 0.65f)
                    onVolumeChange((startVolume + deltaFraction).coerceIn(0f, 1f))
                }
                DragMode.ZOOM_PAN -> {
                    change.consume()
                    onZoomPan(1f, delta.x, delta.y)
                }
                DragMode.NONE, DragMode.LONG_PRESS_SPEED, DragMode.PINCH_ZOOM -> Unit
            }
        }
    }
}

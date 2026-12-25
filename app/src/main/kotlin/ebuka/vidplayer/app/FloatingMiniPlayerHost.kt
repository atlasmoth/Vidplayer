package ebuka.vidplayer.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.compose.ContentFrame
import ebuka.vidplayer.core.designsystem.adaptive.FormFactor
import ebuka.vidplayer.core.designsystem.adaptive.rememberAdaptiveMetrics
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.navigation.VidplayerTransitionKeys
import ebuka.vidplayer.core.navigation.VidplayerTransitionOrigins
import ebuka.vidplayer.core.navigation.vidplayerSharedBounds
import ebuka.vidplayer.core.player.MiniPlayerCoordinator
import kotlin.math.roundToInt

@Composable
fun FloatingMiniPlayerHost(
    coordinator: MiniPlayerCoordinator,
    visible: Boolean,
    onExpand: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by coordinator.state.collectAsStateWithLifecycle()
    val video = state.video
    val player = coordinator.player
    val showHost = visible && video != null && player != null

    val metrics = rememberAdaptiveMetrics()
    val cardWidth = if (metrics.formFactor == FormFactor.EXPANDED) 300.dp else 232.dp
    var offsetX by remember(video?.id) { mutableFloatStateOf(0f) }
    var offsetY by remember(video?.id) { mutableFloatStateOf(0f) }

    AnimatedVisibility(
        visible = showHost,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(180)),
        modifier = modifier.fillMaxSize(),
    ) {
        val activeVideo = video ?: return@AnimatedVisibility
        val activePlayer = player ?: return@AnimatedVisibility
        val miniStageKey = VidplayerTransitionKeys.videoStage(
            videoId = activeVideo.id,
            origin = VidplayerTransitionOrigins.MINIPLAYER,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(16.dp),
            contentAlignment = Alignment.BottomEnd,
        ) {
            Surface(
                modifier = Modifier
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                    .width(cardWidth)
                    .pointerInput(activeVideo.id) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(-1200f, 40f)
                            offsetY = (offsetY + dragAmount.y).coerceIn(-1200f, 40f)
                        }
                    },
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF0A1016),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                shadowElevation = 14.dp,
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .vidplayerSharedBounds(
                                key = miniStageKey,
                                clipShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                                animatedVisibilityScope = this@AnimatedVisibility,
                            )
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                            .clickable { onExpand(activeVideo) },
                    ) {
                        ContentFrame(
                            player = activePlayer,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x80000000), Color.Transparent, Color(0x99000000)),
                                ),
                            ),
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Surface(
                            onClick = { onExpand(activeVideo) },
                            shape = CircleShape,
                            color = Color(0xAA000000),
                            contentColor = Color.White,
                        ) {
                            Icon(
                                Icons.Rounded.OpenInFull,
                                contentDescription = "Expand player",
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(16.dp),
                            )
                        }
                        Surface(
                            onClick = coordinator::close,
                            shape = CircleShape,
                            color = Color(0xAA000000),
                            contentColor = Color.White,
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close mini player",
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(16.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = activeVideo.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = coordinator::togglePlayPause,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        }
    }
}

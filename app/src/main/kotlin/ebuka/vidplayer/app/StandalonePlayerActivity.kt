package ebuka.vidplayer.app

import android.app.PictureInPictureParams
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.designsystem.theme.VidplayerTheme
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.VideoFormats
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

@OptIn(UnstableApi::class)
class StandalonePlayerActivity : ComponentActivity() {

    private val libraryRepository: LibraryRepository by inject()
    private val preferencesRepository: PreferencesRepository by inject()

    private var player: ExoPlayer? = null
    private var videoId: String = ""
    private var videoUri: String = ""
    private var videoTitle: String = ""

    private val isPlayingState = mutableStateOf(false)
    private val positionMsState = mutableLongStateOf(0L)
    private val durationMsState = mutableLongStateOf(0L)
    private val aspectRatioState = mutableFloatStateOf(16f / 9f)
    private val isMutedState = mutableStateOf(false)
    private val speedState = mutableFloatStateOf(1f)
    private val inPipState = mutableStateOf(false)

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            isPlayingState.value = isPlaying
        }

        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                aspectRatioState.floatValue = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        videoId = intent.getStringExtra("video_id").orEmpty()
        videoUri = intent.getStringExtra("video_uri").orEmpty()
        videoTitle = intent.getStringExtra("video_title").orEmpty().ifBlank { "Vidplayer Window" }

        if (videoUri.isBlank()) {
            finish()
            return
        }

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttrs, false)
            .build()
        exo.addListener(playerListener)
        player = exo

        lifecycleScope.launch {
            val prefs = preferencesRepository.preferences.first()
            isMutedState.value = prefs.muted
            exo.volume = if (prefs.muted) 0f else prefs.volume.coerceIn(0f, 1f)

            val savedProgress = if (videoId.isNotBlank()) libraryRepository.getProgress(videoId) else null
            val startMs = savedProgress?.takeIf { it.shouldResume() }?.positionMs ?: 0L
            exo.setMediaItem(MediaItem.fromUri(Uri.parse(videoUri)), startMs)
            exo.prepare()
            exo.playWhenReady = true
            if (videoId.isNotBlank()) {
                libraryRepository.markVideoViewed(videoId)
            }
        }

        addOnPictureInPictureModeChangedListener { info ->
            inPipState.value = info.isInPictureInPictureMode
        }

        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = PlayerPreferences(),
            )
            VidplayerTheme(dynamicColor = prefs.dynamicColor) {
                StandalonePlayerContent(
                    player = exo,
                    title = videoTitle,
                    isPlaying = isPlayingState.value,
                    positionMs = positionMsState.longValue,
                    durationMs = durationMsState.longValue,
                    aspectRatio = aspectRatioState.floatValue,
                    isMuted = isMutedState.value,
                    speed = speedState.floatValue,
                    inPip = inPipState.value,
                    onPollPosition = {
                        positionMsState.longValue = exo.currentPosition.coerceAtLeast(0L)
                        val dur = exo.duration
                        if (dur > 0L) durationMsState.longValue = dur
                    },
                    onTogglePlayPause = {
                        if (exo.isPlaying) exo.pause() else exo.play()
                    },
                    onSeekTo = { target ->
                        exo.seekTo(target.coerceAtLeast(0L))
                        positionMsState.longValue = target.coerceAtLeast(0L)
                    },
                    onSeekBy = { delta ->
                        val dur = exo.duration.coerceAtLeast(0L)
                        val next = (exo.currentPosition + delta).coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
                        exo.seekTo(next)
                        positionMsState.longValue = next
                    },
                    onToggleMute = {
                        val next = !isMutedState.value
                        isMutedState.value = next
                        exo.volume = if (next) 0f else prefs.volume.coerceIn(0.05f, 1f)
                    },
                    onCycleSpeed = {
                        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
                        val nextIdx = (speeds.indexOfFirst { kotlin.math.abs(it - speedState.floatValue) < 0.05f } + 1) % speeds.size
                        val nextSpeed = speeds[nextIdx]
                        speedState.floatValue = nextSpeed
                        exo.setPlaybackSpeed(nextSpeed)
                    },
                    onEnterPip = { enterStandalonePip() },
                    onClose = { finish() },
                )
            }
        }
    }

    private fun enterStandalonePip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val ratio = aspectRatioState.floatValue.coerceIn(0.45f, 2.35f)
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
            .build()
        runCatching { enterPictureInPictureMode(params) }
    }

    private fun persistProgress() {
        val exo = player ?: return
        if (videoId.isBlank()) return
        val pos = exo.currentPosition.coerceAtLeast(0L)
        val dur = exo.duration.coerceAtLeast(0L)
        if (dur > 0L && pos > 0L) {
            lifecycleScope.launch {
                libraryRepository.saveProgress(videoId, pos, dur)
            }
        }
    }

    override fun onPause() {
        persistProgress()
        super.onPause()
    }

    override fun onStop() {
        persistProgress()
        if (!isInPictureInPictureMode) {
            player?.pause()
        }
        super.onStop()
    }

    override fun onDestroy() {
        player?.removeListener(playerListener)
        player?.release()
        player = null
        super.onDestroy()
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun StandalonePlayerContent(
    player: ExoPlayer,
    title: String,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    aspectRatio: Float,
    isMuted: Boolean,
    speed: Float,
    inPip: Boolean,
    onPollPosition: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onCycleSpeed: () -> Unit,
    onEnterPip: () -> Unit,
    onClose: () -> Unit,
) {
    var showControls by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        while (true) {
            onPollPosition()
            delay(250L)
        }
    }

    LaunchedEffect(showControls, isPlaying, isScrubbing) {
        if (showControls && isPlaying && !isScrubbing) {
            delay(3_200L)
            showControls = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                showControls = !showControls
            },
        contentAlignment = Alignment.Center,
    ) {
        PlayerSurface(
            player = player,
            surfaceType = SURFACE_TYPE_SURFACE_VIEW,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio.coerceIn(0.4f, 3.0f)),
        )

        AnimatedVisibility(
            visible = showControls && !inPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    androidx.compose.ui.graphics.Color(0xCC06090D),
                                    androidx.compose.ui.graphics.Color.Transparent,
                                ),
                            ),
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close window",
                            tint = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = androidx.compose.ui.graphics.Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = onCycleSpeed,
                        shape = CircleShape,
                        color = androidx.compose.ui.graphics.Color(0x99121820),
                    ) {
                        Text(
                            text = if (speed == 1f) "1x" else "${speed}x",
                            style = MaterialTheme.typography.labelMedium,
                            color = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    IconButton(onClick = onToggleMute) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            tint = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                    IconButton(onClick = onEnterPip) {
                        Icon(
                            Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Picture in picture",
                            tint = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    androidx.compose.ui.graphics.Color.Transparent,
                                    androidx.compose.ui.graphics.Color(0xD806090D),
                                ),
                            ),
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val effectiveDur = durationMs.coerceAtLeast(1L)
                    val shownPos = if (isScrubbing) scrubMs else positionMs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = VideoFormats.formatDurationMs(shownPos),
                            style = MaterialTheme.typography.labelMedium,
                            color = androidx.compose.ui.graphics.Color.White,
                        )
                        Slider(
                            value = shownPos.coerceIn(0L, effectiveDur).toFloat(),
                            onValueChange = {
                                isScrubbing = true
                                scrubMs = it.toLong()
                            },
                            onValueChangeFinished = {
                                onSeekTo(scrubMs)
                                isScrubbing = false
                            },
                            valueRange = 0f..effectiveDur.toFloat(),
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.25f),
                            ),
                        )
                        Text(
                            text = VideoFormats.formatDurationMs(durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { onSeekBy(-5_000L) }) {
                            Icon(
                                Icons.Rounded.FastRewind,
                                contentDescription = "Rewind 5 seconds",
                                tint = androidx.compose.ui.graphics.Color.White,
                            )
                        }
                        FilledIconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        IconButton(onClick = { onSeekBy(5_000L) }) {
                            Icon(
                                Icons.Rounded.FastForward,
                                contentDescription = "Forward 5 seconds",
                                tint = androidx.compose.ui.graphics.Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

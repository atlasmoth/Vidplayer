package ebuka.vidplayer.core.player

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class PipCommand {
    TOGGLE_PLAY_PAUSE,
    SEEK_BACK,
    SEEK_FORWARD,
}

data class PipPlaybackState(
    val isPlayerActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isCasting: Boolean = false,
    val isClosing: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val seekStepSeconds: Int = 5,
    val title: String? = null,
    val sourceRectHint: Rect? = null,
) {
    val canAutoEnter: Boolean
        get() = isPlayerActive && isPlaying && !isCasting && !isClosing
}

class PipController(private val context: Context) {

    private val _commands = MutableSharedFlow<PipCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<PipCommand> = _commands.asSharedFlow()

    private val _isInPipMode = MutableStateFlow(false)
    val isInPipMode: StateFlow<Boolean> = _isInPipMode.asStateFlow()

    private var state = PipPlaybackState()
    private var receiverRegistered = false

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val command = when (intent?.action) {
                ACTION_PIP_TOGGLE -> PipCommand.TOGGLE_PLAY_PAUSE
                ACTION_PIP_REWIND -> PipCommand.SEEK_BACK
                ACTION_PIP_FORWARD -> PipCommand.SEEK_FORWARD
                else -> null
            }
            if (command != null) {
                _commands.tryEmit(command)
            }
        }
    }

    init {
        registerReceiver()
    }

    fun isSupported(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    fun setInPipMode(inPip: Boolean) {
        _isInPipMode.value = inPip
    }

    fun shouldAutoEnter(): Boolean = state.canAutoEnter

    fun updatePlayback(
        activity: Activity?,
        isPlayerActive: Boolean,
        isPlaying: Boolean,
        isCasting: Boolean,
        isClosing: Boolean,
        videoWidth: Int,
        videoHeight: Int,
        seekStepSeconds: Int,
        title: String?,
        sourceRectHint: Rect? = state.sourceRectHint,
    ) {
        val next = PipPlaybackState(
            isPlayerActive = isPlayerActive,
            isPlaying = isPlaying,
            isCasting = isCasting,
            isClosing = isClosing,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            seekStepSeconds = seekStepSeconds.coerceAtLeast(1),
            title = title,
            sourceRectHint = sourceRectHint,
        )
        if (next == state) return
        state = next
        if (activity != null) {
            applyParams(activity)
        }
    }

    fun updateSourceRect(activity: Activity?, rect: Rect?) {
        if (rect == state.sourceRectHint) return
        state = state.copy(sourceRectHint = rect)
        if (activity != null && state.isPlayerActive) {
            applyParams(activity)
        }
    }

    fun reset(activity: Activity?) {
        state = PipPlaybackState()
        if (activity != null) {
            applyParams(activity)
        }
    }

    fun applyParams(activity: Activity) {
        if (!isSupported() || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (activity.isFinishing || activity.isDestroyed) return
        try {
            activity.setPictureInPictureParams(buildParams())
        } catch (_: Exception) {
        }
    }

    fun enterPip(activity: Activity): Boolean {
        if (!isSupported() || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (activity.isFinishing || activity.isDestroyed || activity.isInPictureInPictureMode) return false
        return try {
            activity.enterPictureInPictureMode(buildParams())
        } catch (_: Exception) {
            false
        }
    }

    private fun buildParams(): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(clampedAspectRatio(state.videoWidth, state.videoHeight))
            .setActions(buildActions())

        state.sourceRectHint?.takeIf { !it.isEmpty }?.let { rect ->
            builder.setSourceRectHint(rect)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(state.canAutoEnter)
            builder.setSeamlessResizeEnabled(true)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            state.title?.takeIf { it.isNotBlank() }?.let { builder.setTitle(it) }
            builder.setSubtitle("Vidplayer")
        }

        return builder.build()
    }

    private fun buildActions(): List<RemoteAction> {
        val step = state.seekStepSeconds
        val rewindAction = RemoteAction(
            Icon.createWithResource(context, R.drawable.ic_pip_replay),
            "Rewind ${step}s",
            "Rewind $step seconds",
            actionPendingIntent(ACTION_PIP_REWIND, REQ_PIP_REWIND),
        )

        val playPauseAction = if (state.isPlaying) {
            RemoteAction(
                Icon.createWithResource(context, R.drawable.ic_pip_pause),
                "Pause",
                "Pause playback",
                actionPendingIntent(ACTION_PIP_TOGGLE, REQ_PIP_TOGGLE),
            )
        } else {
            RemoteAction(
                Icon.createWithResource(context, R.drawable.ic_pip_play),
                "Play",
                "Resume playback",
                actionPendingIntent(ACTION_PIP_TOGGLE, REQ_PIP_TOGGLE),
            )
        }

        val forwardAction = RemoteAction(
            Icon.createWithResource(context, R.drawable.ic_pip_forward),
            "Forward ${step}s",
            "Forward $step seconds",
            actionPendingIntent(ACTION_PIP_FORWARD, REQ_PIP_FORWARD),
        )

        return listOf(rewindAction, playPauseAction, forwardAction)
    }

    private fun clampedAspectRatio(width: Int, height: Int): Rational {
        if (width <= 0 || height <= 0) return Rational(16, 9)
        val raw = width.toFloat() / height.toFloat()
        // Android strictly requires PiP aspect ratio within [0.418410, 2.390000]
        val clamped = raw.coerceIn(0.45f, 2.35f)
        val scaledW = (clamped * 1000f).roundToInt().coerceAtLeast(450)
        return Rational(scaledW, 1000)
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_TOGGLE)
            addAction(ACTION_PIP_REWIND)
            addAction(ACTION_PIP_FORWARD)
        }
        ContextCompat.registerReceiver(
            context,
            actionReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(action).setPackage(context.packageName)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val ACTION_PIP_TOGGLE = "ebuka.vidplayer.action.PIP_TOGGLE"
        private const val ACTION_PIP_REWIND = "ebuka.vidplayer.action.PIP_REWIND"
        private const val ACTION_PIP_FORWARD = "ebuka.vidplayer.action.PIP_FORWARD"

        private const val REQ_PIP_TOGGLE = 201
        private const val REQ_PIP_REWIND = 202
        private const val REQ_PIP_FORWARD = 203
    }
}

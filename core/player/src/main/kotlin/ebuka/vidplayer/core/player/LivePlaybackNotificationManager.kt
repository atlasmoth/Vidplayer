package ebuka.vidplayer.core.player

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ebuka.vidplayer.core.model.VideoFormats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

enum class LivePlaybackCommand {
    TOGGLE_PLAY_PAUSE,
    SEEK_BACK,
    SEEK_FORWARD,
    NEXT,
    DISMISSED,
}

class LivePlaybackNotificationManager(private val context: Context) {

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val _commands = MutableSharedFlow<LivePlaybackCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<LivePlaybackCommand> = _commands.asSharedFlow()

    private var currentVideoId: String? = null
    private var dismissedForVideoId: String? = null
    private var lastUpdateAtMs: Long = 0L
    private var lastPlayingState: Boolean? = null
    private var receiverRegistered = false

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val command = when (intent?.action) {
                ACTION_TOGGLE -> LivePlaybackCommand.TOGGLE_PLAY_PAUSE
                ACTION_BACK -> LivePlaybackCommand.SEEK_BACK
                ACTION_FORWARD -> LivePlaybackCommand.SEEK_FORWARD
                ACTION_NEXT -> LivePlaybackCommand.NEXT
                ACTION_DISMISSED -> {
                    dismissedForVideoId = currentVideoId
                    LivePlaybackCommand.DISMISSED
                }
                else -> null
            }
            if (command != null) {
                _commands.tryEmit(command)
            }
        }
    }

    init {
        ensureChannel()
        registerReceiver()
    }

    fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    fun canPostPromotedLiveUpdates(): Boolean =
        if (Build.VERSION.SDK_INT >= 36) {
            notificationManager.canPostPromotedNotifications()
        } else {
            hasNotificationPermission()
        }

    fun update(
        videoId: String,
        title: String,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        enabled: Boolean,
        force: Boolean = false,
    ) {
        if (!enabled || !hasNotificationPermission()) {
            cancel()
            return
        }

        if (currentVideoId != videoId) {
            currentVideoId = videoId
            dismissedForVideoId = null
            lastUpdateAtMs = 0L
        }

        if (dismissedForVideoId == videoId && !force) return

        val now = System.currentTimeMillis()
        if (!force && lastPlayingState == isPlaying && (now - lastUpdateAtMs) < 1_500L) {
            return
        }
        lastUpdateAtMs = now
        lastPlayingState = isPlaying

        val safeDuration = durationMs.coerceAtLeast(1L)
        val safePosition = positionMs.coerceIn(0L, safeDuration)
        val progressThousand = ((safePosition * 1_000L) / safeDuration).toInt().coerceIn(0, 1_000)

        val remainingMs = (safeDuration - safePosition).coerceAtLeast(0L)
        val chipText = formatShortChip(if (durationMs > 0L) remainingMs else safePosition)
        val statusLabel = if (isPlaying) "Playing" else "Paused"
        val timeSummary = if (durationMs > 0L) {
            "$statusLabel · ${VideoFormats.formatDurationMs(safePosition)} / ${VideoFormats.formatDurationMs(durationMs)}"
        } else {
            "$statusLabel · ${VideoFormats.formatDurationMs(safePosition)}"
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context,
                REQ_CONTENT,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_play)
            .setContentTitle(title)
            .setContentText(timeSummary)
            .setSubText(statusLabel)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(chipText)
            .setDeleteIntent(actionPendingIntent(ACTION_DISMISSED, REQ_DISMISSED))
            .addAction(
                0,
                "−5s",
                actionPendingIntent(ACTION_BACK, REQ_BACK),
            )
            .addAction(
                0,
                if (isPlaying) "Pause" else "Play",
                actionPendingIntent(ACTION_TOGGLE, REQ_TOGGLE),
            )
            .addAction(
                0,
                "+5s",
                actionPendingIntent(ACTION_FORWARD, REQ_FORWARD),
            )

        if (contentIntent != null) {
            builder.setContentIntent(contentIntent)
        }

        if (Build.VERSION.SDK_INT >= 36) {
            val progressStyle = NotificationCompat.ProgressStyle()
                .setStyledByProgress(true)
                .setProgress(progressThousand)
                .setProgressSegments(
                    listOf(
                        NotificationCompat.ProgressStyle.Segment(1_000)
                            .setColor(0xFFF0A34B.toInt()),
                    ),
                )
            builder.setStyle(progressStyle)
        } else {
            builder.setProgress(1_000, progressThousand, durationMs <= 0L)
        }

        try {
            notificationManager.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun cancel() {
        currentVideoId = null
        lastPlayingState = null
        ioScope.launch {
            try {
                notificationManager.cancel(NOTIFICATION_ID)
            } catch (_: Exception) {
            }
        }
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Now Playing Live Updates",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Live playback progress bar and controls while watching videos"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_TOGGLE)
            addAction(ACTION_BACK)
            addAction(ACTION_FORWARD)
            addAction(ACTION_NEXT)
            addAction(ACTION_DISMISSED)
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

    private fun formatShortChip(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "${hours}h${minutes}m"
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }

    companion object {
        const val CHANNEL_ID = "vidplayer_live_playback"
        const val NOTIFICATION_ID = 4201

        private const val ACTION_TOGGLE = "ebuka.vidplayer.action.LIVE_TOGGLE"
        private const val ACTION_BACK = "ebuka.vidplayer.action.LIVE_BACK"
        private const val ACTION_FORWARD = "ebuka.vidplayer.action.LIVE_FORWARD"
        private const val ACTION_NEXT = "ebuka.vidplayer.action.LIVE_NEXT"
        private const val ACTION_DISMISSED = "ebuka.vidplayer.action.LIVE_DISMISSED"

        private const val REQ_CONTENT = 100
        private const val REQ_TOGGLE = 101
        private const val REQ_BACK = 102
        private const val REQ_FORWARD = 103
        private const val REQ_NEXT = 104
        private const val REQ_DISMISSED = 105
    }
}

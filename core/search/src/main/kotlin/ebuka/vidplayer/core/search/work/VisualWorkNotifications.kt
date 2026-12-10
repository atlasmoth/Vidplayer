package ebuka.vidplayer.core.search.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import ebuka.vidplayer.core.model.VideoFormats
import java.util.UUID

internal object VisualWorkNotifications {
    private const val CHANNEL_ID = "vidplayer_smart_search"
    private const val CHANNEL_NAME = "Smart Search & Indexing"
    private const val DOWNLOAD_NOTIFICATION_ID = 4101
    private const val INDEX_NOTIFICATION_ID = 4102

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Background progress for downloading the Smart Search model and indexing videos"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    fun downloadForegroundInfo(
        context: Context,
        workId: UUID,
        downloadedBytes: Long,
        totalBytes: Long,
    ): ForegroundInfo {
        ensureChannel(context)
        val cancelIntent = WorkManager.getInstance(context).createCancelPendingIntent(workId)
        val hasTotal = totalBytes > 0L
        val max = 1_000
        val progress = if (hasTotal) {
            ((downloadedBytes.toDouble() / totalBytes.toDouble()) * max).toInt().coerceIn(0, max)
        } else 0
        val subtitle = when {
            downloadedBytes <= 0L -> "Connecting to model host…"
            hasTotal -> "${VideoFormats.formatBytes(downloadedBytes)} / ${VideoFormats.formatBytes(totalBytes)}"
            else -> VideoFormats.formatBytes(downloadedBytes)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading Smart Search model")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(max, progress, !hasTotal || downloadedBytes <= 0L)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()

        return wrapForegroundInfo(DOWNLOAD_NOTIFICATION_ID, notification)
    }

    fun indexForegroundInfo(
        context: Context,
        workId: UUID,
        stageLabel: String,
        completed: Int,
        total: Int,
        currentTitle: String?,
        pausedForPlayback: Boolean,
    ): ForegroundInfo {
        ensureChannel(context)
        val cancelIntent = WorkManager.getInstance(context).createCancelPendingIntent(workId)
        val title = if (pausedForPlayback) {
            "Smart Search paused · video playing"
        } else {
            "Smart Search · $stageLabel"
        }
        val subtitle = buildString {
            if (total > 0) {
                append("${completed.coerceAtMost(total)} / $total videos")
            } else {
                append("Preparing library…")
            }
            if (!currentTitle.isNullOrBlank() && !pausedForPlayback) {
                append(" · ")
                append(currentTitle)
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(total.coerceAtLeast(1), completed.coerceIn(0, total.coerceAtLeast(1)), total <= 0)
            .addAction(android.R.drawable.ic_media_pause, "Pause", cancelIntent)
            .build()

        return wrapForegroundInfo(INDEX_NOTIFICATION_ID, notification)
    }

    private fun wrapForegroundInfo(notificationId: Int, notification: android.app.Notification): ForegroundInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }
}

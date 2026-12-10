package ebuka.vidplayer.core.search.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ebuka.vidplayer.core.model.SpeechPackId
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.search.speech.SpeechModelManager
import kotlinx.coroutines.CancellationException

class SpeechPackDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val speechModelManager: SpeechModelManager,
) : CoroutineWorker(appContext, params) {

    private val packId: SpeechPackId
        get() = inputData.getString(KEY_PACK_ID)
            ?.let { runCatching { SpeechPackId.valueOf(it) }.getOrNull() }
            ?: SpeechPackId.STT_MOONSHINE

    override suspend fun getForegroundInfo(): ForegroundInfo =
        buildForegroundInfo(packId, 0L, packId.expectedSizeBytes, extracting = false)

    override suspend fun doWork(): Result {
        val target = packId
        promoteForeground(target, 0L, target.expectedSizeBytes, extracting = false)
        var lastNotifAt = 0L

        return try {
            val ok = speechModelManager.downloadAndExtractBlocking(target) { downloaded, total, extracting ->
                val now = System.currentTimeMillis()
                if (extracting || now - lastNotifAt >= 500L || downloaded >= total) {
                    lastNotifAt = now
                    promoteForeground(target, downloaded, total, extracting)
                }
            }
            if (ok) Result.success() else Result.failure()
        } catch (ce: CancellationException) {
            speechModelManager.refreshPack(target)
            throw ce
        } catch (_: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private suspend fun promoteForeground(
        pack: SpeechPackId,
        downloaded: Long,
        total: Long,
        extracting: Boolean,
    ) {
        runCatching {
            setForeground(buildForegroundInfo(pack, downloaded, total, extracting))
        }
    }

    private fun buildForegroundInfo(
        pack: SpeechPackId,
        downloaded: Long,
        total: Long,
        extracting: Boolean,
    ): ForegroundInfo {
        VisualWorkNotifications.ensureChannel(applicationContext)
        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val subtitle = when {
            extracting -> "Extracting model files…"
            downloaded <= 0L -> "Connecting…"
            total > 0L -> "${VideoFormats.formatBytes(downloaded)} / ${VideoFormats.formatBytes(total)}"
            else -> VideoFormats.formatBytes(downloaded)
        }
        val max = 1_000
        val progress = if (!extracting && total > 0L) {
            ((downloaded.toDouble() / total.toDouble()) * max).toInt().coerceIn(0, max)
        } else 0

        val notification = NotificationCompat.Builder(applicationContext, "vidplayer_smart_search")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading ${pack.displayName}")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(max, progress, extracting || total <= 0L || downloaded <= 0L)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()

        val notifId = 4120 + pack.ordinal
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    companion object {
        const val KEY_PACK_ID = "speech_pack_id"
        fun workNameFor(packId: SpeechPackId): String = "vidplayer_speech_pack_${packId.name.lowercase()}"
    }
}

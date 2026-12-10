package ebuka.vidplayer.core.search.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.search.VisualModelManager
import kotlinx.coroutines.CancellationException

class VisualModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val modelManager: VisualModelManager,
    private val preferencesRepository: PreferencesRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val current = modelManager.state.value
        return VisualWorkNotifications.downloadForegroundInfo(
            context = applicationContext,
            workId = id,
            downloadedBytes = current.downloadedBytes,
            totalBytes = current.totalBytes.takeIf { it > 0L } ?: VisualModelManager.EXPECTED_MODEL_BYTES,
        )
    }

    override suspend fun doWork(): Result {
        promoteForeground(
            downloadedBytes = modelManager.state.value.downloadedBytes,
            totalBytes = VisualModelManager.EXPECTED_MODEL_BYTES,
        )

        var lastNotifAt = 0L
        return try {
            val ready = modelManager.downloadBlocking { downloaded, total ->
                val now = System.currentTimeMillis()
                if (now - lastNotifAt >= 500L || downloaded >= total) {
                    lastNotifAt = now
                    promoteForeground(downloaded, total)
                }
            }
            if (ready) {
                preferencesRepository.setVisualSearchEnabled(true)
                Result.success()
            } else {
                Result.failure()
            }
        } catch (ce: CancellationException) {
            modelManager.markCancelled()
            throw ce
        } catch (_: Exception) {
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }

    private suspend fun promoteForeground(downloadedBytes: Long, totalBytes: Long) {
        runCatching {
            setForeground(
                VisualWorkNotifications.downloadForegroundInfo(
                    context = applicationContext,
                    workId = id,
                    downloadedBytes = downloadedBytes,
                    totalBytes = totalBytes,
                ),
            )
        }
    }

    companion object {
        const val WORK_NAME = "vidplayer_visual_model_download"
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}

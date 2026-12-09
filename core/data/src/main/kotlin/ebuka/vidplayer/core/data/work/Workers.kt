package ebuka.vidplayer.core.data.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import ebuka.vidplayer.core.data.repository.LibraryRepository
import java.util.concurrent.TimeUnit

class FolderSyncWorker(
    appContext: Context,
    params: WorkerParameters,
    private val repository: LibraryRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sourceId = inputData.getString(KEY_SOURCE_ID)
        return if (sourceId != null) {
            repository.syncSource(sourceId)
            Result.success()
        } else {
            repository.syncAllSources()
            Result.success()
        }
    }

    companion object {
        const val KEY_SOURCE_ID = "source_id"
    }
}

class ThumbnailPreloadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val repository: LibraryRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        repository.preloadMissingThumbnails(batchLimit = 120)
        return Result.success()
    }
}

class WorkScheduler(private val context: Context) {

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    fun enqueueSourceSync(sourceId: String? = null) {
        val request = OneTimeWorkRequestBuilder<FolderSyncWorker>()
            .setInputData(workDataOf(FolderSyncWorker.KEY_SOURCE_ID to sourceId))
            .build()
        val uniqueName = if (sourceId != null) "sync_source_$sourceId" else "sync_all_sources"
        workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, request)
    }

    fun enqueueThumbnailPreload() {
        val request = OneTimeWorkRequestBuilder<ThumbnailPreloadWorker>().build()
        workManager.enqueueUniqueWork("preload_thumbnails", ExistingWorkPolicy.KEEP, request)
    }

    fun schedulePeriodicSync() {
        val request = PeriodicWorkRequestBuilder<FolderSyncWorker>(6, TimeUnit.HOURS).build()
        workManager.enqueueUniquePeriodicWork(
            "periodic_library_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}

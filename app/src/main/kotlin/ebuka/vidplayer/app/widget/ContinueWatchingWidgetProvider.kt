package ebuka.vidplayer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import ebuka.vidplayer.app.MainActivity
import ebuka.vidplayer.app.R
import ebuka.vidplayer.core.data.local.db.PlaybackProgressDao
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.model.VideoFormats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

class ContinueWatchingWidgetProvider : AppWidgetProvider(), KoinComponent {

    private val videoDao: VideoDao by inject()
    private val progressDao: PlaybackProgressDao by inject()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == LibraryRepository.ACTION_CONTINUE_WATCHING_UPDATED) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, ContinueWatchingWidgetProvider::class.java),
            )
            if (ids.isNotEmpty()) {
                onUpdate(context, manager, ids)
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val videos = videoDao.observeContinueWatching(3).first().map { it.toDomain() }
                val progressEntries = videos.associate { v -> v.id to progressDao.get(v.id)?.toDomain() }

                for (widgetId in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_continue_watching)

                    val openAppIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val openAppPending = PendingIntent.getActivity(
                        context,
                        widgetId,
                        openAppIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(R.id.widget_header, openAppPending)

                    views.setViewVisibility(
                        R.id.widget_empty_text,
                        if (videos.isEmpty()) View.VISIBLE else View.GONE,
                    )

                    val rowIds = intArrayOf(R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3)
                    val thumbIds = intArrayOf(R.id.widget_thumb_1, R.id.widget_thumb_2, R.id.widget_thumb_3)
                    val titleIds = intArrayOf(R.id.widget_title_1, R.id.widget_title_2, R.id.widget_title_3)
                    val subIds = intArrayOf(R.id.widget_sub_1, R.id.widget_sub_2, R.id.widget_sub_3)
                    val progIds = intArrayOf(R.id.widget_prog_1, R.id.widget_prog_2, R.id.widget_prog_3)

                    for (i in 0 until 3) {
                        val video = videos.getOrNull(i)
                        if (video == null) {
                            views.setViewVisibility(rowIds[i], View.GONE)
                            continue
                        }
                        views.setViewVisibility(rowIds[i], View.VISIBLE)
                        views.setTextViewText(titleIds[i], video.title)

                        val prog = progressEntries[video.id]
                        val pct = ((prog?.progressFraction() ?: 0f) * 100f).toInt().coerceIn(0, 100)
                        val remainingMs = if (prog != null && prog.durationMs > prog.positionMs) {
                            prog.durationMs - prog.positionMs
                        } else 0L
                        val subText = if (remainingMs > 0L) {
                            "${VideoFormats.formatDurationMs(remainingMs)} left"
                        } else {
                            VideoFormats.formatDurationMs(video.durationMs)
                        }
                        views.setTextViewText(subIds[i], subText)
                        views.setProgressBar(progIds[i], 100, pct, false)

                        val thumbFile = video.thumbnailPath?.takeIf { !it.startsWith("http") }?.let(::File)
                        if (thumbFile != null && thumbFile.exists()) {
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            val bmp = try {
                                BitmapFactory.decodeFile(thumbFile.absolutePath, opts)
                            } catch (_: Exception) {
                                null
                            }
                            if (bmp != null) {
                                views.setImageViewBitmap(thumbIds[i], bmp)
                            }
                        }

                        val deepLink = Uri.Builder()
                            .scheme("vidplayer")
                            .authority("video")
                            .appendQueryParameter("videoId", video.id)
                            .appendQueryParameter("sourceId", video.sourceId)
                            .build()
                        val playIntent = Intent(Intent.ACTION_VIEW, deepLink, context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        val playPending = PendingIntent.getActivity(
                            context,
                            widgetId * 10 + i + 1,
                            playIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )
                        views.setOnClickPendingIntent(rowIds[i], playPending)
                    }

                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

package ebuka.vidplayer.app

import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.designsystem.theme.VidplayerTheme
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.feature.player.api.PlayerKey
import ebuka.vidplayer.feature.player.impl.PlayerScreen
import org.koin.android.ext.android.inject

/**
 * Full-featured standalone multi-window video player Activity launched via "Open in new window".
 * Hosts the exact same [PlayerScreen] + independent [PlayerViewModel] (with non-exclusive audio
 * focus so split-screen / DeX windows can play side by side without pausing the main player).
 */
class StandalonePlayerActivity : FragmentActivity() {

    private val preferencesRepository: PreferencesRepository by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        val videoId = intent?.getStringExtra(EXTRA_VIDEO_ID).orEmpty()
        val sourceId = intent?.getStringExtra(EXTRA_SOURCE_ID)
        val videoUri = intent?.getStringExtra(EXTRA_VIDEO_URI) ?: intent?.dataString
        val startPositionMs = intent?.getLongExtra(EXTRA_START_POSITION_MS, -1L)?.takeIf { it > 0L }

        if (videoId.isBlank() && videoUri.isNullOrBlank()) {
            finish()
            return
        }

        val playerKey = PlayerKey(
            videoId = videoId,
            sourceId = sourceId,
            externalUri = if (videoId.isBlank()) videoUri else null,
            startPositionMs = startPositionMs,
            isStandaloneWindow = true,
        )

        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = PlayerPreferences(),
            )
            VidplayerTheme(dynamicColor = prefs.dynamicColor) {
                PlayerScreen(
                    key = playerKey,
                    onBack = { finish() },
                )
            }
        }
    }

    companion object {
        const val ACTION_OPEN_IN_NEW_WINDOW = "ebuka.vidplayer.app.ACTION_OPEN_IN_NEW_WINDOW"
        const val EXTRA_VIDEO_ID = "video_id"
        const val EXTRA_SOURCE_ID = "source_id"
        const val EXTRA_VIDEO_URI = "video_uri"
        const val EXTRA_VIDEO_TITLE = "video_title"
        const val EXTRA_START_POSITION_MS = "start_position_ms"
    }
}

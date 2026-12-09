package ebuka.vidplayer.core.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ebuka.vidplayer.core.model.PlayerDisplayMode
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.ResizeMode
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.preferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vidplayer_preferences",
)

class PreferencesRepository(private val context: Context) {

    val preferences: Flow<PlayerPreferences> = context.preferencesDataStore.data.map { prefs ->
        PlayerPreferences(
            activeSourceId = prefs[KEY_ACTIVE_SOURCE],
            sortField = prefs[KEY_SORT_FIELD]?.let { runCatching { SortField.valueOf(it) }.getOrNull() }
                ?: SortField.CREATED_AT,
            sortDirection = prefs[KEY_SORT_DIRECTION]?.let { runCatching { SortDirection.valueOf(it) }.getOrNull() }
                ?: SortDirection.DESC,
            displayMode = prefs[KEY_DISPLAY_MODE]?.let { runCatching { PlayerDisplayMode.valueOf(it) }.getOrNull() }
                ?: PlayerDisplayMode.THEATER,
            liveNotificationsEnabled = prefs[KEY_LIVE_NOTIFICATIONS] ?: true,
            volume = (prefs[KEY_VOLUME] ?: 1f).coerceIn(0f, 1f),
            muted = prefs[KEY_MUTED] ?: false,
            playbackSpeed = (prefs[KEY_PLAYBACK_SPEED] ?: 1f).coerceIn(0.25f, 3f),
            resizeMode = prefs[KEY_RESIZE_MODE]?.let { runCatching { ResizeMode.valueOf(it) }.getOrNull() }
                ?: ResizeMode.FIT,
            autoPlayNext = prefs[KEY_AUTO_PLAY_NEXT] ?: true,
            dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: false,
            seekStepSeconds = (prefs[KEY_SEEK_STEP] ?: 5).coerceIn(3, 30),
        )
    }

    suspend fun setActiveSourceId(sourceId: String?) {
        context.preferencesDataStore.edit { prefs ->
            if (sourceId == null) prefs.remove(KEY_ACTIVE_SOURCE)
            else prefs[KEY_ACTIVE_SOURCE] = sourceId
        }
    }

    suspend fun setSortField(field: SortField) {
        context.preferencesDataStore.edit { it[KEY_SORT_FIELD] = field.name }
    }

    suspend fun setSortDirection(direction: SortDirection) {
        context.preferencesDataStore.edit { it[KEY_SORT_DIRECTION] = direction.name }
    }

    suspend fun setDisplayMode(mode: PlayerDisplayMode) {
        context.preferencesDataStore.edit { it[KEY_DISPLAY_MODE] = mode.name }
    }

    suspend fun setLiveNotificationsEnabled(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_LIVE_NOTIFICATIONS] = enabled }
    }

    suspend fun setVolume(volume: Float, muted: Boolean) {
        context.preferencesDataStore.edit {
            it[KEY_VOLUME] = volume.coerceIn(0f, 1f)
            it[KEY_MUTED] = muted
        }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.preferencesDataStore.edit { it[KEY_PLAYBACK_SPEED] = speed.coerceIn(0.25f, 3f) }
    }

    suspend fun setResizeMode(mode: ResizeMode) {
        context.preferencesDataStore.edit { it[KEY_RESIZE_MODE] = mode.name }
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setSeekStepSeconds(seconds: Int) {
        context.preferencesDataStore.edit { it[KEY_SEEK_STEP] = seconds.coerceIn(3, 30) }
    }

    companion object {
        private val KEY_ACTIVE_SOURCE = stringPreferencesKey("active_source_id")
        private val KEY_SORT_FIELD = stringPreferencesKey("sort_field")
        private val KEY_SORT_DIRECTION = stringPreferencesKey("sort_direction")
        private val KEY_DISPLAY_MODE = stringPreferencesKey("display_mode")
        private val KEY_LIVE_NOTIFICATIONS = booleanPreferencesKey("live_notifications")
        private val KEY_VOLUME = floatPreferencesKey("volume")
        private val KEY_MUTED = booleanPreferencesKey("muted")
        private val KEY_PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        private val KEY_RESIZE_MODE = stringPreferencesKey("resize_mode")
        private val KEY_AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_SEEK_STEP = intPreferencesKey("seek_step_seconds")
    }
}

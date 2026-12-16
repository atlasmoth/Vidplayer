package ebuka.vidplayer.core.data.local.prefs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ebuka.vidplayer.core.model.EqualizerPreset
import ebuka.vidplayer.core.model.LibraryLayoutMode
import ebuka.vidplayer.core.model.LibraryViewMode
import ebuka.vidplayer.core.model.PictureFilterConfig
import ebuka.vidplayer.core.model.PlayerDisplayMode
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.model.ResizeMode
import ebuka.vidplayer.core.model.SearchHistoryEntry
import ebuka.vidplayer.core.model.SearchHistoryKind
import ebuka.vidplayer.core.model.SortDirection
import ebuka.vidplayer.core.model.SortField
import ebuka.vidplayer.core.model.VideoTrackSelection
import ebuka.vidplayer.core.model.VisualIndexDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private val Context.preferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vidplayer_preferences",
)

class PreferencesRepository(private val context: Context) {

    val preferences: Flow<PlayerPreferences> = context.preferencesDataStore.data.map { prefs ->
        PlayerPreferences(
            activeSourceId = prefs[KEY_ACTIVE_SOURCE],
            libraryViewMode = prefs[KEY_LIBRARY_VIEW_MODE]?.let { runCatching { LibraryViewMode.valueOf(it) }.getOrNull() }
                ?: LibraryViewMode.ALL,
            libraryLayoutMode = prefs[KEY_LIBRARY_LAYOUT_MODE]?.let { runCatching { LibraryLayoutMode.valueOf(it) }.getOrNull() }
                ?: LibraryLayoutMode.GRID,
            sortField = prefs[KEY_SORT_FIELD]?.let { runCatching { SortField.valueOf(it) }.getOrNull() }
                ?: SortField.CREATED_AT,
            sortDirection = prefs[KEY_SORT_DIRECTION]?.let { runCatching { SortDirection.valueOf(it) }.getOrNull() }
                ?: SortDirection.DESC,
            displayMode = prefs[KEY_DISPLAY_MODE]?.let { runCatching { PlayerDisplayMode.valueOf(it) }.getOrNull() }
                ?: PlayerDisplayMode.THEATER,
            liveNotificationsEnabled = prefs[KEY_LIVE_NOTIFICATIONS] ?: true,
            backgroundAudioEnabled = prefs[KEY_BACKGROUND_AUDIO] ?: false,
            audioBoostPercent = (prefs[KEY_AUDIO_BOOST] ?: 100).coerceIn(100, 200),
            subtitleFontScale = (prefs[KEY_SUB_FONT_SCALE] ?: 1f).coerceIn(0.65f, 2f),
            subtitleBgOpacity = (prefs[KEY_SUB_BG_OPACITY] ?: 0.72f).coerceIn(0f, 1f),
            subtitleBottomMarginDp = (prefs[KEY_SUB_BOTTOM_MARGIN] ?: 28).coerceIn(8, 120),
            ambientGlowEnabled = prefs[KEY_AMBIENT_GLOW] ?: true,
            pictureBrightness = (prefs[KEY_PIC_BRIGHTNESS] ?: 0f).coerceIn(-0.4f, 0.4f),
            pictureContrast = (prefs[KEY_PIC_CONTRAST] ?: 1f).coerceIn(0.6f, 1.6f),
            pictureSaturation = (prefs[KEY_PIC_SATURATION] ?: 1f).coerceIn(0f, 2f),
            pictureWarmth = (prefs[KEY_PIC_WARMTH] ?: 0f).coerceIn(-0.4f, 0.4f),
            eqPreset = prefs[KEY_EQ_PRESET]?.let { runCatching { EqualizerPreset.valueOf(it) }.getOrNull() }
                ?: EqualizerPreset.OFF,
            preferredAudioLang = prefs[KEY_PREF_AUDIO_LANG] ?: "",
            preferredSubtitleLang = prefs[KEY_PREF_SUB_LANG] ?: "",
            skipSilenceEnabled = prefs[KEY_SKIP_SILENCE] ?: false,
            filmstripScrubEnabled = prefs[KEY_FILMSTRIP_SCRUB] ?: true,
            volume = (prefs[KEY_VOLUME] ?: 1f).coerceIn(0f, 1f),
            muted = prefs[KEY_MUTED] ?: false,
            playbackSpeed = (prefs[KEY_PLAYBACK_SPEED] ?: 1f).coerceIn(0.25f, 3f),
            resizeMode = prefs[KEY_RESIZE_MODE]?.let { runCatching { ResizeMode.valueOf(it) }.getOrNull() }
                ?: ResizeMode.FIT,
            autoPlayNext = prefs[KEY_AUTO_PLAY_NEXT] ?: true,
            dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: false,
            seekStepSeconds = (prefs[KEY_SEEK_STEP] ?: 5).coerceIn(3, 30),
            visualSearchEnabled = prefs[KEY_VISUAL_SEARCH_ENABLED] ?: false,
            visualIndexDensity = prefs[KEY_VISUAL_INDEX_DENSITY]?.let {
                runCatching { VisualIndexDensity.valueOf(it) }.getOrNull()
            } ?: VisualIndexDensity.BALANCED,
            visualIndexChargingOnly = prefs[KEY_VISUAL_INDEX_CHARGING_ONLY] ?: false,
            visualIndexStage2ChargingOnly = prefs[KEY_VISUAL_INDEX_STAGE2_CHARGING_ONLY] ?: true,
            smartCollectionsJson = prefs[KEY_SMART_COLLECTIONS_JSON] ?: "[]",
            searchHistoryJson = prefs[KEY_SEARCH_HISTORY_JSON] ?: "[]",
            videoTrackSelectionsJson = prefs[KEY_VIDEO_TRACK_SELECTIONS_JSON] ?: "{}",
            aiDubEnabled = prefs[KEY_AI_DUB_ENABLED] ?: false,
            aiDubVoiceId = prefs[KEY_AI_DUB_VOICE_ID] ?: "kokoro_af_heart",
        )
    }

    suspend fun setActiveSourceId(sourceId: String?) {
        context.preferencesDataStore.edit { prefs ->
            if (sourceId == null) prefs.remove(KEY_ACTIVE_SOURCE)
            else prefs[KEY_ACTIVE_SOURCE] = sourceId
        }
    }

    suspend fun setLibraryViewMode(mode: LibraryViewMode) {
        context.preferencesDataStore.edit { it[KEY_LIBRARY_VIEW_MODE] = mode.name }
    }

    suspend fun setLibraryLayoutMode(mode: LibraryLayoutMode) {
        context.preferencesDataStore.edit { it[KEY_LIBRARY_LAYOUT_MODE] = mode.name }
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

    suspend fun setBackgroundAudioEnabled(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_BACKGROUND_AUDIO] = enabled }
    }

    suspend fun setAudioBoostPercent(percent: Int) {
        context.preferencesDataStore.edit { it[KEY_AUDIO_BOOST] = percent.coerceIn(100, 200) }
    }

    suspend fun setSubtitleStyle(fontScale: Float, bgOpacity: Float, bottomMarginDp: Int) {
        context.preferencesDataStore.edit {
            it[KEY_SUB_FONT_SCALE] = fontScale.coerceIn(0.65f, 2f)
            it[KEY_SUB_BG_OPACITY] = bgOpacity.coerceIn(0f, 1f)
            it[KEY_SUB_BOTTOM_MARGIN] = bottomMarginDp.coerceIn(8, 120)
        }
    }

    suspend fun setPictureConfig(config: PictureFilterConfig) {
        context.preferencesDataStore.edit {
            it[KEY_AMBIENT_GLOW] = config.ambientGlowEnabled
            it[KEY_PIC_BRIGHTNESS] = config.brightness.coerceIn(-0.4f, 0.4f)
            it[KEY_PIC_CONTRAST] = config.contrast.coerceIn(0.6f, 1.6f)
            it[KEY_PIC_SATURATION] = config.saturation.coerceIn(0f, 2f)
            it[KEY_PIC_WARMTH] = config.warmth.coerceIn(-0.4f, 0.4f)
        }
    }

    suspend fun setEqualizerPreset(preset: EqualizerPreset) {
        context.preferencesDataStore.edit { it[KEY_EQ_PRESET] = preset.name }
    }

    suspend fun setPreferredLanguages(audioLang: String, subtitleLang: String) {
        context.preferencesDataStore.edit {
            it[KEY_PREF_AUDIO_LANG] = audioLang.trim().lowercase()
            it[KEY_PREF_SUB_LANG] = subtitleLang.trim().lowercase()
        }
    }

    suspend fun setSkipSilenceEnabled(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_SKIP_SILENCE] = enabled }
    }

    suspend fun setFilmstripScrubEnabled(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_FILMSTRIP_SCRUB] = enabled }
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

    suspend fun setVisualSearchEnabled(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_VISUAL_SEARCH_ENABLED] = enabled }
    }

    suspend fun setVisualIndexDensity(density: VisualIndexDensity) {
        context.preferencesDataStore.edit { it[KEY_VISUAL_INDEX_DENSITY] = density.name }
    }

    suspend fun setVisualIndexChargingOnly(chargingOnly: Boolean) {
        context.preferencesDataStore.edit { it[KEY_VISUAL_INDEX_CHARGING_ONLY] = chargingOnly }
    }

    suspend fun setVisualIndexStage2ChargingOnly(chargingOnly: Boolean) {
        context.preferencesDataStore.edit { it[KEY_VISUAL_INDEX_STAGE2_CHARGING_ONLY] = chargingOnly }
    }

    suspend fun setSmartCollectionsJson(json: String) {
        context.preferencesDataStore.edit { it[KEY_SMART_COLLECTIONS_JSON] = json }
    }

    suspend fun getVideoTrackSelection(videoId: String): VideoTrackSelection? {
        val raw = context.preferencesDataStore.data.first()[KEY_VIDEO_TRACK_SELECTIONS_JSON] ?: return null
        val map = runCatching { prefJson.decodeFromString<Map<String, VideoTrackSelection>>(raw) }.getOrNull()
            ?: return null
        return map[videoId]
    }

    suspend fun saveVideoTrackSelection(
        videoId: String,
        transform: (VideoTrackSelection) -> VideoTrackSelection,
    ) {
        context.preferencesDataStore.edit { prefs ->
            val raw = prefs[KEY_VIDEO_TRACK_SELECTIONS_JSON] ?: "{}"
            val current = runCatching {
                prefJson.decodeFromString<Map<String, VideoTrackSelection>>(raw).toMutableMap()
            }.getOrDefault(mutableMapOf())
            val existing = current[videoId] ?: VideoTrackSelection()
            current[videoId] = transform(existing).copy(updatedAtMs = System.currentTimeMillis())
            val pruned = if (current.size > MAX_TRACK_SELECTIONS) {
                current.entries
                    .sortedByDescending { it.value.updatedAtMs }
                    .take(MAX_TRACK_SELECTIONS)
                    .associate { it.key to it.value }
            } else {
                current
            }
            prefs[KEY_VIDEO_TRACK_SELECTIONS_JSON] = prefJson.encodeToString(pruned)
        }
    }

    suspend fun recordSearchHistory(entry: SearchHistoryEntry) {
        context.preferencesDataStore.edit { prefs ->
            val raw = prefs[KEY_SEARCH_HISTORY_JSON] ?: "[]"
            val current = runCatching {
                prefJson.decodeFromString<List<SearchHistoryEntry>>(raw)
            }.getOrDefault(emptyList())
            val filtered = current.filterNot { existing ->
                when (entry.kind) {
                    SearchHistoryKind.TEXT -> {
                        existing.kind == SearchHistoryKind.TEXT && (
                            existing.queryText.equals(entry.queryText, ignoreCase = true) ||
                                (
                                    (entry.createdAtMs - existing.createdAtMs) in 0L..6_000L &&
                                        !existing.queryText.isNullOrBlank() &&
                                        entry.queryText?.startsWith(existing.queryText!!, ignoreCase = true) == true
                                    )
                            )
                    }
                    SearchHistoryKind.VIDEO ->
                        existing.kind == SearchHistoryKind.VIDEO && existing.videoId == entry.videoId
                    SearchHistoryKind.IMAGE ->
                        existing.kind == SearchHistoryKind.IMAGE &&
                            existing.imagePath != null &&
                            existing.imagePath == entry.imagePath
                }
            }
            val updated = (listOf(entry) + filtered).take(MAX_SEARCH_HISTORY)
            val keptImagePaths = updated.mapNotNull { it.imagePath }.toSet()
            current.forEach { old ->
                val p = old.imagePath
                if (old.kind == SearchHistoryKind.IMAGE && p != null && p !in keptImagePaths && isManagedHistoryImage(p)) {
                    runCatching { File(p).delete() }
                }
            }
            prefs[KEY_SEARCH_HISTORY_JSON] = prefJson.encodeToString(updated)
        }
    }

    suspend fun removeSearchHistoryEntry(entryId: String) {
        context.preferencesDataStore.edit { prefs ->
            val raw = prefs[KEY_SEARCH_HISTORY_JSON] ?: "[]"
            val current = runCatching {
                prefJson.decodeFromString<List<SearchHistoryEntry>>(raw)
            }.getOrDefault(emptyList())
            current.filter { it.id == entryId }.forEach { removed ->
                val p = removed.imagePath
                if (removed.kind == SearchHistoryKind.IMAGE && p != null && isManagedHistoryImage(p)) {
                    runCatching { File(p).delete() }
                }
            }
            val updated = current.filterNot { it.id == entryId }
            prefs[KEY_SEARCH_HISTORY_JSON] = prefJson.encodeToString(updated)
        }
    }

    suspend fun clearSearchHistory() {
        context.preferencesDataStore.edit { prefs ->
            prefs[KEY_SEARCH_HISTORY_JSON] = "[]"
        }
        runCatching {
            File(context.filesDir, SEARCH_HISTORY_IMAGES_DIR).deleteRecursively()
        }
    }

    suspend fun persistSearchHistoryImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        val existingPath = uri.path?.takeIf { uri.scheme == "file" && isManagedHistoryImage(it) && File(it).exists() }
        if (existingPath != null) return@withContext existingPath
        val decoded = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull() ?: return@withContext null
        try {
            persistSearchHistoryBitmap(decoded)
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    suspend fun persistSearchHistoryBitmap(bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@withContext null
        runCatching {
            val dir = File(context.filesDir, SEARCH_HISTORY_IMAGES_DIR).apply { mkdirs() }
            val maxDim = 320
            val w = bitmap.width
            val h = bitmap.height
            val scaled = if (w > maxDim || h > maxDim) {
                val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (w * ratio).toInt().coerceAtLeast(32),
                    (h * ratio).toInt().coerceAtLeast(32),
                    true,
                )
            } else {
                bitmap
            }
            val outFile = File(dir, "img_${UUID.randomUUID().toString().take(12)}.jpg")
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 86, fos)
            }
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
            outFile.absolutePath.takeIf { outFile.exists() && outFile.length() > 0L }
        }.getOrNull()
    }

    private fun isManagedHistoryImage(path: String): Boolean {
        val dir = File(context.filesDir, SEARCH_HISTORY_IMAGES_DIR).absolutePath
        return path.startsWith(dir)
    }

    suspend fun setAiDubEnabled(enabled: Boolean) {
        context.preferencesDataStore.edit { it[KEY_AI_DUB_ENABLED] = enabled }
    }

    suspend fun setAiDubVoiceId(voiceId: String) {
        context.preferencesDataStore.edit { it[KEY_AI_DUB_VOICE_ID] = voiceId }
    }

    companion object {
        private val KEY_ACTIVE_SOURCE = stringPreferencesKey("active_source_id")
        private val KEY_LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        private val KEY_LIBRARY_LAYOUT_MODE = stringPreferencesKey("library_layout_mode")
        private val KEY_SORT_FIELD = stringPreferencesKey("sort_field")
        private val KEY_SORT_DIRECTION = stringPreferencesKey("sort_direction")
        private val KEY_DISPLAY_MODE = stringPreferencesKey("display_mode")
        private val KEY_LIVE_NOTIFICATIONS = booleanPreferencesKey("live_notifications")
        private val KEY_BACKGROUND_AUDIO = booleanPreferencesKey("background_audio")
        private val KEY_AUDIO_BOOST = intPreferencesKey("audio_boost_percent")
        private val KEY_SUB_FONT_SCALE = floatPreferencesKey("subtitle_font_scale")
        private val KEY_SUB_BG_OPACITY = floatPreferencesKey("subtitle_bg_opacity")
        private val KEY_SUB_BOTTOM_MARGIN = intPreferencesKey("subtitle_bottom_margin_dp")
        private val KEY_AMBIENT_GLOW = booleanPreferencesKey("ambient_glow_enabled")
        private val KEY_PIC_BRIGHTNESS = floatPreferencesKey("pic_brightness")
        private val KEY_PIC_CONTRAST = floatPreferencesKey("pic_contrast")
        private val KEY_PIC_SATURATION = floatPreferencesKey("pic_saturation")
        private val KEY_PIC_WARMTH = floatPreferencesKey("pic_warmth")
        private val KEY_EQ_PRESET = stringPreferencesKey("eq_preset")
        private val KEY_PREF_AUDIO_LANG = stringPreferencesKey("pref_audio_lang")
        private val KEY_PREF_SUB_LANG = stringPreferencesKey("pref_subtitle_lang")
        private val KEY_SKIP_SILENCE = booleanPreferencesKey("skip_silence_enabled")
        private val KEY_FILMSTRIP_SCRUB = booleanPreferencesKey("filmstrip_scrub_enabled")
        private val KEY_VOLUME = floatPreferencesKey("volume")
        private val KEY_MUTED = booleanPreferencesKey("muted")
        private val KEY_PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        private val KEY_RESIZE_MODE = stringPreferencesKey("resize_mode")
        private val KEY_AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_SEEK_STEP = intPreferencesKey("seek_step_seconds")
        private val KEY_VISUAL_SEARCH_ENABLED = booleanPreferencesKey("visual_search_enabled")
        private val KEY_VISUAL_INDEX_DENSITY = stringPreferencesKey("visual_index_density")
        private val KEY_VISUAL_INDEX_CHARGING_ONLY = booleanPreferencesKey("visual_index_charging_only")
        private val KEY_VISUAL_INDEX_STAGE2_CHARGING_ONLY = booleanPreferencesKey("visual_index_stage2_charging_only")
        private val KEY_SMART_COLLECTIONS_JSON = stringPreferencesKey("smart_collections_json")
        private val KEY_SEARCH_HISTORY_JSON = stringPreferencesKey("search_history_json")
        private val KEY_VIDEO_TRACK_SELECTIONS_JSON = stringPreferencesKey("video_track_selections_json")
        private val KEY_AI_DUB_ENABLED = booleanPreferencesKey("ai_dub_enabled")
        private val KEY_AI_DUB_VOICE_ID = stringPreferencesKey("ai_dub_voice_id")
        private const val MAX_SEARCH_HISTORY = 25
        private const val MAX_TRACK_SELECTIONS = 600
        const val SEARCH_HISTORY_IMAGES_DIR = "search_history_images"
        private val prefJson = Json { ignoreUnknownKeys = true }
    }
}

package ebuka.vidplayer.core.data.backup

import android.content.Context
import android.net.Uri
import ebuka.vidplayer.core.data.local.db.BookmarkDao
import ebuka.vidplayer.core.data.local.db.FolderProfileDao
import ebuka.vidplayer.core.data.local.db.PlaybackProgressDao
import ebuka.vidplayer.core.data.local.db.PlaybackProgressEntity
import ebuka.vidplayer.core.data.local.db.PlaylistDao
import ebuka.vidplayer.core.data.local.db.PlaylistEntity
import ebuka.vidplayer.core.data.local.db.PlaylistVideoCrossRef
import ebuka.vidplayer.core.data.local.db.VideoBookmarkEntity
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.data.local.db.toEntity
import ebuka.vidplayer.core.model.BackupPlaylistEntry
import ebuka.vidplayer.core.model.PlaylistItem
import ebuka.vidplayer.core.model.VidplayerBackupPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class BackupManager(
    private val context: Context,
    private val videoDao: VideoDao,
    private val playlistDao: PlaylistDao,
    private val bookmarkDao: BookmarkDao,
    private val progressDao: PlaybackProgressDao,
    private val folderProfileDao: FolderProfileDao,
    private val json: Json,
) {
    suspend fun exportBackup(destUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = VidplayerBackupPayload(
                version = 1,
                exportedAtMs = System.currentTimeMillis(),
                favoriteVideoIds = videoDao.getFavoriteIds(),
                playlists = playlistDao.getAllPlaylists().map {
                    PlaylistItem(id = it.id, name = it.name, updatedAtMs = it.updatedAtMs)
                },
                playlistEntries = playlistDao.getAllEntries().map {
                    BackupPlaylistEntry(it.playlistId, it.videoId, it.addedAtMs)
                },
                bookmarks = bookmarkDao.getAll().map { it.toDomain() },
                progress = progressDao.getAll().map { it.toDomain() },
                folderProfiles = folderProfileDao.getAll().map { it.toDomain() },
            )

            val encoded = json.encodeToString(payload)
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                out.write(encoded.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Could not open backup file for writing")

            "Exported ${payload.playlists.size} playlists, ${payload.favoriteVideoIds.size} favorites, ${payload.bookmarks.size} bookmarks"
        }
    }

    suspend fun importBackup(srcUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(srcUri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_BACKUP_BYTES) {
                        error("Backup file is too large (max 16 MB)")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: error("Could not read backup file")
            val raw = rawBytes.toString(Charsets.UTF_8)

            val payload = json.decodeFromString<VidplayerBackupPayload>(raw)

            for (favId in payload.favoriteVideoIds) {
                videoDao.updateFavorite(favId, true)
            }
            for (pl in payload.playlists) {
                playlistDao.upsertPlaylist(PlaylistEntity(pl.id, pl.name, pl.updatedAtMs))
            }
            for (entry in payload.playlistEntries) {
                playlistDao.addVideo(PlaylistVideoCrossRef(entry.playlistId, entry.videoId, entry.addedAtMs))
            }
            if (payload.bookmarks.isNotEmpty()) {
                bookmarkDao.upsertAll(
                    payload.bookmarks.map {
                        VideoBookmarkEntity(it.id, it.videoId, it.positionMs, it.label, it.createdAtMs)
                    },
                )
            }
            if (payload.progress.isNotEmpty()) {
                progressDao.upsertAll(
                    payload.progress.map {
                        PlaybackProgressEntity(it.videoId, it.positionMs, it.durationMs, it.updatedAtMs)
                    },
                )
            }
            for (profile in payload.folderProfiles) {
                folderProfileDao.upsert(profile.toEntity())
            }

            "Restored ${payload.playlists.size} playlists, ${payload.bookmarks.size} bookmarks & ${payload.progress.size} resume points"
        }
    }

    companion object {
        private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024
    }
}

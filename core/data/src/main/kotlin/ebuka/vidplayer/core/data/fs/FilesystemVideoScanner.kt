package ebuka.vidplayer.core.data.fs

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import ebuka.vidplayer.core.data.saf.SafVideoScanner
import ebuka.vidplayer.core.data.saf.SourceUnavailableException
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.ArrayDeque

data class StorageDirectory(
    val name: String,
    val path: String,
    val isExternal: Boolean = false,
)

class FilesystemVideoScanner(private val context: Context) {

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            hasMediaVideoPermission()
        }

    fun hasMediaVideoPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun downloadsPath(): String =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath

    fun quickDirectories(): List<StorageDirectory> {
        val items = mutableListOf<StorageDirectory>()
        val primaryRoot = Environment.getExternalStorageDirectory()

        fun addIfExists(label: String, dir: File, external: Boolean = false) {
            if (dir.exists() && dir.isDirectory) {
                items += StorageDirectory(label, dir.absolutePath, external)
            }
        }

        addIfExists("Downloads", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
        addIfExists("Movies", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES))
        addIfExists("DCIM", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM))
        addIfExists("Internal storage", primaryRoot)

        val storageRoot = File("/storage")
        storageRoot.listFiles()
            ?.filter {
                it.isDirectory &&
                    it.name != "emulated" &&
                    it.name != "self" &&
                    !it.name.startsWith(".") &&
                    it.canRead()
            }
            ?.sortedBy { it.name.lowercase() }
            ?.forEach { vol ->
                addIfExists("External (${vol.name})", vol, external = true)
            }

        return items.distinctBy { it.path }
    }

    fun listSubdirectories(parentPath: String): List<StorageDirectory> {
        val dir = File(parentPath)
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") && it.canRead() }
            ?.sortedBy { it.name.lowercase() }
            ?.map { StorageDirectory(it.name, it.absolutePath) }
            ?: emptyList()
    }

    suspend fun scan(source: MediaSource): List<VideoItem> = withContext(Dispatchers.IO) {
        val targetDir = File(source.uri)
        if (hasAllFilesAccess() && targetDir.exists() && targetDir.isDirectory && targetDir.canRead()) {
            return@withContext scanDirectFilesystem(source, targetDir)
        }

        if (hasMediaVideoPermission()) {
            val mediaStoreResults = scanViaMediaStore(source, targetDir)
            if (mediaStoreResults.isNotEmpty() || targetDir.exists()) {
                return@withContext mediaStoreResults
            }
        }

        throw SourceUnavailableException(
            "Storage access is required to read \"${source.name}\". Grant All Files Access or Media permission in Sources & Settings.",
        )
    }

    private fun scanDirectFilesystem(source: MediaSource, rootDir: File): List<VideoItem> {
        val results = ArrayList<VideoItem>()
        val queue = ArrayDeque<Pair<File, String>>()
        queue.add(rootDir to "")

        while (queue.isNotEmpty()) {
            val (dir, prefix) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                val name = child.name
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    if (source.includeSubfolders && child.canRead()) {
                        val nextPrefix = if (prefix.isEmpty()) name else "$prefix/$name"
                        queue.add(child to nextPrefix)
                    }
                    continue
                }
                if (!child.isFile || !VideoFormats.isSupportedFileName(name)) continue
                val relPath = if (prefix.isEmpty()) name else "$prefix/$name"
                val modified = child.lastModified()
                results += VideoItem(
                    id = SafVideoScanner.stableVideoId(source.id, relPath),
                    sourceId = source.id,
                    fileName = name,
                    title = VideoFormats.titleFromFileName(name),
                    uri = Uri.fromFile(child).toString(),
                    sizeBytes = child.length(),
                    createdAtMs = modified,
                    modifiedAtMs = modified,
                    extension = VideoFormats.extensionFromFileName(name),
                    relativePath = relPath,
                )
            }
        }
        return results
    }

    private fun scanViaMediaStore(source: MediaSource, targetDir: File): List<VideoItem> {
        val primaryRoot = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        val targetPath = targetDir.absolutePath.trimEnd('/')
        val relativeFilter = if (targetPath.startsWith(primaryRoot)) {
            targetPath.removePrefix(primaryRoot).trim('/')
        } else {
            targetDir.name
        }

        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.RELATIVE_PATH,
        )

        val selection: String
        val selectionArgs: Array<String>
        if (relativeFilter.isEmpty()) {
            selection = "${MediaStore.Video.Media.SIZE} > 0"
            selectionArgs = emptyArray()
        } else if (source.includeSubfolders) {
            selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
            selectionArgs = arrayOf("$relativeFilter/%")
        } else {
            selection = "${MediaStore.Video.Media.RELATIVE_PATH} = ?"
            selectionArgs = arrayOf("$relativeFilter/")
        }

        val results = ArrayList<VideoItem>()
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null,
        )?.use { c ->
            val idIdx = c.getColumnIndex(MediaStore.Video.Media._ID)
            val nameIdx = c.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
            val sizeIdx = c.getColumnIndex(MediaStore.Video.Media.SIZE)
            val durIdx = c.getColumnIndex(MediaStore.Video.Media.DURATION)
            val addedIdx = c.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
            val modIdx = c.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
            val mimeIdx = c.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
            val relIdx = c.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)

            while (c.moveToNext()) {
                val mediaId = if (idIdx >= 0) c.getLong(idIdx) else continue
                val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                if (name.isNullOrBlank() || name.startsWith(".")) continue
                val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else 0L
                val duration = if (durIdx >= 0 && !c.isNull(durIdx)) c.getLong(durIdx) else 0L
                val added = if (addedIdx >= 0 && !c.isNull(addedIdx)) c.getLong(addedIdx) * 1000L else 0L
                val mod = if (modIdx >= 0 && !c.isNull(modIdx)) c.getLong(modIdx) * 1000L else added
                val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null
                val relDir = if (relIdx >= 0) c.getString(relIdx).orEmpty().trim('/') else ""
                val relPath = if (relDir.isEmpty()) name else "$relDir/$name"
                val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaId)

                results += VideoItem(
                    id = SafVideoScanner.stableVideoId(source.id, relPath),
                    sourceId = source.id,
                    fileName = name,
                    title = VideoFormats.titleFromFileName(name),
                    uri = contentUri.toString(),
                    sizeBytes = size,
                    durationMs = duration,
                    createdAtMs = if (added > 0L) added else mod,
                    modifiedAtMs = if (mod > 0L) mod else added,
                    extension = VideoFormats.extensionFromFileName(name),
                    mimeType = mime,
                    relativePath = relPath,
                )
            }
        }
        return results
    }
}

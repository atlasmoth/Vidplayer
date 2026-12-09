package ebuka.vidplayer.core.data.saf

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import ebuka.vidplayer.core.model.MediaSource
import ebuka.vidplayer.core.model.MediaSourceType
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.ArrayDeque

class SourceUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

class SafVideoScanner(private val context: Context) {

    fun classifyTreeUri(treeUri: Uri): MediaSourceType {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        return if (docId.startsWith("primary:") || docId == "primary") {
            MediaSourceType.LOCAL_FOLDER
        } else {
            MediaSourceType.EXTERNAL_STORAGE
        }
    }

    fun resolveDisplayName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val rootDocUri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        }.getOrNull()

        if (rootDocUri != null) {
            runCatching {
                context.contentResolver.query(
                    rootDocUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }

        val cleaned = docId.substringAfter(':').trim('/')
        return cleaned.substringAfterLast('/').ifBlank {
            docId.substringBefore(':').ifBlank { "Folder" }
        }
    }

    fun isAccessible(treeUri: Uri): Boolean = runCatching {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        context.contentResolver.query(
            rootDocUri,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
            null,
            null,
            null,
        )?.use { it.moveToFirst() } == true
    }.getOrDefault(false)

    suspend fun scan(source: MediaSource): List<VideoItem> = withContext(Dispatchers.IO) {
        val treeUri = Uri.parse(source.uri)
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            throw SourceUnavailableException("Cannot access folder \"${source.name}\".", e)
        }

        if (!isAccessible(treeUri)) {
            throw SourceUnavailableException(
                "\"${source.name}\" is not mounted or permission was revoked. Reconnect your USB/SD drive or re-select the folder.",
            )
        }

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        val queue = ArrayDeque<Pair<String, String>>()
        queue.add(rootDocId to "")
        val results = ArrayList<VideoItem>()

        while (queue.isNotEmpty()) {
            val (currentDocId, relativePrefix) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)

            val cursor = try {
                context.contentResolver.query(childrenUri, projection, null, null, null)
            } catch (e: SecurityException) {
                throw SourceUnavailableException("Read permission revoked for \"${source.name}\".", e)
            } catch (e: Exception) {
                if (currentDocId == rootDocId) {
                    throw SourceUnavailableException("Could not read \"${source.name}\".", e)
                }
                null
            } ?: continue

            cursor.use { c ->
                val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (c.moveToNext()) {
                    val docId = if (idIdx >= 0) c.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                    if (name.isNullOrBlank() || name.startsWith(".")) continue

                    val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (source.includeSubfolders) {
                            val nextPrefix = if (relativePrefix.isEmpty()) name else "$relativePrefix/$name"
                            queue.add(docId to nextPrefix)
                        }
                        continue
                    }

                    val isVideoMime = mime?.startsWith("video/") == true
                    if (!VideoFormats.isSupportedFileName(name) && !isVideoMime) continue

                    val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else 0L
                    val modified = if (modIdx >= 0 && !c.isNull(modIdx)) c.getLong(modIdx) else 0L
                    val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val relPath = if (relativePrefix.isEmpty()) name else "$relativePrefix/$name"

                    results += VideoItem(
                        id = stableVideoId(source.id, relPath),
                        sourceId = source.id,
                        fileName = name,
                        title = VideoFormats.titleFromFileName(name),
                        uri = fileUri.toString(),
                        thumbnailPath = null,
                        sizeBytes = size,
                        durationMs = 0L,
                        createdAtMs = modified,
                        modifiedAtMs = modified,
                        extension = VideoFormats.extensionFromFileName(name),
                        mimeType = mime,
                        relativePath = relPath,
                    )
                }
            }
        }

        results
    }

    companion object {
        fun stableSourceId(uri: String): String =
            Base64.encodeToString(uri.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        fun stableVideoId(sourceId: String, relativePath: String): String {
            val raw = "$sourceId|$relativePath"
            return Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
}

package app.vela.wallpaper.data

import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import java.util.ArrayDeque
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class ImportReport(
    val added: Int,
    val duplicates: Int,
    val failed: Int,
    val firstDuplicate: Clip?,
    val error: String?,
)

internal data class MediaFile(val uri: Uri, val title: String, val size: Long?, val photo: Boolean)
internal data class FolderContents(val files: List<MediaFile>, val failed: Int)

internal fun mediaFile(uri: Uri, name: String?, size: Long?, mime: String?, folder: Boolean): MediaFile? {
    val type = mime?.takeIf { it.startsWith("video/") || it.startsWith("image/") }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name?.substringAfterLast('.', "")?.lowercase())
    val photo = type?.startsWith("image/") == true
    if (folder && !photo && type?.startsWith("video/") != true) return null
    val title = name?.substringBeforeLast('.')?.trim().orEmpty().ifBlank { if (photo) "My photo" else "My video" }
    return MediaFile(uri, title, size, photo)
}

/** Scan the user-selected SAF tree. Directory aliases and cycles must not repeat files. */
internal suspend fun mediaFromFolder(tree: Uri, query: (Uri, Array<String>) -> Cursor?): FolderContents {
    if (!DocumentsContract.isTreeUri(tree)) return FolderContents(emptyList(), 1)
    val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE)
    val root = DocumentsContract.getTreeDocumentId(tree)
    val remaining = ArrayDeque<String>().apply { add(root) }
    val seen = mutableSetOf(root)
    val files = mutableListOf<MediaFile>()
    var failures = 0
    val context = currentCoroutineContext()
    while (remaining.isNotEmpty()) {
        context.ensureActive()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, remaining.removeFirst())
        try {
            val cursor = query(children, columns)
            if (cursor == null) {
                failures++
                continue
            }
            cursor.use {
                val id = it.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
                val mime = it.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
                val name = it.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
                val size = it.getColumnIndex(Document.COLUMN_SIZE)
                while (it.moveToNext()) {
                    context.ensureActive()
                    val child = it.getString(id) ?: continue
                    if (!seen.add(child)) continue
                    val type = it.getString(mime)
                    if (type == Document.MIME_TYPE_DIR) {
                        remaining.add(child)
                    } else {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, child)
                        val label = if (name >= 0) it.getString(name) else null
                        val bytes = if (size >= 0 && !it.isNull(size)) it.getLong(size) else null
                        mediaFile(uri, label, bytes, type, folder = true)?.let(files::add)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A provider may revoke one subdirectory while its siblings remain accessible.
            failures++
        }
    }
    return FolderContents(files.sortedBy { it.title.lowercase() }, failures)
}

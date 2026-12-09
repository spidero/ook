package pl.biesforge.sluchacz.remote

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.data.Source
import java.io.IOException

/** Lists audio files and folders from a persisted SAF tree URI. */
object LocalBrowser : RemoteBrowser {
    private data class Document(
        val id: String,
        val name: String,
        val mimeType: String,
        val size: Long,
    )

    override fun list(source: Source, path: String): List<RemoteEntry> =
        list(App.instance, source, path)

    fun list(context: Context, source: Source, path: String): List<RemoteEntry> {
        val treeUri = Uri.parse(source.url)
        val parentId = findDocumentId(context, treeUri, path)
        return children(context, treeUri, parentId).mapNotNull { document ->
            val isDir = document.mimeType == DocumentsContract.Document.MIME_TYPE_DIR
            val childPath = path.trimEnd('/') + "/" + document.name + if (isDir) "/" else ""
            when {
                isDir -> RemoteEntry(document.name, childPath, true)
                AudioFiles.isAudio(document.name) || CoverFiles.isImage(document.name) ->
                    RemoteEntry(document.name, childPath, false, document.size)
                else -> null
            }
        }.sortedWith(NaturalOrder.entries)
    }

    fun contentUri(context: Context, treeUri: Uri, path: String): Uri {
        val documentId = findDocumentId(context, treeUri, path)
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
    }

    fun rootName(context: Context, treeUri: Uri): String? {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return context.contentResolver.query(documentUri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME))
            } else null
        }
    }

    private fun findDocumentId(context: Context, treeUri: Uri, path: String): String {
        var currentId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            throw IOException("Invalid local folder URI", e)
        }

        val segments = path.split('/').filter { it.isNotEmpty() }
        for (segment in segments) {
            val child = children(context, treeUri, currentId).firstOrNull { it.name == segment }
                ?: throw IOException("Local folder or file not found: $segment")
            currentId = child.id
        }
        return currentId
    }

    private fun children(context: Context, treeUri: Uri, parentId: String): List<Document> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        return try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            Document(
                                id = cursor.getString(idColumn),
                                name = cursor.getString(nameColumn).orEmpty(),
                                mimeType = cursor.getString(mimeColumn).orEmpty(),
                                size = if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) cursor.getLong(sizeColumn) else -1,
                            ),
                        )
                    }
                }
            } ?: throw IOException("Cannot read local folder")
        } catch (e: Exception) {
            if (e is IOException) throw e
            throw IOException("Cannot read local folder", e)
        }
    }
}

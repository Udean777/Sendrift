package id.sendrift.com.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import id.sendrift.com.R
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal suspend fun readClipboardPlainText(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = manager.primaryClip ?: return null
    return withContext(Dispatchers.IO) {
        for (index in 0 until clip.itemCount) {
            val clipItem = clip.getItemAt(index)
            val uri = clipItem.uri
            if (uri != null && clipItem.text == null && clipItem.htmlText == null) {
                val mime = context.contentResolver.getType(uri)?.lowercase()
                if (mime != null && mime.startsWith("image/")) {
                    continue
                }
            }
            val text =
                clipItem.text?.toString()
                    ?: clipItem.coerceToText(context)?.toString()
            if (!text.isNullOrBlank()) {
                return@withContext text
            }
        }
        null
    }
}

internal suspend fun resolveClipboardTransferItem(context: Context): TransferItem? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    val clipItem = clip.getItemAt(0)

    return withContext(Dispatchers.IO) {
        val clipUri = clipItem.uri
        if (clipUri != null) {
            val mime = context.contentResolver.getType(clipUri)?.lowercase()
            if (mime != null && mime.startsWith("image/")) {
                val cached = copyUriToCache(context, clipUri, mime)
                if (cached != null) {
                    return@withContext TransferItem(
                        id = "clip-img-${System.currentTimeMillis()}",
                        fileName = cached.name,
                        mimeType = mime,
                        sizeBytes = cached.length().coerceAtLeast(1L),
                        localUri = Uri.fromFile(cached).toString(),
                        kind = TransferItemKind.MEDIA,
                    )
                }
            }
        }

        val text =
            clipItem
                .coerceToText(context)
                ?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@withContext null

        createTextTransferItem(
            id = "clip-txt-${System.currentTimeMillis()}",
            rawText = text,
        )
    }
}

internal suspend fun resolveTransferItems(
    context: Context,
    uris: List<Uri>,
    kind: TransferItemKind,
): List<TransferItem> =
    withContext(Dispatchers.IO) {
        uris.mapIndexed { index, uri ->
            resolveTransferItem(context, uri, index, kind)
        }
    }

internal suspend fun resolveFolderTransferItems(
    context: Context,
    treeUri: Uri,
): List<TransferItem> =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rootDocId =
            runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return@withContext emptyList()
        val rootName =
            queryDisplayName(resolver, DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId))
                ?.takeIf { it.isNotBlank() }
                ?: "Folder"
        val results = mutableListOf<TransferItem>()
        collectTreeDocuments(
            resolver = resolver,
            treeUri = treeUri,
            parentDocId = rootDocId,
            prefix = rootName,
            out = results,
        )
        results
    }

private fun queryDisplayName(
    resolver: android.content.ContentResolver,
    docUri: Uri,
): String? =
    runCatching {
        resolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

private fun collectTreeDocuments(
    resolver: android.content.ContentResolver,
    treeUri: Uri,
    parentDocId: String,
    prefix: String,
    out: MutableList<TransferItem>,
) {
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection =
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
    try {
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (cursor.moveToNext()) {
                val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                val name = (if (nameCol >= 0) cursor.getString(nameCol) else null)?.takeIf { it.isNotBlank() } ?: continue
                val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null).orEmpty()
                val relPath = "$prefix/$name"
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    collectTreeDocuments(resolver, treeUri, docId, relPath, out)
                } else {
                    val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    out +=
                        TransferItem(
                            id = "tree-${System.currentTimeMillis()}-${out.size}",
                            fileName = name,
                            mimeType = mime.ifBlank { "application/octet-stream" },
                            sizeBytes = size,
                            localUri = docUri.toString(),
                            kind = TransferItemKind.FILE,
                            relativePath = relPath,
                        )
                }
            }
        }
    } catch (_: Exception) {
        // Keep entries collected before the provider became unavailable.
    }
}

internal fun copyTextWithFeedback(
    context: Context,
    text: String,
    onShowMessage: (SendriftMessage) -> Unit,
) {
    val manager = context.getSystemService(ClipboardManager::class.java)
    val copied =
        if (manager != null) {
            runCatching { manager.setPrimaryClip(ClipData.newPlainText("Sendrift", text)) }.isSuccess
        } else {
            false
        }
    if (!copied) {
        onShowMessage(SendriftMessage(context.getString(R.string.clipboard_copy_failed), SendriftMessageTone.ERROR))
    } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        onShowMessage(SendriftMessage(context.getString(R.string.clipboard_copied), SendriftMessageTone.SUCCESS))
    }
}

internal fun openUriExternal(
    context: Context,
    rawUri: String,
    mimeType: String,
): Boolean =
    runCatching {
        val parsed = rawUri.toUri()
        val intent =
            if (isSafeHttpLink(rawUri)) {
                Intent(Intent.ACTION_VIEW, parsed)
            } else {
                require(parsed.scheme in setOf("content", "file")) { "Unsupported URI scheme" }
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(parsed, mimeType.ifBlank { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

private fun copyUriToCache(
    context: Context,
    uri: Uri,
    mimeType: String,
): File? =
    runCatching {
        val ext =
            MimeTypeMap
                .getSingleton()
                .getExtensionFromMimeType(mimeType)
                ?.takeIf { it.isNotBlank() }
                ?: "png"
        val outFile = File(context.cacheDir, "clipboard_${System.currentTimeMillis()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            outFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: return null
        outFile.takeIf { it.exists() && it.length() > 0L }
    }.getOrNull()

private fun resolveTransferItem(
    context: Context,
    uri: Uri,
    index: Int,
    kind: TransferItemKind,
): TransferItem {
    val resolver = context.contentResolver
    var fileName = "sendrift_file_${index + 1}"
    var sizeBytes = 0L

    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0) {
                cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
            }
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
            }
        }
    }

    if (sizeBytes <= 0L) {
        sizeBytes =
            runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length.takeIf { it > 0L } ?: 0L
                } ?: 0L
            }.getOrDefault(0L)
    }

    val mimeType = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
    return TransferItem(
        id = "uri-${System.currentTimeMillis()}-$index",
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        localUri = uri.toString(),
        kind = kind,
    )
}

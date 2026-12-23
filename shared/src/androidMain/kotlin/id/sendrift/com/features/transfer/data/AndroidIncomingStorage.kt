package id.sendrift.com.features.transfer.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.sanitizeReceivedFileName
import id.sendrift.com.features.transfer.domain.sanitizeRelativePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID

internal class AndroidIncomingStorage(
    private val context: Context,
) : PlatformTransferStorage {
    override suspend fun openOutgoingReader(item: TransferItem): OutgoingItemReader =
        withContext(Dispatchers.IO) {
            val uri =
                item.localUri?.takeIf { it.isNotBlank() }?.let(Uri::parse)
                    ?: throw IllegalStateException("Missing file source for ${item.fileName}")
            val stream =
                context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot read file ${item.fileName}")
            object : OutgoingItemReader {
                override suspend fun readChunk(
                    buffer: ByteArray,
                    maxBytes: Int,
                ): Int = withContext(Dispatchers.IO) { stream.read(buffer, 0, maxBytes) }

                override suspend fun close() {
                    withContext(Dispatchers.IO) {
                        runCatching { stream.close() }
                    }
                }
            }
        }

    override suspend fun openIncomingTarget(item: TransferItem): IncomingItemTarget =
        withContext(Dispatchers.IO) {
            val cleanRel = sanitizeRelativePath(item.relativePath)
            val subDir = cleanRel?.substringBeforeLast('/', "")?.takeIf { it.isNotBlank() }
            val safeName = sanitizeReceivedFileName(cleanRel?.substringAfterLast('/') ?: item.fileName)
            val normalizedMime = item.mimeType.ifBlank { "application/octet-stream" }.lowercase()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                openMediaStoreTarget(safeName, normalizedMime, subDir)
            } else {
                openLegacyFileTarget(safeName, subDir)
            }
        }

    private fun openMediaStoreTarget(
        safeName: String,
        normalizedMime: String,
        subDir: String?,
    ): IncomingItemTarget {
        val resolver = context.contentResolver
        val (collectionUri, baseDir) =
            when {
                normalizedMime in GALLERY_IMAGE_MIMES ->
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/Sendrift"

                normalizedMime in GALLERY_VIDEO_MIMES ->
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/Sendrift"

                else ->
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/Sendrift"
            }
        val relativeDir = if (subDir != null) "$baseDir/$subDir" else baseDir
        val fallbackDir =
            if (subDir != null) {
                "${Environment.DIRECTORY_DOWNLOADS}/Sendrift/$subDir"
            } else {
                "${Environment.DIRECTORY_DOWNLOADS}/Sendrift"
            }

        // MediaStore may reuse a pending row when the same path is inserted before either receive commits.
        val stagingName = "sendrift-${UUID.randomUUID()}"
        val insertedUri =
            runCatching {
                val values =
                    ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, stagingName)
                        put(MediaStore.MediaColumns.MIME_TYPE, normalizedMime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                resolver.insert(collectionUri, values)
            }.getOrNull()
                ?: run {
                    val fallbackValues =
                        ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, stagingName)
                            put(MediaStore.MediaColumns.MIME_TYPE, normalizedMime)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, fallbackDir)
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                    resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, fallbackValues)
                }
                ?: throw IllegalStateException("Unable to create MediaStore download for $safeName")

        val out =
            try {
                checkNotNull(resolver.openOutputStream(insertedUri)) { "Unable to open output stream for $safeName" }
            } catch (failure: Exception) {
                val ignoredDeleteResult = runCatching { resolver.delete(insertedUri, null, null) }
                throw failure
            }
        val buffered = BufferedOutputStream(out, WRITE_BUFFER_BYTES)
        return object : IncomingItemTarget {
            override suspend fun writeChunk(bytes: ByteArray) {
                withContext(Dispatchers.IO) { buffered.write(bytes) }
            }

            override suspend fun commit(): IncomingTargetResult =
                withContext(Dispatchers.IO) {
                    buffered.flush()
                    buffered.close()
                    mediaStorePublishMutex.withLock {
                        val doneValues =
                            ContentValues().apply {
                                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                                put(MediaStore.MediaColumns.IS_PENDING, 0)
                            }
                        check(resolver.update(insertedUri, doneValues, null, null) == 1) {
                            "Unable to publish MediaStore download for $safeName"
                        }
                        val displayName = MediaStore.MediaColumns.DISPLAY_NAME
                        val publishedName =
                            resolver.query(insertedUri, arrayOf(displayName), null, null, null)?.use { rows ->
                                if (rows.moveToFirst()) rows.getString(0) else null
                            }
                        IncomingTargetResult(savedUri = insertedUri.toString(), savedFileName = publishedName)
                    }
                }

            override suspend fun abort() {
                withContext(Dispatchers.IO) {
                    val ignoredCloseResult = runCatching { buffered.close() }
                    runCatching { resolver.delete(insertedUri, null, null) }
                }
            }
        }
    }

    private fun openLegacyFileTarget(
        safeName: String,
        subDir: String?,
    ): IncomingItemTarget {
        val folderPath = if (subDir != null) "Sendrift/$subDir" else "Sendrift"
        val dir =
            File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                folderPath,
            )
        dir.mkdirs()
        val destFile = reserveUniqueFile(dir, safeName)
        val stream: OutputStream =
            try {
                BufferedOutputStream(FileOutputStream(destFile), WRITE_BUFFER_BYTES)
            } catch (failure: Exception) {
                val ignoredDeleteResult = runCatching { destFile.delete() }
                throw failure
            }
        return object : IncomingItemTarget {
            override suspend fun writeChunk(bytes: ByteArray) {
                withContext(Dispatchers.IO) { stream.write(bytes) }
            }

            override suspend fun commit(): IncomingTargetResult =
                withContext(Dispatchers.IO) {
                    stream.flush()
                    stream.close()
                    IncomingTargetResult(
                        savedUri = Uri.fromFile(destFile).toString(),
                        savedFileName = destFile.name,
                    )
                }

            override suspend fun abort() {
                withContext(Dispatchers.IO) {
                    val ignoredCloseResult = runCatching { stream.close() }
                    runCatching { destFile.delete() }
                }
            }
        }
    }

    private fun reserveUniqueFile(
        dir: File,
        fileName: String,
    ): File {
        val candidate = File(dir, fileName)
        if (candidate.createNewFile()) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var index = 1
        while (true) {
            val nextName = if (ext.isNotEmpty()) "$base ($index).$ext" else "$base ($index)"
            val file = File(dir, nextName)
            if (file.createNewFile()) return file
            index++
        }
    }

    private companion object {
        val mediaStorePublishMutex = Mutex()

        const val WRITE_BUFFER_BYTES = 256 * 1024

        val GALLERY_IMAGE_MIMES =
            setOf(
                "image/jpeg",
                "image/jpg",
                "image/png",
                "image/webp",
                "image/gif",
                "image/heic",
                "image/heif",
            )

        val GALLERY_VIDEO_MIMES =
            setOf(
                "video/mp4",
                "video/quicktime",
                "video/webm",
                "video/x-matroska",
                "video/3gpp",
            )
    }
}

package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.sanitizeRelativePath
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.closeFile
import platform.Foundation.create
import platform.Foundation.fileHandleForReadingFromURL
import platform.Foundation.fileHandleForWritingToURL
import platform.Foundation.readDataOfLength
import platform.Foundation.writeData
import platform.posix.memcpy
import kotlin.math.min

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosIncomingStorage : PlatformTransferStorage {
    override suspend fun openOutgoingReader(item: TransferItem): OutgoingItemReader {
        val fileUrl =
            item.localUri?.takeIf { it.isNotBlank() }?.let { NSURL.URLWithString(it) }
                ?: throw IllegalStateException("Missing file source for ${item.fileName}")
        val accessed = fileUrl.startAccessingSecurityScopedResource()
        val handle =
            try {
                NSFileHandle.fileHandleForReadingFromURL(fileUrl, null)
                    ?: throw IllegalStateException("Cannot open file ${item.fileName}")
            } catch (failure: Throwable) {
                if (accessed) {
                    fileUrl.stopAccessingSecurityScopedResource()
                }
                throw failure
            }
        return object : OutgoingItemReader {
            override suspend fun readChunk(
                buffer: ByteArray,
                maxBytes: Int,
            ): Int =
                withContext(Dispatchers.Default) {
                    val data = handle.readDataOfLength(maxBytes.toULong())
                    val len = min(data.length.toInt(), maxBytes)
                    if (len <= 0) return@withContext -1
                    val src = data.bytes ?: return@withContext -1
                    buffer.usePinned { pinned ->
                        memcpy(pinned.addressOf(0), src, len.toULong())
                    }
                    len
                }

            override suspend fun close() {
                withContext(Dispatchers.Default) {
                    val ignoredCloseResult = runCatching { handle.closeFile() }
                    if (accessed) {
                        fileUrl.stopAccessingSecurityScopedResource()
                    }
                }
            }
        }
    }

    override suspend fun openIncomingTarget(item: TransferItem): IncomingItemTarget {
        val cleanRel = sanitizeRelativePath(item.relativePath)
        val subDir = cleanRel?.substringBeforeLast('/', "")?.takeIf { it.isNotBlank() }
        val safeName = sanitizeReceivedFileName(cleanRel?.substringAfterLast('/') ?: item.fileName)
        val manager = NSFileManager.defaultManager
        val docs =
            manager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).firstOrNull() as? NSURL
                ?: throw IllegalStateException("Documents directory unavailable")
        val sendriftDir =
            checkNotNull(docs.URLByAppendingPathComponent("Sendrift", isDirectory = true)) {
                "Unable to resolve Sendrift directory"
            }
        val targetDir =
            if (subDir != null) {
                checkNotNull(sendriftDir.URLByAppendingPathComponent(subDir, isDirectory = true)) {
                    "Unable to resolve folder directory"
                }
            } else {
                sendriftDir
            }
        check(
            manager.createDirectoryAtURL(
                targetDir,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            ),
        ) { "Unable to create Sendrift directory" }
        val destUrl = resolveUniqueUrl(manager, targetDir, safeName)
        val destPath = checkNotNull(destUrl.path) { "Resolved destination path unavailable for $safeName" }
        check(manager.createFileAtPath(destPath, contents = null, attributes = null)) {
            "Unable to create destination file: $safeName"
        }
        val handle =
            NSFileHandle.fileHandleForWritingToURL(destUrl, null)
                ?: throw IllegalStateException("Cannot open file for writing: $safeName")

        return object : IncomingItemTarget {
            override suspend fun writeChunk(bytes: ByteArray) {
                withContext(Dispatchers.Default) {
                    handle.writeData(bytes.toNSData())
                }
            }

            override suspend fun commit(): IncomingTargetResult =
                withContext(Dispatchers.Default) {
                    handle.closeFile()
                    IncomingTargetResult(
                        savedUri = destUrl.absoluteString,
                        savedFileName = destUrl.lastPathComponent ?: safeName,
                    )
                }

            override suspend fun abort() {
                withContext(Dispatchers.Default) {
                    val ignoredCloseResult = runCatching { handle.closeFile() }
                    runCatching { manager.removeItemAtURL(destUrl, null) }
                }
            }
        }
    }

    private fun resolveUniqueUrl(
        manager: NSFileManager,
        dir: NSURL,
        fileName: String,
    ): NSURL {
        val candidate =
            checkNotNull(dir.URLByAppendingPathComponent(fileName)) {
                "Unable to resolve file URL for $fileName"
            }
        val candidatePath = candidate.path
        if (candidatePath != null && !manager.fileExistsAtPath(candidatePath)) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var index = 1
        while (true) {
            val nextName = if (ext.isNotEmpty()) "$base ($index).$ext" else "$base ($index)"
            val nextUrl =
                checkNotNull(dir.URLByAppendingPathComponent(nextName)) {
                    "Unable to resolve unique file URL for $nextName"
                }
            val nextPath = nextUrl.path
            if (nextPath != null && !manager.fileExistsAtPath(nextPath)) return nextUrl
            index++
        }
    }

    private fun ByteArray.toNSData(): NSData =
        usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
        }
}

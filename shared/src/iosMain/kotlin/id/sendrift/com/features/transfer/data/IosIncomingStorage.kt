package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.sanitizeReceivedFileName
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
import platform.posix.EEXIST
import platform.posix.O_CREAT
import platform.posix.O_EXCL
import platform.posix.O_WRONLY
import platform.posix.S_IRUSR
import platform.posix.S_IWUSR
import platform.posix.close
import platform.posix.errno
import platform.posix.memcpy
import platform.posix.open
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
        val destUrl = reserveUniqueUrl(targetDir, safeName)
        val handle =
            NSFileHandle.fileHandleForWritingToURL(destUrl, null) ?: run {
                val ignoredDeleteResult = runCatching { manager.removeItemAtURL(destUrl, null) }
                throw IllegalStateException("Cannot open file for writing: $safeName")
            }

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

    private fun reserveUniqueUrl(
        dir: NSURL,
        fileName: String,
    ): NSURL {
        val dot = fileName.lastIndexOf('.').takeIf { it > 0 } ?: fileName.length
        val base = fileName.substring(0, dot)
        val extension = fileName.substring(dot)
        var index = 0
        while (true) {
            val suffix = if (index == 0) "" else " ($index)"
            val candidate = checkNotNull(dir.URLByAppendingPathComponent("$base$suffix$extension"))
            val path = checkNotNull(candidate.path)
            val descriptor = open(path, O_CREAT or O_EXCL or O_WRONLY, S_IRUSR or S_IWUSR)
            if (descriptor >= 0) {
                val ignoredCloseResult = close(descriptor)
                return candidate
            }
            check(errno == EEXIST) { "Unable to reserve destination file: $fileName" }
            index++
        }
    }

    private fun ByteArray.toNSData(): NSData =
        usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
        }
}

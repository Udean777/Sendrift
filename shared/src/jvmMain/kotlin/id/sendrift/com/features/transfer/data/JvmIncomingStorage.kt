package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.sanitizeRelativePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

internal class JvmIncomingStorage(
    private val downloadsDirectory: Path,
) : PlatformTransferStorage {
    override suspend fun openOutgoingReader(item: TransferItem): OutgoingItemReader {
        val stream =
            withContext(Dispatchers.IO) {
                Files.newInputStream(Path.of(URI.create(requireNotNull(item.localUri)))).buffered()
            }
        return object : OutgoingItemReader {
            override suspend fun readChunk(
                buffer: ByteArray,
                maxBytes: Int,
            ): Int = runInterruptible { stream.read(buffer, 0, maxBytes) }

            override suspend fun close() {
                val ignoredStreamCloseResult = runCatching { stream.close() }
            }
        }
    }

    override suspend fun openIncomingTarget(item: TransferItem): IncomingItemTarget {
        val cleanRel = sanitizeRelativePath(item.relativePath)
        val subDir = cleanRel?.substringBeforeLast('/', "")?.takeIf { it.isNotBlank() }
        val targetDir =
            if (subDir != null) {
                downloadsDirectory.resolve(subDir).also { dir ->
                    withContext(Dispatchers.IO) { Files.createDirectories(dir) }
                }
            } else {
                downloadsDirectory
            }
        val leafName = cleanRel?.substringAfterLast('/') ?: item.fileName
        val file = JvmReceivedFile(targetDir, leafName)
        return object : IncomingItemTarget {
            override suspend fun writeChunk(bytes: ByteArray) {
                runInterruptible { file.output.write(bytes) }
            }

            override suspend fun commit(): IncomingTargetResult {
                val path = runInterruptible { file.commit() }
                return IncomingTargetResult(
                    savedUri = path.toUri().toString(),
                    savedFileName = path.fileName.toString(),
                )
            }

            override suspend fun abort() {
                val ignoredFileCloseResult = runCatching { file.close() }
            }
        }
    }
}

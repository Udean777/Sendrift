package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.sanitizeReceivedFileName
import java.io.Closeable
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

internal class JvmReceivedFile(
    private val directory: Path,
    name: String,
) : Closeable {
    private val safeName = sanitizeReceivedFileName(name)
    private val temporary: Path
    val output: OutputStream

    init {
        Files.createDirectories(directory)
        temporary = Files.createTempFile(directory, ".sendrift-", ".part")
        try {
            output = Files.newOutputStream(temporary).buffered()
        } catch (failure: Throwable) {
            Files.deleteIfExists(temporary)
            throw failure
        }
    }

    fun commit(): Path {
        output.close()
        val filename = safeName.trimEnd(' ', '.')
        val dot = filename.lastIndexOf('.').takeIf { it > 0 } ?: filename.length
        val stem = filename.substring(0, dot)
        val extension = filename.substring(dot)
        val safeStem =
            if (stem.substringBefore('.').trimEnd().uppercase() in RESERVED_NAMES) "_$stem" else stem
        synchronized(commitLock) {
            var index = 0
            while (true) {
                val suffix = if (index == 0) "" else " ($index)"
                val candidate = resolveInsideDirectory("$safeStem$suffix$extension")
                try {
                    Files.createFile(candidate)
                } catch (_: FileAlreadyExistsException) {
                    index++
                    continue
                }
                try {
                    return Files.move(temporary, candidate, StandardCopyOption.REPLACE_EXISTING)
                } catch (failure: Exception) {
                    Files.deleteIfExists(candidate)
                    throw failure
                }
            }
        }
    }

    /** Resolves a file name inside [directory] and fails closed if the result escapes it. */
    private fun resolveInsideDirectory(fileName: String): Path {
        val root = directory.toAbsolutePath().normalize()
        val candidate = root.resolve(fileName).normalize()
        require(candidate.startsWith(root)) { "Resolved path escapes the download directory" }
        return candidate
    }

    override fun close() {
        try {
            output.close()
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private companion object {
        val commitLock = Any()

        val RESERVED_NAMES =
            setOf("CON", "PRN", "AUX", "NUL") +
                "123456789¹²³".flatMap { listOf("COM$it", "LPT$it") }
    }
}

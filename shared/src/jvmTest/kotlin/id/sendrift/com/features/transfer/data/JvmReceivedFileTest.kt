package id.sendrift.com.features.transfer.data

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JvmReceivedFileTest {
    @Test
    fun absoluteFileNameIsWrittenInsideTheDownloadDirectory() {
        val directory = Files.createTempDirectory("sendrift-received")

        val committed = commitFile(directory, "/etc/passwd")

        assertEquals(directory.toAbsolutePath().normalize(), committed.parent)
        assertEquals("passwd", committed.name)
    }

    @Test
    fun traversalSegmentsAreStrippedBeforeWriting() {
        val directory = Files.createTempDirectory("sendrift-received")

        val committed = commitFile(directory, "../../etc/secret.txt")

        assertEquals("secret.txt", committed.name)
        assertEquals(directory.toAbsolutePath().normalize(), committed.parent)
    }

    @Test
    fun windowsPathIsReducedToItsLeafName() {
        val directory = Files.createTempDirectory("sendrift-received")

        val committed = commitFile(directory, "C:\\Users\\test\\photo.jpg")

        assertEquals("photo.jpg", committed.name)
    }

    @Test
    fun blankAndDotNamesFallBackToASafeDefault() {
        assertEquals("sendrift_file", commitFile(Files.createTempDirectory("sendrift-received"), "   ").name)
        assertEquals("sendrift_file", commitFile(Files.createTempDirectory("sendrift-received"), "..").name)
    }

    @Test
    fun duplicateNamesGetAUniqueSuffix() {
        val directory = Files.createTempDirectory("sendrift-received")

        val first = commitFile(directory, "report.pdf", "first content")
        val second = commitFile(directory, "report.pdf", "second content")

        assertEquals("report.pdf", first.name)
        assertEquals("report (1).pdf", second.name)
        assertTrue(first.exists())
        assertTrue(second.exists())
        assertEquals("first content", Files.readString(first))
        assertEquals("second content", Files.readString(second))
    }

    @Test
    fun concurrentCommitsPreserveBothFiles() {
        val directory = Files.createTempDirectory("sendrift-concurrent")
        val barrier = CyclicBarrier(2)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val commits =
                listOf("first", "second").associateWith { content ->
                    executor.submit<Path> {
                        JvmReceivedFile(directory, "report.pdf").use { file ->
                            file.output.write(content.toByteArray())
                            barrier.await(5, TimeUnit.SECONDS)
                            file.commit()
                        }
                    }
                }
            val paths = commits.mapValues { (_, result) -> result.get(5, TimeUnit.SECONDS) }
            assertEquals(setOf("report.pdf", "report (1).pdf"), paths.values.map { it.name }.toSet())
            paths.forEach { (content, path) -> assertEquals(content, Files.readString(path)) }
        } finally {
            val ignoredShutdown = executor.shutdownNow()
            val ignoredCleanup = directory.toFile().deleteRecursively()
        }
    }

    private fun commitFile(
        directory: Path,
        fileName: String,
        content: String = "payload",
    ): Path {
        val file = JvmReceivedFile(directory, fileName)
        file.output.write(content.toByteArray())
        return file.commit().also { file.close() }
    }
}

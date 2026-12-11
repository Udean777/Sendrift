package id.sendrift.com.features.transfer.data

import java.nio.file.Files
import java.nio.file.Path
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

        val first = commitFile(directory, "report.pdf")
        val second = commitFile(directory, "report.pdf")

        assertEquals("report.pdf", first.name)
        assertEquals("report (1).pdf", second.name)
        assertTrue(first.exists())
        assertTrue(second.exists())
    }

    private fun commitFile(
        directory: Path,
        fileName: String,
    ): Path {
        val file = JvmReceivedFile(directory, fileName)
        file.output.write("payload".toByteArray())
        return file.commit().also { file.close() }
    }
}

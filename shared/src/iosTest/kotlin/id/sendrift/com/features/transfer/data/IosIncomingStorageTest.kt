package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.TransferItem
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDomainMask
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class IosIncomingStorageTest {
    @Test
    fun concurrentSameNameTargetsKeepIndependentFilesWhenOneIsAborted() =
        runTest {
            val fileManager = NSFileManager.defaultManager
            val documents =
                fileManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL
            val folder = "storage-test-${NSUUID().UUIDString}"
            val directory = checkNotNull(documents.URLByAppendingPathComponent("Sendrift/$folder"))
            val item = TransferItem("file", "report.bin", "application/octet-stream", 1L, relativePath = "$folder/report.bin")
            val storage = IosIncomingStorage()
            try {
                val targets = List(2) { async(Dispatchers.Default) { storage.openIncomingTarget(item) } }.awaitAll()
                targets[0].writeChunk(byteArrayOf(1))
                targets[1].writeChunk(byteArrayOf(2, 3))
                val saved = targets[0].commit()
                val discarded = if (saved.savedFileName == "report.bin") "report (1).bin" else "report.bin"
                val retainedPath = checkNotNull(NSURL.URLWithString(checkNotNull(saved.savedUri))?.path)
                val discardedPath = checkNotNull(directory.URLByAppendingPathComponent(discarded)?.path)

                assertTrue(fileManager.fileExistsAtPath(discardedPath))
                targets[1].abort()
                assertFalse(fileManager.fileExistsAtPath(discardedPath))
                assertTrue(fileManager.fileExistsAtPath(retainedPath))
                val reader = storage.openOutgoingReader(item.copy(localUri = saved.savedUri))
                try {
                    val buffer = ByteArray(2)
                    assertEquals(1, reader.readChunk(buffer, buffer.size))
                    assertEquals(1.toByte(), buffer[0])
                } finally {
                    reader.close()
                }
            } finally {
                val ignoredCleanup = fileManager.removeItemAtURL(directory, null)
            }
        }
}

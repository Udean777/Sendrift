package id.sendrift.com.features.transfer.data

import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import id.sendrift.com.features.transfer.domain.TransferItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AndroidIncomingStorageTest {
    @Test
    fun concurrentSameNameTargetsKeepIndependentRowsWhenOneIsAborted() =
        runTest {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val resolver = context.contentResolver
            val folder = "storage-test-${UUID.randomUUID()}"
            val item = TransferItem("file", "report.bin", "application/octet-stream", 1L, relativePath = "$folder/report.bin")
            val storage = AndroidIncomingStorage(context)
            val targets = List(3) { async { storage.openIncomingTarget(item) } }.awaitAll()
            try {
                targets.forEachIndexed { index, target -> target.writeChunk(byteArrayOf(index.toByte())) }
                val saved = targets.take(2).map { async { it.commit() } }.awaitAll()
                targets[2].abort()

                assertNotEquals(saved[0].savedUri, saved[1].savedUri)
                assertNotEquals(saved[0].savedFileName, saved[1].savedFileName)
                assertTrue(saved.any { it.savedFileName == "report.bin" })
                saved.forEachIndexed { index, result ->
                    val uri = Uri.parse(checkNotNull(result.savedUri))
                    assertContentEquals(byteArrayOf(index.toByte()), resolver.openInputStream(uri)?.use { it.readBytes() })
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val pendingColumn = MediaStore.MediaColumns.IS_PENDING
                    val pathColumn = MediaStore.MediaColumns.RELATIVE_PATH
                    resolver
                        .query(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            arrayOf(pendingColumn),
                            "$pathColumn = ?",
                            arrayOf("Download/Sendrift/$folder/"),
                            null,
                        ).use { rows ->
                            checkNotNull(rows)
                            assertEquals(2, rows.count)
                            while (rows.moveToNext()) assertEquals(0, rows.getInt(0))
                        }
                }
            } finally {
                targets.forEach { it.abort() }
            }
        }
}

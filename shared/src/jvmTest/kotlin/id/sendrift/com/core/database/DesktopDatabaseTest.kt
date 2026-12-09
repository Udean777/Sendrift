package id.sendrift.com.core.database

import id.sendrift.com.features.transfer.data.SqlDelightTransferHistoryRepository
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.DeviceOS
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopDatabaseTest {
    @Test
    fun historySurvivesReopeningTheUserDatabase() =
        runTest {
            val directory = Files.createTempDirectory("sendrift-history-")
            try {
                val factory = DatabaseDriverFactory(directory)
                val record =
                    TransferHistoryRecord(
                        id = "transfer-file",
                        sessionId = "transfer",
                        peerId = "peer",
                        peerName = "Desktop",
                        peerOs = DeviceOS.MACOS,
                        fileName = "example.txt",
                        mimeType = "text/plain",
                        sizeBytes = 5,
                        status = TransferRecordStatus.COMPLETED,
                        isIncoming = true,
                        durationMs = 10,
                        createdAt = 20,
                    )
                factory.createDriver().use { driver ->
                    SqlDelightTransferHistoryRepository(SendriftDatabase(driver)).save(record)
                }
                factory.createDriver().use { driver ->
                    val repository = SqlDelightTransferHistoryRepository(SendriftDatabase(driver))
                    assertEquals(listOf(record), repository.observeAll().first())
                }
            } finally {
                directory.toFile().deleteRecursively()
            }
        }
}

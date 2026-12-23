package id.sendrift.com.core.database

import id.sendrift.com.features.transfer.data.history.SqlDelightTransferHistoryRepository
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.presentation.groupHistoryRecords
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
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

    @Test
    fun existingHistoryKeepsItsOrderAndGroupsWhenARecordIsDeleted() =
        runTest {
            val directory = Files.createTempDirectory("sendrift-existing-history-")
            try {
                val factory = DatabaseDriverFactory(directory)
                factory.createDriver().use { driver ->
                    // Seed the existing storage representation independently of the repository mapper.
                    driver.execute(
                        identifier = null,
                        sql =
                            """
                            INSERT INTO transfer_history (
                                id, session_id, peer_id, peer_name, peer_os, file_name, mime_type,
                                size_bytes, status, is_incoming, duration_ms, created_at, relative_path, folder_name
                            ) VALUES
                                ('first', 'folder', 'peer', 'Desktop', 'MACOS', 'a.txt', 'text/plain',
                                 5, 'COMPLETED', 1, 8, 10, 'docs/a.txt', 'docs'),
                                ('failed', 'single', 'peer', 'Desktop', 'MACOS', 'retry.txt', 'text/plain',
                                 3, 'FAILED', 0, 2, 20, NULL, NULL),
                                ('last', 'folder', 'peer', 'Desktop', 'MACOS', 'b.txt', 'text/plain',
                                 7, 'COMPLETED', 1, 9, 30, 'docs/b.txt', 'docs')
                            """.trimIndent(),
                        parameters = 0,
                    )
                }
                factory.createDriver().use { driver ->
                    val repository = SqlDelightTransferHistoryRepository(SendriftDatabase(driver))
                    val observedIds = mutableListOf<List<String>>()
                    repository.observeAll().take(2).collect { records ->
                        observedIds.add(records.map { it.id })
                        if (observedIds.size == 1) {
                            val (folder, failed) = groupHistoryRecords(records)
                            assertEquals("docs", folder.title)
                            assertEquals(12L, folder.totalBytes)
                            assertEquals(30L, folder.createdAt)
                            assertEquals(9L, folder.durationMs)
                            assertEquals(listOf("docs/b.txt", "docs/a.txt"), folder.items.map { it.relativePath })
                            assertEquals(TransferRecordStatus.COMPLETED, folder.status)
                            assertEquals(TransferRecordStatus.FAILED, failed.status)
                            assertEquals("retry.txt", failed.title)
                            repository.deleteById("last")
                        }
                    }
                    assertEquals(listOf(listOf("last", "failed", "first"), listOf("failed", "first")), observedIds)
                }
            } finally {
                directory.toFile().deleteRecursively()
            }
        }
}

package id.sendrift.com.features.transfer.data.sync

import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.core.database.SendriftDatabase
import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.application.sync.PendingSyncOperation
import id.sendrift.com.features.transfer.application.sync.SendriftSyncApi
import id.sendrift.com.features.transfer.application.sync.SyncHistoryRecord
import id.sendrift.com.features.transfer.application.sync.SyncOperationType
import id.sendrift.com.features.transfer.application.sync.SyncPushResult
import id.sendrift.com.features.transfer.application.sync.SyncResult
import id.sendrift.com.features.transfer.data.history.SqlDelightTransferHistoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlDelightPendingSyncQueueTest {
    @Test
    fun existingOperationsSurviveFailureAndAreRemovedAfterSuccessfulRetry() =
        runTest {
            val directory = Files.createTempDirectory("sendrift-pending-sync-")
            try {
                val factory = DatabaseDriverFactory(directory)
                val payload =
                    """
                    {"id":"history-1","sessionId":"session-1","peerId":"peer-1",
                    "peerName":"Desktop","peerOs":"MACOS","fileName":"legacy.txt","mimeType":"text/plain",
                    "sizeBytes":5,"status":"COMPLETED","isIncoming":false,"durationMs":10,"createdAt":20,
                    "updatedAt":30,"itemKind":"TEXT","textContent":"hello"}
                    """.trimIndent()
                factory.createDriver().use { driver ->
                    val queries = SendriftDatabase(driver).sendriftDatabaseQueries
                    queries.enqueueSyncOp("upsert-1", "history-1", "UPSERT", payload, 30, 2, "previous failure")
                    queries.enqueueSyncOp("delete-2", "history-2", "DELETE", null, 40, 0, null)
                }
                val attempts = mutableListOf<List<PendingSyncOperation>>()
                val api =
                    object : SendriftSyncApi {
                        override suspend fun pushOperations(operations: List<PendingSyncOperation>): SyncPushResult {
                            attempts.add(operations)
                            if (attempts.size == 1) error("temporarily offline")
                            return SyncPushResult(acceptedOperationIds = operations.map { it.operationId })
                        }

                        override suspend fun fetchHistorySince(sinceTimestampMs: Long): List<SyncHistoryRecord> = emptyList()
                    }
                factory.createDriver().use { driver ->
                    val database = SendriftDatabase(driver)
                    val queue = SqlDelightPendingSyncQueue(database)
                    val engine = OfflineSyncEngine(SqlDelightTransferHistoryRepository(database), queue, api)
                    val failure = assertIs<SyncResult.Failed>(engine.sync())
                    assertEquals(2, failure.pendingCount)
                    val operations = database.sendriftDatabaseQueries.selectPendingSyncOps().executeAsList()
                    assertEquals(payload, operations.first().payload_json)
                }
                factory.createDriver().use { driver ->
                    val database = SendriftDatabase(driver)
                    val queue = SqlDelightPendingSyncQueue(database)
                    val engine = OfflineSyncEngine(SqlDelightTransferHistoryRepository(database), queue, api)
                    val result = assertIs<SyncResult.Success>(engine.sync())

                    val (upsert, delete) = attempts.last()
                    assertEquals(listOf("upsert-1", "delete-2"), attempts.first().map { it.operationId })
                    assertEquals(attempts.first().map { it.operationId }, attempts.last().map { it.operationId })
                    assertEquals(SyncOperationType.UPSERT, upsert.type)
                    assertEquals(3, upsert.retryCount)
                    assertEquals("temporarily offline", upsert.lastError)
                    assertEquals("legacy.txt", upsert.payload?.fileName)
                    assertEquals("hello", upsert.payload?.textContent)
                    assertEquals(SyncOperationType.DELETE, delete.type)
                    assertEquals(1, delete.retryCount)
                    assertNull(delete.payload)
                    assertEquals(2, result.pushedCount)
                    assertTrue(queue.listPending().isEmpty())
                    assertEquals(0L, queue.observePendingCount().first())
                }
            } finally {
                directory.toFile().deleteRecursively()
            }
        }
}

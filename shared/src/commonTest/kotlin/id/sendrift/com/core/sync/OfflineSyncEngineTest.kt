package id.sendrift.com.core.sync

import id.sendrift.com.core.network.DefaultSendriftJson
import id.sendrift.com.core.network.InMemoryTokenProvider
import id.sendrift.com.core.network.KtorSendriftSyncApi
import id.sendrift.com.core.network.RetryPolicy
import id.sendrift.com.core.network.SyncConflictDto
import id.sendrift.com.core.network.SyncOperationType
import id.sendrift.com.core.network.SyncPushRequest
import id.sendrift.com.core.network.SyncPushResponse
import id.sendrift.com.core.network.TransferHistoryDto
import id.sendrift.com.core.network.createSendriftHttpClient
import id.sendrift.com.core.network.toDto
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferHistoryRepository
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.DeviceOS
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OfflineSyncEngineTest {
    private class FakeTransferHistoryRepository : TransferHistoryRepository {
        private val records = MutableStateFlow<Map<String, TransferHistoryRecord>>(emptyMap())

        override fun observeAll(): Flow<List<TransferHistoryRecord>> = records.map { it.values.sortedByDescending { r -> r.createdAt } }

        override fun observeByStatus(status: TransferRecordStatus): Flow<List<TransferHistoryRecord>> =
            observeAll().map { list -> list.filter { it.status == status } }

        override fun search(query: String): Flow<List<TransferHistoryRecord>> =
            observeAll().map { list ->
                list.filter {
                    it.peerName.contains(query, ignoreCase = true) ||
                        it.fileName.contains(query, ignoreCase = true)
                }
            }

        override suspend fun save(record: TransferHistoryRecord) {
            records.value = records.value + (record.id to record)
        }

        override suspend fun deleteById(id: String) {
            records.value = records.value - id
        }

        override suspend fun clearAll() {
            records.value = emptyMap()
        }

        fun snapshot(): Map<String, TransferHistoryRecord> = records.value
    }

    private fun sampleRecord(
        id: String = "rec-1",
        fileName: String = "video.mp4",
        status: TransferRecordStatus = TransferRecordStatus.COMPLETED,
        createdAt: Long = 1_000L,
    ) = TransferHistoryRecord(
        id = id,
        sessionId = "tx-1",
        peerId = "peer-1",
        peerName = "MacBook Pro",
        peerOs = DeviceOS.MACOS,
        fileName = fileName,
        mimeType = "video/mp4",
        sizeBytes = 5_000_000L,
        status = status,
        isIncoming = false,
        durationMs = 450L,
        createdAt = createdAt,
    )

    @Test
    fun `optimistic save persists locally then pushes and pulls on sync`() =
        runTest {
            val repo = FakeTransferHistoryRepository()
            val queue = InMemoryPendingSyncQueue()
            val remoteOnly = sampleRecord(id = "rec-remote", fileName = "deck.pdf", createdAt = 2_000L)
            var capturedPush: SyncPushRequest? = null

            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/v1/transfers/sync" -> {
                            val bodyText = request.body.toByteArray().decodeToString()
                            val decoded = DefaultSendriftJson.decodeFromString<SyncPushRequest>(bodyText)
                            capturedPush = decoded
                            val response =
                                SyncPushResponse(
                                    acceptedOperationIds = decoded.operations.map { it.operationId },
                                    serverTimestampMs = 3_000L,
                                )
                            respond(
                                content = DefaultSendriftJson.encodeToString(response),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }

                        "/v1/transfers/history" -> {
                            respond(
                                content = DefaultSendriftJson.encodeToString(listOf(remoteOnly.toDto())),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }

                        else -> respond("not found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider("token-1"),
                    delayFn = {},
                )
            val syncEngine =
                OfflineSyncEngine(
                    repository = repo,
                    syncQueue = queue,
                    syncApi = KtorSendriftSyncApi(httpClient, "https://sync.sendrift.local"),
                    clockMs = { 1_500L },
                )

            val local = sampleRecord(id = "rec-local", fileName = "report.pdf", createdAt = 1_500L)
            syncEngine.saveOptimistically(local, operationId = "op-1")

            assertEquals(1, repo.snapshot().size)
            assertEquals(1L, queue.observePendingCount().first())

            val result = assertIs<SyncResult.Success>(syncEngine.sync())
            assertEquals(1, result.pushedCount)
            assertEquals(1, result.pulledCount)
            assertEquals(0, result.resolvedConflicts)
            assertEquals(3_000L, result.serverTimestampMs)
            assertEquals(0L, queue.observePendingCount().first())
            assertEquals(setOf("rec-local", "rec-remote"), repo.snapshot().keys)
            assertEquals(SyncOperationType.UPSERT, capturedPush?.operations?.single()?.type)
            httpClient.close()
        }

    @Test
    fun `offline failure retains pending queue and increments retry count`() =
        runTest {
            val repo = FakeTransferHistoryRepository()
            val queue = InMemoryPendingSyncQueue()
            var isOnline = false

            val engine =
                MockEngine { request ->
                    if (!isOnline) {
                        respond("offline", HttpStatusCode.ServiceUnavailable)
                    } else if (request.url.encodedPath == "/v1/transfers/sync") {
                        val push =
                            DefaultSendriftJson.decodeFromString<SyncPushRequest>(
                                request.body.toByteArray().decodeToString(),
                            )
                        val response =
                            SyncPushResponse(
                                acceptedOperationIds = push.operations.map { it.operationId },
                                serverTimestampMs = 5_000L,
                            )
                        respond(
                            content = DefaultSendriftJson.encodeToString(response),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    } else {
                        respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                    }
                }

            val httpClient =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider("token-1"),
                    retryPolicy = RetryPolicy(maxRetries = 1),
                    delayFn = {},
                )
            val syncEngine =
                OfflineSyncEngine(
                    repository = repo,
                    syncQueue = queue,
                    syncApi = KtorSendriftSyncApi(httpClient, "https://sync.sendrift.local"),
                    clockMs = { 2_000L },
                )

            syncEngine.saveOptimistically(sampleRecord(id = "rec-offline"), operationId = "op-offline")

            val failed = assertIs<SyncResult.Failed>(syncEngine.sync())
            assertEquals(1, failed.pendingCount)
            assertEquals(1, queue.listPending().single().retryCount)

            isOnline = true
            val recovered = assertIs<SyncResult.Success>(syncEngine.sync())
            assertEquals(1, recovered.pushedCount)
            assertTrue(queue.listPending().isEmpty())
            httpClient.close()
        }

    @Test
    fun `conflict resolution keeps newer server record under last-write-wins`() =
        runTest {
            val repo = FakeTransferHistoryRepository()
            val queue = InMemoryPendingSyncQueue()
            val serverNewer =
                sampleRecord(
                    id = "rec-conflict",
                    fileName = "server_final.pdf",
                    status = TransferRecordStatus.COMPLETED,
                    createdAt = 1_000L,
                ).toDto(updatedAt = 9_000L)

            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/v1/transfers/sync" -> {
                            val response =
                                SyncPushResponse(
                                    acceptedOperationIds = emptyList(),
                                    conflicts =
                                        listOf(
                                            SyncConflictDto(
                                                operationId = "op-conflict",
                                                recordId = "rec-conflict",
                                                serverRecord = serverNewer,
                                            ),
                                        ),
                                    serverTimestampMs = 9_000L,
                                )
                            respond(
                                content = DefaultSendriftJson.encodeToString(response),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }

                        "/v1/transfers/history" -> respond("[]", HttpStatusCode.OK)
                        else -> respond("not found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider("token-1"),
                    delayFn = {},
                )
            val syncEngine =
                OfflineSyncEngine(
                    repository = repo,
                    syncQueue = queue,
                    syncApi = KtorSendriftSyncApi(httpClient, "https://sync.sendrift.local"),
                    conflictResolver = DefaultConflictResolver(ConflictResolutionStrategy.LAST_WRITE_WINS),
                    clockMs = { 4_000L },
                )

            syncEngine.saveOptimistically(
                sampleRecord(id = "rec-conflict", fileName = "local_stale.pdf", createdAt = 1_000L),
                operationId = "op-conflict",
            )

            val result = assertIs<SyncResult.Success>(syncEngine.sync())
            assertEquals(1, result.resolvedConflicts)
            assertTrue(queue.listPending().isEmpty())
            assertEquals("server_final.pdf", repo.snapshot()["rec-conflict"]?.fileName)
            httpClient.close()
        }

    @Test
    fun `conflict resolution keeps newer client record and protects it from pull overwrite`() =
        runTest {
            val repo = FakeTransferHistoryRepository()
            val queue = InMemoryPendingSyncQueue()
            val serverOlder =
                sampleRecord(
                    id = "rec-client-wins",
                    fileName = "server_old.pdf",
                    createdAt = 1_000L,
                ).toDto(updatedAt = 2_000L)

            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/v1/transfers/sync" -> {
                            val response =
                                SyncPushResponse(
                                    acceptedOperationIds = emptyList(),
                                    conflicts =
                                        listOf(
                                            SyncConflictDto(
                                                operationId = "op-client-wins",
                                                recordId = "rec-client-wins",
                                                serverRecord = serverOlder,
                                            ),
                                        ),
                                    serverTimestampMs = 2_500L,
                                )
                            respond(
                                content = DefaultSendriftJson.encodeToString(response),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }

                        "/v1/transfers/history" -> {
                            respond(
                                content = DefaultSendriftJson.encodeToString(listOf<TransferHistoryDto>(serverOlder)),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }

                        else -> respond("not found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider("token-1"),
                    delayFn = {},
                )
            val syncEngine =
                OfflineSyncEngine(
                    repository = repo,
                    syncQueue = queue,
                    syncApi = KtorSendriftSyncApi(httpClient, "https://sync.sendrift.local"),
                    conflictResolver = DefaultConflictResolver(ConflictResolutionStrategy.LAST_WRITE_WINS),
                    clockMs = { 8_000L },
                )

            syncEngine.saveOptimistically(
                sampleRecord(id = "rec-client-wins", fileName = "local_newer.pdf", createdAt = 1_000L),
                operationId = "op-client-wins",
            )

            val result = assertIs<SyncResult.Success>(syncEngine.sync())
            assertEquals(1, result.resolvedConflicts)
            assertEquals(0, result.pulledCount)
            assertEquals("local_newer.pdf", repo.snapshot()["rec-client-wins"]?.fileName)
            assertEquals(1, queue.listPending().size)
            assertEquals("op-client-wins-retry", queue.listPending().single().operationId)
            httpClient.close()
        }

    @Test
    fun `optimistic delete removes local item and pushes delete operation`() =
        runTest {
            val repo = FakeTransferHistoryRepository()
            val queue = InMemoryPendingSyncQueue()
            val pushedTypes = mutableListOf<SyncOperationType>()

            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/v1/transfers/sync" -> {
                            val push =
                                DefaultSendriftJson.decodeFromString<SyncPushRequest>(
                                    request.body.toByteArray().decodeToString(),
                                )
                            pushedTypes.addAll(push.operations.map { it.type })
                            val response =
                                SyncPushResponse(
                                    acceptedOperationIds = push.operations.map { it.operationId },
                                    serverTimestampMs = 6_000L,
                                )
                            respond(
                                content = DefaultSendriftJson.encodeToString(response),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }

                        "/v1/transfers/history" -> respond("[]", HttpStatusCode.OK)
                        else -> respond("not found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider("token-1"),
                    delayFn = {},
                )
            val syncEngine =
                OfflineSyncEngine(
                    repository = repo,
                    syncQueue = queue,
                    syncApi = KtorSendriftSyncApi(httpClient, "https://sync.sendrift.local"),
                    clockMs = { 6_000L },
                )

            repo.save(sampleRecord(id = "rec-del"))
            syncEngine.deleteOptimistically("rec-del", operationId = "op-del-1")
            assertTrue(repo.snapshot().isEmpty())

            val result = assertIs<SyncResult.Success>(syncEngine.sync())
            assertEquals(1, result.pushedCount)
            assertEquals(listOf(SyncOperationType.DELETE), pushedTypes)
            assertTrue(queue.listPending().isEmpty())
            httpClient.close()
        }

    @Test
    fun `repeated conflict retries increment suffix counter without unbounded retry chaining`() =
        runTest {
            val repo = FakeTransferHistoryRepository()
            val queue = InMemoryPendingSyncQueue()
            var serverUpdatedAt = 2_000L

            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/v1/transfers/sync" -> {
                            val push =
                                DefaultSendriftJson.decodeFromString<SyncPushRequest>(
                                    request.body.toByteArray().decodeToString(),
                                )
                            val serverRecord =
                                sampleRecord(
                                    id = "rec-repeat",
                                    fileName = "server_old.pdf",
                                    createdAt = 1_000L,
                                ).toDto(updatedAt = serverUpdatedAt)
                            val response =
                                SyncPushResponse(
                                    acceptedOperationIds = emptyList(),
                                    conflicts =
                                        push.operations.map { op ->
                                            SyncConflictDto(
                                                operationId = op.operationId,
                                                recordId = op.recordId,
                                                serverRecord = serverRecord,
                                            )
                                        },
                                    serverTimestampMs = serverUpdatedAt + 100L,
                                )
                            respond(
                                content = DefaultSendriftJson.encodeToString(response),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }

                        "/v1/transfers/history" -> respond("[]", HttpStatusCode.OK)
                        else -> respond("not found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider("token-1"),
                    delayFn = {},
                )
            val syncEngine =
                OfflineSyncEngine(
                    repository = repo,
                    syncQueue = queue,
                    syncApi = KtorSendriftSyncApi(httpClient, "https://sync.sendrift.local"),
                    conflictResolver = DefaultConflictResolver(ConflictResolutionStrategy.LAST_WRITE_WINS),
                    clockMs = { 8_000L },
                )

            syncEngine.saveOptimistically(
                sampleRecord(id = "rec-repeat", fileName = "local_newer.pdf", createdAt = 1_000L),
                operationId = "op-repeat",
            )

            syncEngine.sync()
            assertEquals("op-repeat-retry", queue.listPending().single().operationId)

            serverUpdatedAt = 3_000L
            syncEngine.sync()
            assertEquals("op-repeat-retry-2", queue.listPending().single().operationId)

            serverUpdatedAt = 4_000L
            syncEngine.sync()
            assertEquals("op-repeat-retry-3", queue.listPending().single().operationId)

            httpClient.close()
        }
}

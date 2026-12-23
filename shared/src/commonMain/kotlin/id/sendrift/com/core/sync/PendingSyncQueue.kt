package id.sendrift.com.core.sync

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import id.sendrift.com.core.database.Pending_sync_ops
import id.sendrift.com.core.database.SendriftDatabase
import id.sendrift.com.core.network.DefaultSendriftJson
import id.sendrift.com.core.network.SyncOperationDto
import id.sendrift.com.core.network.SyncOperationType
import id.sendrift.com.core.network.TransferHistoryDto
import id.sendrift.com.core.network.toDto
import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class PendingSyncOperation(
    val operationId: String,
    val recordId: String,
    val type: SyncOperationType,
    val payload: TransferHistoryDto?,
    val clientUpdatedAt: Long,
    val retryCount: Int = 0,
    val lastError: String? = null,
) {
    fun toDto(): SyncOperationDto =
        SyncOperationDto(
            operationId = operationId,
            recordId = recordId,
            type = type,
            payload = payload,
            clientUpdatedAt = clientUpdatedAt,
        )
}

interface PendingSyncQueue {
    fun observePendingCount(): Flow<Long>

    suspend fun listPending(): List<PendingSyncOperation>

    suspend fun enqueueUpsert(
        operationId: String,
        record: TransferHistoryRecord,
        clientUpdatedAt: Long,
    )

    suspend fun enqueueDelete(
        operationId: String,
        recordId: String,
        clientUpdatedAt: Long,
    )

    suspend fun remove(operationId: String)

    suspend fun markFailed(
        operationId: String,
        error: String,
    )
}

class SqlDelightPendingSyncQueue(
    private val database: SendriftDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val json: Json = DefaultSendriftJson,
) : PendingSyncQueue {
    private val queries = database.sendriftDatabaseQueries

    override fun observePendingCount(): Flow<Long> =
        queries
            .countPendingSyncOps()
            .asFlow()
            .mapToOne(ioDispatcher)

    override suspend fun listPending(): List<PendingSyncOperation> =
        withContext(ioDispatcher) {
            queries.selectPendingSyncOps().executeAsList().map { it.toDomain(json) }
        }

    override suspend fun enqueueUpsert(
        operationId: String,
        record: TransferHistoryRecord,
        clientUpdatedAt: Long,
    ) = withContext(ioDispatcher) {
        val dto = record.toDto(updatedAt = clientUpdatedAt)
        database.transaction {
            queries.deleteSyncOpsByRecordId(record.id)
            queries.enqueueSyncOp(
                operation_id = operationId,
                record_id = record.id,
                operation_type = SyncOperationType.UPSERT.name,
                payload_json = json.encodeToString(dto),
                client_updated_at = clientUpdatedAt,
                retry_count = 0L,
                last_error = null,
            )
        }
    }

    override suspend fun enqueueDelete(
        operationId: String,
        recordId: String,
        clientUpdatedAt: Long,
    ) = withContext(ioDispatcher) {
        database.transaction {
            queries.deleteSyncOpsByRecordId(recordId)
            queries.enqueueSyncOp(
                operation_id = operationId,
                record_id = recordId,
                operation_type = SyncOperationType.DELETE.name,
                payload_json = null,
                client_updated_at = clientUpdatedAt,
                retry_count = 0L,
                last_error = null,
            )
        }
    }

    override suspend fun remove(operationId: String) {
        withContext(ioDispatcher) {
            queries.deleteSyncOp(operationId)
        }
    }

    override suspend fun markFailed(
        operationId: String,
        error: String,
    ) {
        withContext(ioDispatcher) {
            queries.markSyncOpFailed(lastError = error, operationId = operationId)
        }
    }
}

class InMemoryPendingSyncQueue : PendingSyncQueue {
    private val mutex = Mutex()
    private val items = MutableStateFlow<List<PendingSyncOperation>>(emptyList())

    override fun observePendingCount(): Flow<Long> = items.map { it.size.toLong() }

    override suspend fun listPending(): List<PendingSyncOperation> = mutex.withLock { items.value.sortedBy { it.clientUpdatedAt } }

    override suspend fun enqueueUpsert(
        operationId: String,
        record: TransferHistoryRecord,
        clientUpdatedAt: Long,
    ) = mutex.withLock {
        val filtered = items.value.filterNot { it.recordId == record.id }
        val op =
            PendingSyncOperation(
                operationId = operationId,
                recordId = record.id,
                type = SyncOperationType.UPSERT,
                payload = record.toDto(updatedAt = clientUpdatedAt),
                clientUpdatedAt = clientUpdatedAt,
            )
        items.value = filtered + op
    }

    override suspend fun enqueueDelete(
        operationId: String,
        recordId: String,
        clientUpdatedAt: Long,
    ) = mutex.withLock {
        val filtered = items.value.filterNot { it.recordId == recordId }
        val op =
            PendingSyncOperation(
                operationId = operationId,
                recordId = recordId,
                type = SyncOperationType.DELETE,
                payload = null,
                clientUpdatedAt = clientUpdatedAt,
            )
        items.value = filtered + op
    }

    override suspend fun remove(operationId: String) =
        mutex.withLock {
            items.value = items.value.filterNot { it.operationId == operationId }
        }

    override suspend fun markFailed(
        operationId: String,
        error: String,
    ) = mutex.withLock {
        items.value =
            items.value.map { op ->
                if (op.operationId == operationId) {
                    op.copy(retryCount = op.retryCount + 1, lastError = error)
                } else {
                    op
                }
            }
    }
}

private fun Pending_sync_ops.toDomain(json: Json): PendingSyncOperation =
    PendingSyncOperation(
        operationId = operation_id,
        recordId = record_id,
        type = parseEnumOrDefault(operation_type, SyncOperationType.UPSERT),
        payload = payload_json?.let { json.decodeFromString<TransferHistoryDto>(it) },
        clientUpdatedAt = client_updated_at,
        retryCount = retry_count.toInt(),
        lastError = last_error,
    )

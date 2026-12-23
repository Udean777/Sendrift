package id.sendrift.com.features.transfer.data.sync

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import id.sendrift.com.core.database.Pending_sync_ops
import id.sendrift.com.core.database.SendriftDatabase
import id.sendrift.com.core.network.DefaultSendriftJson
import id.sendrift.com.core.time.platformIoDispatcher
import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.application.sync.PendingSyncOperation
import id.sendrift.com.features.transfer.application.sync.PendingSyncQueue
import id.sendrift.com.features.transfer.application.sync.SyncOperationType
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SqlDelightPendingSyncQueue(
    private val database: SendriftDatabase,
    private val ioDispatcher: CoroutineDispatcher = platformIoDispatcher,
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

private fun Pending_sync_ops.toDomain(json: Json): PendingSyncOperation =
    PendingSyncOperation(
        operationId = operation_id,
        recordId = record_id,
        type = parseEnumOrDefault(operation_type, SyncOperationType.UPSERT),
        payload = payload_json?.let { json.decodeFromString<TransferHistoryDto>(it).toSyncHistoryRecord() },
        clientUpdatedAt = client_updated_at,
        retryCount = retry_count.toInt(),
        lastError = last_error,
    )

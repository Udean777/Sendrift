package id.sendrift.com.features.transfer.data.sync

import id.sendrift.com.features.transfer.application.sync.PendingSyncOperation
import id.sendrift.com.features.transfer.application.sync.PendingSyncQueue
import id.sendrift.com.features.transfer.application.sync.SyncOperationType
import id.sendrift.com.features.transfer.application.sync.toSyncHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
                payload = record.toSyncHistoryRecord(updatedAt = clientUpdatedAt),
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

package id.sendrift.com.features.transfer.application.sync

import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
enum class SyncOperationType {
    UPSERT,
    DELETE,
}

data class PendingSyncOperation(
    val operationId: String,
    val recordId: String,
    val type: SyncOperationType,
    val payload: SyncHistoryRecord?,
    val clientUpdatedAt: Long,
    val retryCount: Int = 0,
    val lastError: String? = null,
)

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

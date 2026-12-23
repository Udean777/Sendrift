package id.sendrift.com.features.transfer.application.sync

interface SendriftSyncApi {
    suspend fun pushOperations(operations: List<PendingSyncOperation>): SyncPushResult

    suspend fun fetchHistorySince(sinceTimestampMs: Long): List<SyncHistoryRecord>
}

data class SyncConflict(
    val operationId: String,
    val recordId: String,
    val serverRecord: SyncHistoryRecord,
)

data class SyncPushResult(
    val acceptedOperationIds: List<String> = emptyList(),
    val conflicts: List<SyncConflict> = emptyList(),
    val serverTimestampMs: Long = 0L,
)

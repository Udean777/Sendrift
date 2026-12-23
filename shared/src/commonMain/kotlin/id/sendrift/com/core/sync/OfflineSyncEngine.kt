package id.sendrift.com.core.sync

import id.sendrift.com.core.network.SendriftSyncApi
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferHistoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SyncResult {
    data class Success(
        val pushedCount: Int,
        val pulledCount: Int,
        val resolvedConflicts: Int,
        val serverTimestampMs: Long,
    ) : SyncResult

    data class Failed(
        val error: Throwable,
        val pendingCount: Int,
    ) : SyncResult
}

class OfflineSyncEngine(
    private val repository: TransferHistoryRepository,
    private val syncQueue: PendingSyncQueue,
    private val syncApi: SendriftSyncApi,
    private val conflictResolver: ConflictResolver = DefaultConflictResolver(),
    private val clockMs: () -> Long = { 0L },
) {
    private val mutationMutex = Mutex()

    suspend fun saveOptimistically(
        record: TransferHistoryRecord,
        operationId: String = "op-upsert-${record.id}-${record.createdAt}",
    ) = mutationMutex.withLock {
        repository.save(record)
        val updatedAt = clockMs().takeIf { it > 0L } ?: record.createdAt
        syncQueue.enqueueUpsert(
            operationId = operationId,
            record = record,
            clientUpdatedAt = updatedAt,
        )
    }

    suspend fun deleteOptimistically(
        recordId: String,
        operationId: String = "op-delete-$recordId-${clockMs()}",
    ) = mutationMutex.withLock {
        repository.deleteById(recordId)
        syncQueue.enqueueDelete(
            operationId = operationId,
            recordId = recordId,
            clientUpdatedAt = clockMs(),
        )
    }

    suspend fun sync(sinceTimestampMs: Long = 0L): SyncResult = mutationMutex.withLock { syncHistory(sinceTimestampMs) }

    private suspend fun syncHistory(sinceTimestampMs: Long): SyncResult {
        val pending = syncQueue.listPending()
        var pushedCount = 0
        var resolvedConflicts = 0
        var serverTimestampMs = sinceTimestampMs

        try {
            if (pending.isNotEmpty()) {
                val pushResponse = syncApi.pushOperations(pending.map { it.toDto() })
                serverTimestampMs = pushResponse.serverTimestampMs

                for (acceptedId in pushResponse.acceptedOperationIds) {
                    syncQueue.remove(acceptedId)
                    pushedCount++
                }

                val pendingById = pending.associateBy { it.operationId }
                for ((operationId, _, serverRecord) in pushResponse.conflicts) {
                    val localOp = pendingById[operationId]
                    val localRecord = localOp?.payload?.toDomain()
                    if (localRecord == null) {
                        repository.save(serverRecord.toDomain())
                        syncQueue.remove(operationId)
                    } else {
                        when (
                            val outcome =
                                conflictResolver.resolve(
                                    local = localRecord,
                                    localUpdatedAt = localOp.clientUpdatedAt,
                                    remote = serverRecord,
                                )
                        ) {
                            is ConflictOutcome.KeepServer -> {
                                repository.save(outcome.record)
                                syncQueue.remove(operationId)
                            }

                            is ConflictOutcome.KeepClient -> {
                                repository.save(outcome.record)
                                syncQueue.enqueueUpsert(
                                    operationId = nextRetryOperationId(operationId),
                                    record = outcome.record,
                                    clientUpdatedAt =
                                        maxOf(
                                            localOp.clientUpdatedAt,
                                            serverRecord.updatedAt + 1L,
                                        ),
                                )
                            }
                        }
                    }
                    resolvedConflicts++
                }
            }

            val remainingPendingRecordIds = syncQueue.listPending().map { it.recordId }.toSet()
            val remoteRecords = syncApi.fetchHistorySince(sinceTimestampMs)
            var pulledCount = 0
            for (remote in remoteRecords) {
                if (remote.id !in remainingPendingRecordIds) {
                    repository.save(remote.toDomain())
                    pulledCount++
                }
            }

            return SyncResult.Success(
                pushedCount = pushedCount,
                pulledCount = pulledCount,
                resolvedConflicts = resolvedConflicts,
                serverTimestampMs = serverTimestampMs,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            val message = e.message ?: e::class.simpleName ?: "Sync failed"
            for ((operationId) in pending) {
                syncQueue.markFailed(operationId, message)
            }
            return SyncResult.Failed(error = e, pendingCount = syncQueue.listPending().size)
        }
    }

    private companion object {
        val RETRY_SUFFIX_REGEX = Regex("^(.*)-retry(?:-(\\d+))?$")

        fun nextRetryOperationId(operationId: String): String {
            val match = RETRY_SUFFIX_REGEX.matchEntire(operationId) ?: return "$operationId-retry"
            val base = match.groupValues[1]
            val currentAttempt = match.groupValues[2].toIntOrNull() ?: 1
            return "$base-retry-${currentAttempt + 1}"
        }
    }
}

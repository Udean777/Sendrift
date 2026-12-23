package id.sendrift.com.features.transfer.domain

import kotlinx.coroutines.flow.Flow

enum class TransferRecordStatus {
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class TransferHistoryRecord(
    val id: String,
    val sessionId: String,
    val peerId: String,
    val peerName: String,
    val peerOs: DeviceOS,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val status: TransferRecordStatus,
    val isIncoming: Boolean,
    val durationMs: Long,
    val createdAt: Long,
    val itemKind: TransferItemKind = TransferItemKind.FILE,
    val textContent: String? = null,
    val relativePath: String? = null,
    val folderName: String? = null,
    val savedUri: String? = null,
)

interface TransferHistoryRepository {
    fun observeAll(): Flow<List<TransferHistoryRecord>>

    fun observeByStatus(status: TransferRecordStatus): Flow<List<TransferHistoryRecord>>

    fun search(query: String): Flow<List<TransferHistoryRecord>>

    suspend fun save(record: TransferHistoryRecord)

    suspend fun deleteById(id: String)

    suspend fun clearAll()
}

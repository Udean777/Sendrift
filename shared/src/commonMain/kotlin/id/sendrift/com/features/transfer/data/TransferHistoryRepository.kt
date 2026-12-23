package id.sendrift.com.features.transfer.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import id.sendrift.com.core.database.SendriftDatabase
import id.sendrift.com.core.database.Transfer_history
import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferItemKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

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

data class HistoryEntryGroup(
    val id: String,
    val sessionId: String,
    val peerName: String,
    val peerOs: DeviceOS,
    val status: TransferRecordStatus,
    val isIncoming: Boolean,
    val durationMs: Long,
    val createdAt: Long,
    val folderName: String?,
    val title: String,
    val totalBytes: Long,
    val items: List<TransferHistoryRecord>,
) {
    val isFolder: Boolean get() = !folderName.isNullOrBlank()
    val primaryItem: TransferHistoryRecord get() = items.first()
}

fun groupHistoryRecords(records: List<TransferHistoryRecord>): List<HistoryEntryGroup> {
    if (records.isEmpty()) return emptyList()
    val result = mutableListOf<HistoryEntryGroup>()
    val groupedFolderIndices = mutableMapOf<Pair<String, String>, Int>()

    for (record in records) {
        val folder = record.folderName?.takeIf { it.isNotBlank() }
        if (folder != null) {
            val key = record.sessionId to folder
            val existingIdx = groupedFolderIndices[key]
            if (existingIdx != null) {
                val existing = result[existingIdx]
                val nextItems = existing.items + record
                result[existingIdx] =
                    existing.copy(
                        totalBytes = existing.totalBytes + record.sizeBytes,
                        createdAt = maxOf(existing.createdAt, record.createdAt),
                        durationMs = maxOf(existing.durationMs, record.durationMs),
                        items = nextItems,
                    )
                continue
            }
            groupedFolderIndices[key] = result.size
            result.add(
                HistoryEntryGroup(
                    id = "${record.sessionId}:$folder",
                    sessionId = record.sessionId,
                    peerName = record.peerName,
                    peerOs = record.peerOs,
                    status = record.status,
                    isIncoming = record.isIncoming,
                    durationMs = record.durationMs,
                    createdAt = record.createdAt,
                    folderName = folder,
                    title = folder,
                    totalBytes = record.sizeBytes,
                    items = listOf(record),
                ),
            )
        } else {
            result.add(
                HistoryEntryGroup(
                    id = record.id,
                    sessionId = record.sessionId,
                    peerName = record.peerName,
                    peerOs = record.peerOs,
                    status = record.status,
                    isIncoming = record.isIncoming,
                    durationMs = record.durationMs,
                    createdAt = record.createdAt,
                    folderName = null,
                    title = record.fileName,
                    totalBytes = record.sizeBytes,
                    items = listOf(record),
                ),
            )
        }
    }
    return result
}

interface TransferHistoryRepository {
    fun observeAll(): Flow<List<TransferHistoryRecord>>

    fun observeByStatus(status: TransferRecordStatus): Flow<List<TransferHistoryRecord>>

    fun search(query: String): Flow<List<TransferHistoryRecord>>

    suspend fun save(record: TransferHistoryRecord)

    suspend fun deleteById(id: String)

    suspend fun clearAll()
}

class SqlDelightTransferHistoryRepository(
    database: SendriftDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TransferHistoryRepository {
    private val queries = database.sendriftDatabaseQueries

    override fun observeAll(): Flow<List<TransferHistoryRecord>> =
        queries
            .selectAll()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toDomain() } }

    override fun observeByStatus(status: TransferRecordStatus): Flow<List<TransferHistoryRecord>> =
        queries
            .selectByStatus(status.name)
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toDomain() } }

    override fun search(query: String): Flow<List<TransferHistoryRecord>> =
        queries
            .searchByPeerOrFile(query)
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toDomain() } }

    override suspend fun save(record: TransferHistoryRecord) {
        withContext(ioDispatcher) {
            queries.insertOrReplace(
                id = record.id,
                session_id = record.sessionId,
                peer_id = record.peerId,
                peer_name = record.peerName,
                peer_os = record.peerOs.name,
                file_name = record.fileName,
                mime_type = record.mimeType,
                size_bytes = record.sizeBytes,
                status = record.status.name,
                is_incoming = if (record.isIncoming) 1L else 0L,
                duration_ms = record.durationMs,
                created_at = record.createdAt,
                item_kind = record.itemKind.name,
                text_content = record.textContent,
                relative_path = record.relativePath,
                folder_name = record.folderName,
                saved_uri = record.savedUri,
            )
        }
    }

    override suspend fun deleteById(id: String) {
        withContext(ioDispatcher) {
            queries.deleteById(id)
        }
    }

    override suspend fun clearAll() {
        withContext(ioDispatcher) {
            queries.clearAll()
        }
    }
}

private fun Transfer_history.toDomain(): TransferHistoryRecord =
    TransferHistoryRecord(
        id = id,
        sessionId = session_id,
        peerId = peer_id,
        peerName = peer_name,
        peerOs = parseEnumOrDefault(peer_os, DeviceOS.ANDROID),
        fileName = file_name,
        mimeType = mime_type,
        sizeBytes = size_bytes,
        status = parseEnumOrDefault(status, TransferRecordStatus.COMPLETED),
        isIncoming = is_incoming == 1L,
        durationMs = duration_ms,
        createdAt = created_at,
        itemKind = parseEnumOrDefault(item_kind, TransferItemKind.FILE),
        textContent = text_content,
        relativePath = relative_path,
        folderName = folder_name,
        savedUri = saved_uri,
    )

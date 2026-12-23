package id.sendrift.com.features.transfer.data.history

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import id.sendrift.com.core.database.SendriftDatabase
import id.sendrift.com.core.database.Transfer_history
import id.sendrift.com.core.time.platformIoDispatcher
import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class SqlDelightTransferHistoryRepository(
    database: SendriftDatabase,
    private val ioDispatcher: CoroutineDispatcher = platformIoDispatcher,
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

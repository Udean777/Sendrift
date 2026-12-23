package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferRecordStatus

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

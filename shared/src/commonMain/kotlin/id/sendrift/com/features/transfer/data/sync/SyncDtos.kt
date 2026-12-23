package id.sendrift.com.features.transfer.data.sync

import id.sendrift.com.features.transfer.application.sync.PendingSyncOperation
import id.sendrift.com.features.transfer.application.sync.SyncHistoryRecord
import id.sendrift.com.features.transfer.application.sync.SyncOperationType
import id.sendrift.com.features.transfer.application.sync.toSyncHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferItemKind
import kotlinx.serialization.Serializable

@Serializable
data class TransferHistoryDto(
    val id: String,
    val sessionId: String,
    val peerId: String,
    val peerName: String,
    val peerOs: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val status: String,
    val isIncoming: Boolean,
    val durationMs: Long,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val itemKind: String = TransferItemKind.FILE.name,
    val textContent: String? = null,
)

@Serializable
data class SyncOperationDto(
    val operationId: String,
    val recordId: String,
    val type: SyncOperationType,
    val payload: TransferHistoryDto? = null,
    val clientUpdatedAt: Long,
)

@Serializable
data class SyncPushRequest(
    val operations: List<SyncOperationDto>,
)

@Serializable
data class SyncConflictDto(
    val operationId: String,
    val recordId: String,
    val serverRecord: TransferHistoryDto,
)

@Serializable
data class SyncPushResponse(
    val acceptedOperationIds: List<String> = emptyList(),
    val conflicts: List<SyncConflictDto> = emptyList(),
    val serverTimestampMs: Long = 0L,
)

internal fun TransferHistoryDto.toSyncHistoryRecord(): SyncHistoryRecord =
    SyncHistoryRecord(
        id = id,
        sessionId = sessionId,
        peerId = peerId,
        peerName = peerName,
        peerOs = peerOs,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        status = status,
        isIncoming = isIncoming,
        durationMs = durationMs,
        createdAt = createdAt,
        updatedAt = updatedAt,
        itemKind = itemKind,
        textContent = textContent,
    )

internal fun SyncHistoryRecord.toDto(): TransferHistoryDto =
    TransferHistoryDto(
        id = id,
        sessionId = sessionId,
        peerId = peerId,
        peerName = peerName,
        peerOs = peerOs,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        status = status,
        isIncoming = isIncoming,
        durationMs = durationMs,
        createdAt = createdAt,
        updatedAt = updatedAt,
        itemKind = itemKind,
        textContent = textContent,
    )

internal fun PendingSyncOperation.toDto(): SyncOperationDto =
    SyncOperationDto(
        operationId = operationId,
        recordId = recordId,
        type = type,
        payload = payload?.toDto(),
        clientUpdatedAt = clientUpdatedAt,
    )

internal fun TransferHistoryRecord.toDto(updatedAt: Long = createdAt): TransferHistoryDto = toSyncHistoryRecord(updatedAt).toDto()

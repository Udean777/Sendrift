package id.sendrift.com.features.transfer.application

import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.extractRootFolderName

internal class TransferHistoryRecorder(
    private val historyRepository: TransferHistoryRepository?,
    private val syncEngine: OfflineSyncEngine?,
    private val clockMs: () -> Long,
) {
    suspend fun persistSessionRecords(
        session: TransferSession,
        status: TransferRecordStatus,
        durationMs: Long,
    ) {
        if (historyRepository == null && syncEngine == null) return
        val timestamp = clockMs()
        val folderName = extractRootFolderName(session.items)
        for (item in session.items) {
            val record =
                TransferHistoryRecord(
                    id = "${session.sessionId}-${item.id}",
                    sessionId = session.sessionId,
                    peerId = session.peer.id,
                    peerName = session.peer.name,
                    peerOs = session.peer.os,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    sizeBytes = item.sizeBytes,
                    status = status,
                    isIncoming = session.isIncoming,
                    durationMs = durationMs,
                    createdAt = timestamp,
                    itemKind = item.kind,
                    textContent = item.textContent,
                    relativePath = item.relativePath,
                    folderName = folderName,
                    savedUri = item.localUri,
                )
            if (syncEngine != null) {
                syncEngine.saveOptimistically(record)
            } else {
                historyRepository?.save(record)
            }
        }
    }

    suspend fun persistOutgoingTermination(
        session: TransferSession,
        outcome: PeerOfferOutcome,
        durationMs: Long,
    ) {
        when (outcome) {
            PeerOfferOutcome.Accepted,
            is PeerOfferOutcome.Busy,
            -> Unit

            is PeerOfferOutcome.Declined,
            PeerOfferOutcome.Cancelled,
            PeerOfferOutcome.TimedOut,
            -> persistSessionRecords(session, TransferRecordStatus.CANCELLED, durationMs)

            is PeerOfferOutcome.Failed ->
                persistSessionRecords(session, TransferRecordStatus.FAILED, durationMs)
        }
    }
}

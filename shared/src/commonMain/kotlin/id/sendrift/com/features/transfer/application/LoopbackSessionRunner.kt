package id.sendrift.com.features.transfer.application

import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.UserFacingErrorMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

internal class LoopbackSessionRunner(
    private val transport: ChunkStreamTransport,
    private val scope: CoroutineScope,
    private val historyRecorder: TransferHistoryRecorder,
    private val host: TransferSessionHost,
) {
    fun start(session: TransferSession): Job {
        host.setState(TransferState.Transferring(session, throughputBytesPerSecond = 0L, canPause = true))
        return scope.launch {
            transport
                .sendSession(session)
                .catch { e ->
                    val (failedSession, durationMs) =
                        host.stateMutex.withLock {
                            val current =
                                host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                            val duration = host.computeDurationMs(host.sessionStartMs)
                            host.sessionStartMs = null
                            host.setState(
                                TransferState.Error(
                                    UserFacingErrorMapper.transferError(
                                        rawReason = e.message,
                                        isIncoming = current.isIncoming,
                                        error = e,
                                    ),
                                    retryable = true,
                                    session = current,
                                ),
                            )
                            current to duration
                        }
                    historyRecorder.persistSessionRecords(failedSession, TransferRecordStatus.FAILED, durationMs)
                }.collect { update ->
                    val completed =
                        host.stateMutex.withLock {
                            val base =
                                host.activeSession?.takeIf { it.sessionId == session.sessionId } ?: session
                            val updatedItems = base.items.withItemProgress(update)
                            val updated = base.copy(items = updatedItems)
                            host.updateActiveSession(updated)
                            if (updatedItems.all { it.bytesTransferred >= it.sizeBytes }) {
                                val duration = host.computeDurationMs(host.sessionStartMs)
                                host.sessionStartMs = null
                                host.setState(TransferState.Completed(updated, durationMs = duration))
                                updated to duration
                            } else {
                                host.setState(
                                    TransferState.Transferring(updated, update.throughputBytesPerSecond, canPause = true),
                                )
                                null
                            }
                        }
                    if (completed != null) {
                        historyRecorder.persistSessionRecords(
                            completed.first,
                            TransferRecordStatus.COMPLETED,
                            completed.second,
                        )
                    }
                }
        }
    }
}

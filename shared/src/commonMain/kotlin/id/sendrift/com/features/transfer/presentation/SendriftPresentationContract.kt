package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.data.HistoryEntryGroup
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.data.WebRelayProtocol
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState

sealed interface SyncUiState {
    data object Idle : SyncUiState

    data object Syncing : SyncUiState

    data class Synced(
        val pushedCount: Int,
        val pulledCount: Int,
        val resolvedConflicts: Int,
        val timestampMs: Long,
    ) : SyncUiState

    data class Failed(
        val message: String,
        val pendingCount: Int,
    ) : SyncUiState
}

data class SendriftUiState(
    val transferState: TransferState = TransferState.Idle,
    val discoveryStatus: DiscoveryStatus = DiscoveryStatus.Idle,
    val discoveredPeers: List<PeerDevice> = emptyList(),
    val isDiscovering: Boolean = false,
    val isAutoDiscoveryPaused: Boolean = false,
    val historyRecords: List<TransferHistoryRecord> = emptyList(),
    val groupedHistoryRecords: List<HistoryEntryGroup> = emptyList(),
    val searchQuery: String = "",
    val selectedStatusFilter: TransferRecordStatus? = null,
    val pendingSyncCount: Long = 0L,
    val syncState: SyncUiState = SyncUiState.Idle,
    val relayConnectionStatus: RelayConnectionStatus = RelayConnectionStatus.UNAVAILABLE,
    val relayRoomCode: String? = null,
    val relayInvite: String? = null,
    val privateRelayEnabled: Boolean = false,
    val isRelayRoomChangePending: Boolean = false,
    val relayInviteExpiresAtMs: Long? = null,
) {
    val relayStatusText: String?
        get() =
            when (relayConnectionStatus) {
                RelayConnectionStatus.UNAVAILABLE -> null
                RelayConnectionStatus.DISCONNECTED -> "Relay disconnected"
                RelayConnectionStatus.CONNECTING -> "Connecting to relay"
                RelayConnectionStatus.RECONNECTING -> "Relay connection lost. Reconnecting…"
                RelayConnectionStatus.INVITATION_UNAVAILABLE -> "Private invitation expired, was already used, or is unavailable."
                RelayConnectionStatus.ROOM_CODE_UNAVAILABLE -> "This relay requires a private invitation."
                RelayConnectionStatus.CONNECTED ->
                    if (discoveredPeers.any { WebRelayProtocol.isRelayPeerHost(it.host) }) {
                        "Relay connected"
                    } else {
                        "Relay connected. Waiting for devices…"
                    }
            }

    val activeSession: TransferSession?
        get() =
            when (transferState) {
                is TransferState.ConfirmingSend -> transferState.session
                is TransferState.WaitingForPeerApproval -> transferState.session
                is TransferState.AwaitingApproval -> transferState.session
                is TransferState.Transferring -> transferState.session
                is TransferState.Paused -> transferState.session
                is TransferState.Completed -> transferState.session
                TransferState.Idle,
                is TransferState.Discovering,
                is TransferState.Error,
                -> null
            }
}

sealed interface SendriftAction {
    data object OnForeground : SendriftAction

    data object OnBackground : SendriftAction

    data object StartDiscovery : SendriftAction

    data object StopDiscovery : SendriftAction

    data object RefreshDiscovery : SendriftAction

    data class UpdateDeviceName(
        val name: String,
    ) : SendriftAction

    data object CreateRelayInvite : SendriftAction

    data class SetRelayRoom(
        val code: String?,
    ) : SendriftAction

    data class PrepareSendFiles(
        val peer: PeerDevice,
        val items: List<TransferItem>,
    ) : SendriftAction

    data class RetrySend(
        val sessionId: String,
        val peer: PeerDevice,
    ) : SendriftAction

    data class ConfirmSend(
        val sessionId: String,
    ) : SendriftAction

    data class CancelSendConfirmation(
        val sessionId: String,
    ) : SendriftAction

    // Direct send without interactive confirmation
    data class SendFiles(
        val peer: PeerDevice,
        val items: List<TransferItem>,
    ) : SendriftAction

    data class ReceiveIncomingRequest(
        val session: TransferSession,
        val verificationCode: String = "",
        val expiresAtMs: Long = 0L,
    ) : SendriftAction

    data class AcceptTransfer(
        val sessionId: String,
    ) : SendriftAction

    data class DeclineTransfer(
        val sessionId: String,
    ) : SendriftAction

    data class PauseTransfer(
        val sessionId: String,
    ) : SendriftAction

    data class ResumeTransfer(
        val sessionId: String,
    ) : SendriftAction

    data class CancelTransfer(
        val sessionId: String,
    ) : SendriftAction

    data class InterruptTransfer(
        val sessionId: String,
        val reason: String,
    ) : SendriftAction

    data object DismissCompletedOrError : SendriftAction

    data class UpdateSearchQuery(
        val query: String,
    ) : SendriftAction

    data class SelectStatusFilter(
        val status: TransferRecordStatus?,
    ) : SendriftAction

    data class DeleteHistoryRecord(
        val recordId: String,
    ) : SendriftAction

    data object ClearAllHistory : SendriftAction

    data object SyncNow : SendriftAction
}

sealed interface SendriftUiEvent {
    data class Message(
        val text: String,
    ) : SendriftUiEvent
}

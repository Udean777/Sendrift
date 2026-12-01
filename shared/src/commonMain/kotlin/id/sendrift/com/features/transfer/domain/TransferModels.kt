package id.sendrift.com.features.transfer.domain

import kotlinx.serialization.Serializable

@Serializable
enum class DeviceOS {
    ANDROID,
    IOS,
    MACOS,
    WINDOWS,
    LINUX,
}

@Serializable
data class PeerDevice(
    val id: String,
    val name: String,
    val os: DeviceOS,
    val host: String,
    val port: Int,
    val isTrusted: Boolean = false,
)

@Serializable
data class TransferItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val bytesTransferred: Long = 0L,
    val localUri: String? = null,
) {
    val progress: Float
        get() = if (sizeBytes <= 0L) 0f else (bytesTransferred.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
}

@Serializable
data class TransferSession(
    val sessionId: String,
    val peer: PeerDevice,
    val items: List<TransferItem>,
    val isIncoming: Boolean,
)

sealed interface DiscoveryStatus {
    data object Idle : DiscoveryStatus

    data class Scanning(
        val peers: List<PeerDevice>,
    ) : DiscoveryStatus

    data class PermissionDenied(
        val message: String,
    ) : DiscoveryStatus

    data class Error(
        val message: String,
        val retryable: Boolean,
    ) : DiscoveryStatus
}

sealed interface TransferState {
    data object Idle : TransferState

    data class Discovering(
        val peers: List<PeerDevice>,
    ) : TransferState

    data class ConfirmingSend(
        val session: TransferSession,
    ) : TransferState

    data class WaitingForPeerApproval(
        val session: TransferSession,
        val verificationCode: String = "",
        val expiresAtMs: Long = 0L,
    ) : TransferState

    data class AwaitingApproval(
        val session: TransferSession,
        val verificationCode: String = "",
        val expiresAtMs: Long = 0L,
    ) : TransferState

    data class Transferring(
        val session: TransferSession,
        val throughputMbps: Double,
    ) : TransferState

    data class Paused(
        val session: TransferSession,
    ) : TransferState

    data class Completed(
        val session: TransferSession,
        val durationMs: Long,
    ) : TransferState

    data class Error(
        val message: String,
        val retryable: Boolean,
    ) : TransferState
}

sealed interface TransferIntent {
    data object StartDiscovery : TransferIntent

    data object StopDiscovery : TransferIntent

    data object RefreshDiscovery : TransferIntent

    data class SetForeground(
        val isForeground: Boolean,
    ) : TransferIntent

    data class PrepareOutgoingTransfer(
        val peer: PeerDevice,
        val items: List<TransferItem>,
    ) : TransferIntent

    data class ConfirmOutgoingTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class CancelOutgoingConfirmation(
        val sessionId: String,
    ) : TransferIntent

    data class SelectPeerAndSend(
        val peer: PeerDevice,
        val items: List<TransferItem>,
    ) : TransferIntent

    data class ReceiveIncomingRequest(
        val session: TransferSession,
        val verificationCode: String = "",
        val expiresAtMs: Long = 0L,
    ) : TransferIntent

    data class AcceptTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class DeclineTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class PauseTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class ResumeTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class CancelTransfer(
        val sessionId: String,
    ) : TransferIntent

    data object ResetToIdle : TransferIntent
}

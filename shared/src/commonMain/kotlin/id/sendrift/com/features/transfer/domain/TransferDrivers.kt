package id.sendrift.com.features.transfer.domain

import kotlinx.coroutines.flow.Flow

const val DEFAULT_APPROVAL_TIMEOUT_MS = 45_000L
const val SENDRIFT_DEFAULT_PORT = 53317

class DiscoveryPermissionDeniedException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

interface LocalDiscoveryDriver {
    fun discoverPeers(): Flow<List<PeerDevice>>

    suspend fun stop()

    fun updateLocalDeviceName(name: String) {}
}

data class ChunkProgress(
    val itemId: String,
    val bytesTransferred: Long,
    val throughputBytesPerSecond: Long,
)

interface ChunkStreamTransport {
    fun sendSession(
        session: TransferSession,
        chunkSizeBytes: Int = 65_536,
    ): Flow<ChunkProgress>

    suspend fun pause(sessionId: String)

    suspend fun cancel(sessionId: String)
}

data class LocalDeviceIdentity(
    val id: String,
    val name: String,
    val os: DeviceOS,
)

sealed interface PeerOfferOutcome {
    data object Accepted : PeerOfferOutcome

    data class Declined(
        val reason: String? = null,
    ) : PeerOfferOutcome

    data class Busy(
        val reason: String? = null,
    ) : PeerOfferOutcome

    data object Cancelled : PeerOfferOutcome

    data object TimedOut : PeerOfferOutcome

    data class Failed(
        val message: String,
    ) : PeerOfferOutcome
}

sealed interface OutgoingTransferEvent {
    data object WaitingForApproval : OutgoingTransferEvent

    data object PeerAccepted : OutgoingTransferEvent

    data class Progress(
        val update: ChunkProgress,
    ) : OutgoingTransferEvent

    data class Completed(
        val items: List<TransferItem>,
    ) : OutgoingTransferEvent

    data class Terminated(
        val outcome: PeerOfferOutcome,
    ) : OutgoingTransferEvent
}

sealed interface IncomingServerEvent {
    data class OfferReceived(
        val session: TransferSession,
        val verificationCode: String,
        val expiresAtMs: Long,
    ) : IncomingServerEvent

    data class ReceiveStarted(
        val sessionId: String,
    ) : IncomingServerEvent

    data class ReceiveProgress(
        val sessionId: String,
        val update: ChunkProgress,
    ) : IncomingServerEvent

    data class ReceiveCompleted(
        val sessionId: String,
        val savedItems: List<TransferItem>,
    ) : IncomingServerEvent

    data class ReceiveFailed(
        val sessionId: String,
        val message: String,
    ) : IncomingServerEvent

    data class RemoteCancelled(
        val sessionId: String,
        val reason: String? = null,
    ) : IncomingServerEvent
}

interface PeerSessionTransport {
    fun observeIncomingEvents(): Flow<IncomingServerEvent>

    suspend fun startServer(preferredPort: Int = 53_317): Int

    suspend fun stopServer()

    fun sendOfferAndStream(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long = DEFAULT_APPROVAL_TIMEOUT_MS,
        chunkSizeBytes: Int = 65_536,
    ): Flow<OutgoingTransferEvent>

    suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean = false,
        reason: String? = null,
    )

    suspend fun cancelSession(
        sessionId: String,
        reason: String? = null,
    )
}

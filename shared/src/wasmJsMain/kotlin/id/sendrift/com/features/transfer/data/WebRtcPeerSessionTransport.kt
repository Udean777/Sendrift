package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Browser transport stub for direct LAN sockets (browsers cannot bind raw TCP servers;
 * web transfers route through [WebRelayBridge] / Private Relay v2).
 */
internal class WebRtcPeerSessionTransport : PeerSessionTransport {
    override fun observeIncomingEvents(): Flow<IncomingServerEvent> = emptyFlow()

    override suspend fun startServer(preferredPort: Int): Int = 0

    override suspend fun stopServer() = Unit

    override fun sendOfferAndStream(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long,
        chunkSizeBytes: Int,
    ): Flow<OutgoingTransferEvent> =
        flowOf(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Failed("This device can’t be reached directly from a browser.")))

    override suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) = Unit

    override suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) = Unit
}

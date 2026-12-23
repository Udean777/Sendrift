package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalCoroutinesApi::class)
class CompositePeerSessionTransportTest {
    @Test
    fun collidingWireIdsRemainIsolatedAcrossTransports() =
        runTest {
            val lan = FakeTransport()
            val relay = FakeTransport()
            val composite = CompositePeerSessionTransport(lan, relay)
            val events = mutableListOf<IncomingServerEvent>()
            backgroundScope.launch { composite.observeIncomingEvents().collect { events.add(it) } }
            runCurrent()

            val wireId = "same-remote-id"
            val session = TransferSession(wireId, PeerDevice("peer", "Peer", DeviceOS.ANDROID, "host", 53317), emptyList(), true)
            lan.events.emit(IncomingServerEvent.OfferReceived(session, "1234", 0))
            runCurrent()
            relay.events.emit(IncomingServerEvent.OfferReceived(session, "1234", 0))
            runCurrent()
            val offers = events.filterIsInstance<IncomingServerEvent.OfferReceived>()
            val lanId = offers[0].session.sessionId
            val relayId = offers[1].session.sessionId
            assertNotEquals(lanId, relayId)
            assertNotEquals(wireId, lanId)

            composite.respondToOffer(lanId, true)
            composite.respondToOffer(relayId, false, busy = true)
            assertEquals(listOf(wireId to true), lan.responses)
            assertEquals(listOf(wireId to false), relay.responses)

            relay.events.emit(IncomingServerEvent.RemoteCancelled(wireId))
            runCurrent()
            assertEquals(2, events.size)

            lan.events.emit(IncomingServerEvent.ReceiveStarted(wireId))
            runCurrent()
            assertEquals(IncomingServerEvent.ReceiveStarted(lanId), events.last())
            composite.cancelSession(relayId)
            composite.cancelSession(lanId)
            assertEquals(emptyList(), relay.cancellations)
            assertEquals(listOf(wireId), lan.cancellations)
        }

    @Test
    fun repeatedIncomingWireIdsGetDistinctLocalIdentities() =
        runTest {
            val lan = FakeTransport()
            val composite = CompositePeerSessionTransport(lan, null)
            val events = mutableListOf<IncomingServerEvent>()
            backgroundScope.launch { composite.observeIncomingEvents().collect { events.add(it) } }
            runCurrent()

            val session = TransferSession("reused", PeerDevice("peer", "Peer", DeviceOS.ANDROID, "host", 53317), emptyList(), true)
            lan.events.emit(IncomingServerEvent.OfferReceived(session, "1234", 0))
            runCurrent()
            lan.events.emit(IncomingServerEvent.ReceiveCompleted(session.sessionId, emptyList()))
            runCurrent()
            lan.events.emit(IncomingServerEvent.OfferReceived(session, "1234", 0))
            runCurrent()

            val offers = events.filterIsInstance<IncomingServerEvent.OfferReceived>()
            val first = offers[0].session.sessionId
            val second = offers[1].session.sessionId
            assertNotEquals(first, second)
            assertEquals(first, events.filterIsInstance<IncomingServerEvent.ReceiveCompleted>().single().sessionId)
            composite.cancelSession(first)
            assertEquals(emptyList(), lan.cancellations)
            composite.cancelSession(second)
            assertEquals(listOf(session.sessionId), lan.cancellations)
        }

    @Test
    fun outgoingRouteCannotBeClaimedByAnIncomingOffer() =
        runTest {
            val lan = FakeTransport()
            val relay = FakeTransport()
            val composite = CompositePeerSessionTransport(lan, relay)
            val events = mutableListOf<IncomingServerEvent>()
            backgroundScope.launch { composite.observeIncomingEvents().collect { events.add(it) } }
            val peer = PeerDevice("peer", "Peer", DeviceOS.ANDROID, "host", 53317)
            val outgoing = TransferSession("local-outgoing", peer, emptyList(), isIncoming = false)
            val sending =
                backgroundScope.launch {
                    composite.sendOfferAndStream(outgoing, "1234", 5000, 1024).collect { }
                }
            runCurrent()
            val wireId = lan.sentSessions.single().sessionId
            assertNotEquals(outgoing.sessionId, wireId)
            relay.events.emit(IncomingServerEvent.OfferReceived(outgoing.copy(sessionId = wireId, isIncoming = true), "1234", 0))
            runCurrent()
            val incomingOffer = events.filterIsInstance<IncomingServerEvent.OfferReceived>().single()
            val incomingId = incomingOffer.session.sessionId
            assertNotEquals(outgoing.sessionId, incomingId)
            composite.respondToOffer(outgoing.sessionId, true)
            assertEquals(emptyList(), lan.responses)
            composite.cancelSession(outgoing.sessionId)
            assertEquals(listOf(wireId), lan.cancellations)
            assertEquals(emptyList(), relay.cancellations)
            sending.cancel()
        }

    private class FakeTransport : PeerSessionTransport {
        val events = MutableSharedFlow<IncomingServerEvent>()
        val responses = mutableListOf<Pair<String, Boolean>>()
        val cancellations = mutableListOf<String>()
        val sentSessions = mutableListOf<TransferSession>()

        override fun observeIncomingEvents(): Flow<IncomingServerEvent> = events

        override suspend fun startServer(preferredPort: Int): Int = preferredPort

        override suspend fun stopServer() = Unit

        override fun sendOfferAndStream(
            session: TransferSession,
            verificationCode: String,
            approvalTimeoutMs: Long,
            chunkSizeBytes: Int,
        ): Flow<OutgoingTransferEvent> =
            flow {
                sentSessions.add(session)
                awaitCancellation()
            }

        override suspend fun respondToOffer(
            sessionId: String,
            accept: Boolean,
            busy: Boolean,
            reason: String?,
        ) {
            responses.add(sessionId to accept)
        }

        override suspend fun cancelSession(
            sessionId: String,
            reason: String?,
        ) {
            cancellations.add(sessionId)
        }
    }
}

package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal class CompositeDiscoveryDriver(
    private val primary: LocalDiscoveryDriver,
    private val secondary: LocalDiscoveryDriver?,
) : LocalDiscoveryDriver {
    override fun discoverPeers(): Flow<List<PeerDevice>> {
        if (secondary == null) return primary.discoverPeers()
        return channelFlow {
            val mutex = Mutex()
            var primaryPeers = emptyList<PeerDevice>()
            var secondaryPeers = emptyList<PeerDevice>()

            launch {
                primary.discoverPeers().collect { peers ->
                    mutex.withLock {
                        primaryPeers = peers
                        send(mergeDiscoveredPeers(primaryPeers, secondaryPeers))
                    }
                }
            }

            launch {
                secondary
                    .discoverPeers()
                    .catch {
                        // Keep native LAN discovery running if Web signaling is offline
                    }.collect { peers ->
                        mutex.withLock {
                            secondaryPeers = peers
                            send(mergeDiscoveredPeers(primaryPeers, secondaryPeers))
                        }
                    }
            }
        }
    }

    override fun updateLocalDeviceName(name: String) {
        primary.updateLocalDeviceName(name)
        secondary?.updateLocalDeviceName(name)
    }

    override suspend fun stop() {
        val ignoredPrimaryStopResult = runCatching { primary.stop() }
        val ignoredSecondaryStopResult = runCatching { secondary?.stop() }
    }
}

internal fun mergeDiscoveredPeers(
    lanPeers: List<PeerDevice>,
    relayPeers: List<PeerDevice>,
): List<PeerDevice> {
    if (relayPeers.isEmpty()) return lanPeers
    val lanSignatures = lanPeers.map { it.name.trim().lowercase() to it.os }.toSet()
    val filteredRelay =
        relayPeers.filter { peer ->
            peer.os == DeviceOS.WEB || (peer.name.trim().lowercase() to peer.os) !in lanSignatures
        }
    return lanPeers + filteredRelay
}

@OptIn(ExperimentalUuidApi::class)
internal class CompositePeerSessionTransport(
    private val primary: PeerSessionTransport,
    private val secondary: PeerSessionTransport?,
) : PeerSessionTransport {
    private data class Route(
        val transport: PeerSessionTransport,
        val wireId: String,
        val incoming: Boolean,
    )

    private val routes = mutableMapOf<String, Route>()
    private val sessionLock = Mutex()

    override fun observeIncomingEvents(): Flow<IncomingServerEvent> =
        merge(
            incomingEvents(primary),
            secondary?.let(::incomingEvents) ?: emptyFlow(),
        )

    private fun incomingEvents(transport: PeerSessionTransport): Flow<IncomingServerEvent> =
        transport.observeIncomingEvents().mapNotNull { event ->
            sessionLock.withLock {
                when (event) {
                    is IncomingServerEvent.OfferReceived -> {
                        val localId = Uuid.random().toString()
                        routes[localId] = Route(transport, event.session.sessionId, incoming = true)
                        event.copy(session = event.session.copy(sessionId = localId))
                    }
                    is IncomingServerEvent.ReceiveStarted ->
                        incomingId(transport, event.sessionId)?.let { event.copy(sessionId = it) }
                    is IncomingServerEvent.ReceiveProgress ->
                        incomingId(transport, event.sessionId)?.let { event.copy(sessionId = it) }
                    is IncomingServerEvent.ReceiveCompleted ->
                        incomingId(transport, event.sessionId)?.let {
                            routes.remove(it)
                            event.copy(sessionId = it)
                        }
                    is IncomingServerEvent.ReceiveFailed ->
                        incomingId(transport, event.sessionId)?.let {
                            routes.remove(it)
                            event.copy(sessionId = it)
                        }
                    is IncomingServerEvent.RemoteCancelled ->
                        incomingId(transport, event.sessionId)?.let {
                            routes.remove(it)
                            event.copy(sessionId = it)
                        }
                }
            }
        }

    // Called under sessionLock. A wire ID is meaningful only within its transport and direction.
    private fun incomingId(
        transport: PeerSessionTransport,
        wireId: String,
    ): String? = routes.entries.firstOrNull { it.value == Route(transport, wireId, incoming = true) }?.key

    override suspend fun startServer(preferredPort: Int): Int {
        val port = primary.startServer(preferredPort)
        secondary?.startServer(preferredPort)
        return port
    }

    override suspend fun stopServer() {
        val ignoredPrimaryStopResult = runCatching { primary.stopServer() }
        val ignoredSecondaryStopResult = runCatching { secondary?.stopServer() }
        sessionLock.withLock { routes.clear() }
    }

    override fun sendOfferAndStream(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long,
        chunkSizeBytes: Int,
    ): Flow<OutgoingTransferEvent> =
        channelFlow {
            val transport = secondary?.takeIf { WebRelayProtocol.isRelayPeerHost(session.peer.host) } ?: primary
            val route = Route(transport, Uuid.random().toString(), incoming = false)
            sessionLock.withLock { routes[session.sessionId] = route }
            try {
                transport
                    .sendOfferAndStream(
                        session = session.copy(sessionId = route.wireId),
                        verificationCode = verificationCode,
                        approvalTimeoutMs = approvalTimeoutMs,
                        chunkSizeBytes = chunkSizeBytes,
                    ).collect { send(it) }
            } finally {
                withContext(NonCancellable) {
                    sessionLock.withLock { routes.remove(session.sessionId) }
                }
            }
        }

    override suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) {
        val route =
            sessionLock.withLock {
                val current = routes[sessionId]?.takeIf { it.incoming } ?: return@withLock null
                if (!accept || busy) routes.remove(sessionId)
                current
            } ?: return
        route.transport.respondToOffer(route.wireId, accept, busy, reason)
    }

    override suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) {
        val route = sessionLock.withLock { routes.remove(sessionId) } ?: return
        route.transport.cancelSession(route.wireId, reason)
    }
}

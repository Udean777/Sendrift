package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
                    val merged =
                        mutex.withLock {
                            primaryPeers = peers
                            mergeDiscoveredPeers(primaryPeers, secondaryPeers)
                        }
                    send(merged)
                }
            }

            launch {
                secondary
                    .discoverPeers()
                    .catch {
                        // Keep native LAN discovery running if Web signaling is offline
                    }.collect { peers ->
                        val merged =
                            mutex.withLock {
                                secondaryPeers = peers
                                mergeDiscoveredPeers(primaryPeers, secondaryPeers)
                            }
                        send(merged)
                    }
            }
        }
    }

    override suspend fun stop() {
        runCatching { primary.stop() }
        runCatching { secondary?.stop() }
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

internal class CompositePeerSessionTransport(
    private val primary: PeerSessionTransport,
    private val secondary: PeerSessionTransport?,
) : PeerSessionTransport {
    private val relaySessionIds = mutableSetOf<String>()
    private val sessionLock = Mutex()

    override fun observeIncomingEvents(): Flow<IncomingServerEvent> {
        val sec = secondary ?: return primary.observeIncomingEvents()
        return merge(
            primary.observeIncomingEvents(),
            channelFlow {
                sec.observeIncomingEvents().collect { event ->
                    if (event is IncomingServerEvent.OfferReceived) {
                        sessionLock.withLock {
                            relaySessionIds.add(event.session.sessionId)
                        }
                    }
                    send(event)
                }
            },
        )
    }

    override suspend fun startServer(preferredPort: Int): Int {
        val port = primary.startServer(preferredPort)
        secondary?.startServer(preferredPort)
        return port
    }

    override suspend fun stopServer() {
        runCatching { primary.stopServer() }
        runCatching { secondary?.stopServer() }
    }

    override fun sendOfferAndStream(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long,
        chunkSizeBytes: Int,
    ): Flow<OutgoingTransferEvent> {
        val sec = secondary
        return if (sec != null && WebRelayProtocol.isRelayPeerHost(session.peer.host)) {
            channelFlow {
                sessionLock.withLock { relaySessionIds.add(session.sessionId) }
                sec
                    .sendOfferAndStream(
                        session = session,
                        verificationCode = verificationCode,
                        approvalTimeoutMs = approvalTimeoutMs,
                        chunkSizeBytes = chunkSizeBytes,
                    ).collect { send(it) }
            }
        } else {
            primary.sendOfferAndStream(
                session = session,
                verificationCode = verificationCode,
                approvalTimeoutMs = approvalTimeoutMs,
                chunkSizeBytes = chunkSizeBytes,
            )
        }
    }

    override suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) {
        val isRelay = sessionLock.withLock { sessionId in relaySessionIds }
        if (isRelay && secondary != null) {
            secondary.respondToOffer(sessionId, accept, busy, reason)
        } else {
            primary.respondToOffer(sessionId, accept, busy, reason)
        }
    }

    override suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) {
        val isRelay = sessionLock.withLock { relaySessionIds.remove(sessionId) }
        if (isRelay && secondary != null) {
            secondary.cancelSession(sessionId, reason)
        } else {
            primary.cancelSession(sessionId, reason)
        }
    }
}

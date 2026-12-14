package id.sendrift.com.features.transfer.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class PeerSessionRegistry<T : PeerFrameTransport> {
    data class Handle<T : PeerFrameTransport>(
        val transport: T,
        val decisionDeferred: CompletableDeferred<WireOfferResponse>? = null,
    )

    private val mutex = Mutex()
    private val sessions = mutableMapOf<String, Handle<T>>()

    suspend fun register(
        sessionId: String,
        transport: T,
        decisionDeferred: CompletableDeferred<WireOfferResponse>? = null,
        overwrite: Boolean = false,
    ): Boolean =
        mutex.withLock {
            if (!overwrite && sessions.containsKey(sessionId)) {
                false
            } else {
                sessions[sessionId] = Handle(transport, decisionDeferred)
                true
            }
        }

    suspend fun unregister(sessionId: String) {
        mutex.withLock {
            sessions.remove(sessionId)
        }
    }

    suspend fun unregister(
        sessionId: String,
        transport: T,
    ) {
        mutex.withLock {
            if (sessions[sessionId]?.transport === transport) {
                sessions.remove(sessionId)
            }
        }
    }

    suspend fun drainAll(): List<Pair<String, Handle<T>>> =
        mutex.withLock {
            val copy = sessions.entries.map { it.key to it.value }
            sessions.clear()
            copy
        }

    suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) {
        val decision =
            when {
                busy -> PeerWireProtocol.DECISION_BUSY
                accept -> PeerWireProtocol.DECISION_ACCEPTED
                else -> PeerWireProtocol.DECISION_DECLINED
            }
        val handle = mutex.withLock { sessions[sessionId] }
        handle?.decisionDeferred?.complete(
            WireOfferResponse(sessionId = sessionId, decision = decision, reason = reason),
        )
    }

    suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) {
        val handle = mutex.withLock { sessions.remove(sessionId) } ?: return
        handle.decisionDeferred?.complete(
            WireOfferResponse(sessionId = sessionId, decision = PeerWireProtocol.DECISION_DECLINED, reason = reason),
        )
        try {
            handle.transport.sendCancel(sessionId, reason)
        } finally {
            handle.transport.close()
        }
    }
}

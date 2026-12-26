package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.data.relay.RelayIncomingSessionManager
import id.sendrift.com.features.transfer.data.relay.RelayOutgoingSessionSender
import id.sendrift.com.features.transfer.data.relay.RelayWebSocketClient
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import id.sendrift.com.features.transfer.domain.RelayDiscovery
import id.sendrift.com.features.transfer.domain.RelayInvitation
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

internal class WebRelayBridge(
    signalingUrl: String,
    identity: LocalDeviceIdentity,
    storage: PlatformTransferStorage,
    parentScope: CoroutineScope,
    identityProvider: () -> LocalDeviceIdentity = { identity },
) : RelayDiscovery {
    private val json = WebRelayProtocol.json
    private val peersFlow = MutableStateFlow<List<PeerDevice>>(emptyList())
    private val sessionMutex = Mutex()

    private val wsClient =
        RelayWebSocketClient(
            signalingUrl = signalingUrl,
            identity = identity,
            parentScope = parentScope,
            onTextMessage = ::handleServerText,
            onBinaryMessage = ::handleServerBinary,
            onDisconnected = {
                peersFlow.value = emptyList()
                failDisconnectedSessions(peerId = null)
            },
            onRoomSwitched = { peersFlow.value = emptyList() },
            identityProvider = identityProvider,
        )

    private val incomingManager =
        RelayIncomingSessionManager(
            storage = storage,
            transport = wsClient,
            parentScope = parentScope,
            sessionMutex = sessionMutex,
        )

    private val outgoingSender =
        RelayOutgoingSessionSender(
            identity = identity,
            storage = storage,
            transport = wsClient,
            sessionMutex = sessionMutex,
            identityProvider = identityProvider,
        )

    override val connectionStatus: StateFlow<RelayConnectionStatus> = wsClient.connectionStatus
    override val privateRelayEnabled: StateFlow<Boolean> = wsClient.privateRelayEnabled

    fun discoveryDriver(): LocalDiscoveryDriver = BridgeDiscoveryDriver()

    fun sessionTransport(): PeerSessionTransport = BridgePeerSessionTransport()

    override suspend fun createPrivateInvite(): RelayInvitation = wsClient.createPrivateInvite()

    override fun normalizeRoomCode(rawCode: String): String? = WebRelayProtocol.normalizeRoomCode(rawCode)

    override fun switchRoom(code: String?) {
        wsClient.switchRoom(code)
    }

    suspend fun close() {
        wsClient.close()
    }

    private suspend fun failDisconnectedSessions(peerId: String?) {
        val reason = if (peerId == null) "Connection lost. Please try again." else "The other device disconnected"
        sessionMutex.withLock {
            outgoingSender.failDisconnectedLocked(peerId, reason)
        }
        incomingManager.failDisconnected(peerId)
    }

    private suspend fun handleServerText(raw: String) {
        val msg = runCatching { json.decodeFromString<WsServerMessageDto>(raw) }.getOrNull() ?: return
        when (msg.type) {
            "welcome" -> wsClient.markConnected(msg.privateRelayEnabled)

            "peers" -> {
                peersFlow.value = msg.peers.map { it.toPeerDevice() }
            }

            "peer-joined" -> {
                val added = msg.peer?.toPeerDevice() ?: return
                peersFlow.value = peersFlow.value.filterNot { it.id == added.id } + added
            }

            "peer-updated" -> {
                val updated = msg.peer?.toPeerDevice() ?: return
                peersFlow.value = peersFlow.value.map { if (it.id == updated.id) updated else it }
            }

            "peer-left" -> {
                val leftId = msg.peerId ?: return
                peersFlow.value = peersFlow.value.filterNot { it.id == "ws:$leftId" }
                failDisconnectedSessions(leftId)
            }

            "relay-control" -> {
                val fromPeerId = msg.fromPeerId ?: return
                val payload = msg.payload ?: return
                handleRelayControl(fromPeerId, payload)
            }
        }
    }

    private suspend fun handleServerBinary(rawBytes: ByteArray) {
        val (fromPeerId, itemId, data) = WebRelayProtocol.decodeRelayBinaryChunk(rawBytes) ?: return
        incomingManager.handleBinaryChunk(fromPeerId, itemId, data)
    }

    private suspend fun handleRelayControl(
        fromPeerId: String,
        payload: JsonObject,
    ) {
        val controlType = (payload["type"] as? JsonPrimitive)?.content ?: return
        when (controlType) {
            "OFFER" -> {
                val offer = runCatching { json.decodeFromJsonElement<WebWireOffer>(payload) }.getOrNull() ?: return
                incomingManager.handleOffer(fromPeerId, offer) { outgoingSender.hasActiveSessionLocked() }
            }

            "RESPONSE" -> {
                val resp = runCatching { json.decodeFromJsonElement<WebWireResponse>(payload) }.getOrNull() ?: return
                outgoingSender.handleResponse(fromPeerId, resp)
            }

            "FILE_START" -> {
                val event = runCatching { json.decodeFromJsonElement<WebWireFileEvent>(payload) }.getOrNull() ?: return
                incomingManager.handleFileStart(fromPeerId, event)
            }

            "FILE_END" -> {
                val event = runCatching { json.decodeFromJsonElement<WebWireFileEvent>(payload) }.getOrNull() ?: return
                incomingManager.handleFileEnd(fromPeerId, event)
            }

            "PROGRESS_ACK" -> {
                val ack = runCatching { json.decodeFromJsonElement<WebWireProgressAck>(payload) }.getOrNull() ?: return
                outgoingSender.handleProgressAck(fromPeerId, ack)
            }

            "SESSION_ACK" -> {
                val ack = runCatching { json.decodeFromJsonElement<WebWireSessionAck>(payload) }.getOrNull() ?: return
                outgoingSender.handleSessionAck(fromPeerId, ack)
            }

            "CANCEL" -> {
                val cancel = runCatching { json.decodeFromJsonElement<WebWireCancel>(payload) }.getOrNull() ?: return
                if (!incomingManager.handleRemoteCancel(fromPeerId, cancel.sessionId, cancel.reason)) {
                    outgoingSender.handleRemoteCancel(fromPeerId, cancel)
                }
            }
        }
    }

    private inner class BridgeDiscoveryDriver : LocalDiscoveryDriver {
        override fun discoverPeers(): Flow<List<PeerDevice>> =
            flow {
                wsClient.ensureConnected()
                peersFlow.collect { emit(it) }
            }

        override suspend fun stop() {
            wsClient.stopConnection()
        }

        override fun updateLocalDeviceName(name: String) {
            wsClient.sendRename(name)
        }
    }

    private inner class BridgePeerSessionTransport : PeerSessionTransport {
        override fun observeIncomingEvents(): Flow<IncomingServerEvent> = incomingManager.observeIncomingEvents()

        override suspend fun startServer(preferredPort: Int): Int {
            wsClient.ensureConnected()
            return preferredPort
        }

        override suspend fun stopServer() = Unit

        override fun sendOfferAndStream(
            session: TransferSession,
            verificationCode: String,
            approvalTimeoutMs: Long,
            chunkSizeBytes: Int,
        ): Flow<OutgoingTransferEvent> =
            outgoingSender.sendOfferAndStream(
                session = session,
                verificationCode = verificationCode,
                approvalTimeoutMs = approvalTimeoutMs,
                chunkSizeBytes = chunkSizeBytes,
            )

        override suspend fun respondToOffer(
            sessionId: String,
            accept: Boolean,
            busy: Boolean,
            reason: String?,
        ) {
            incomingManager.respondToOffer(sessionId, accept, busy, reason)
        }

        override suspend fun cancelSession(
            sessionId: String,
            reason: String?,
        ) {
            val targetPeerId =
                sessionMutex.withLock {
                    incomingManager.cancelIncomingLocked(sessionId)
                        ?: outgoingSender.cancelOutgoingLocked(sessionId, reason)
                } ?: return

            val ignoredSendResult =
                runCatching {
                    wsClient.sendControl(
                        targetPeerId,
                        json.encodeToJsonElement(WebWireCancel(sessionId = sessionId, reason = reason)).jsonObject,
                    )
                }
        }
    }
}

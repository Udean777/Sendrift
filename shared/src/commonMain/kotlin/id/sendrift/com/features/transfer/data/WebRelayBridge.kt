package id.sendrift.com.features.transfer.data

import id.sendrift.com.core.network.createPlatformHttpClientEngine
import id.sendrift.com.core.time.currentTimeMillis
import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.MAX_TEXT_PREVIEW_BYTES
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.isTextLikeFile
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.http.URLBuilder
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class WebRelayBridge(
    private val signalingUrl: String,
    private val identity: LocalDeviceIdentity,
    private val storage: PlatformTransferStorage,
    private val parentScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val json = WebRelayProtocol.json
    private val client: HttpClient by lazy {
        HttpClient(createPlatformHttpClientEngine()) {
            install(WebSockets)
        }
    }

    private val peersFlow = MutableStateFlow<List<PeerDevice>>(emptyList())
    private val incomingEventsFlow = MutableSharedFlow<IncomingServerEvent>(extraBufferCapacity = 64)
    private val connectionMutex = Mutex()
    private val sessionMutex = Mutex()

    private var connectionJob: Job? = null
    private var activeSocket: DefaultClientWebSocketSession? = null

    private var outgoingResponseWaiter: Pair<String, CompletableDeferred<WebWireResponse>>? = null
    private var outgoingAckWaiter: Pair<String, CompletableDeferred<Unit>>? = null
    private var outgoingCancelledSessionId: String? = null

    private var incomingSession: IncomingRelaySession? = null

    fun discoveryDriver(): LocalDiscoveryDriver = BridgeDiscoveryDriver()

    fun sessionTransport(): PeerSessionTransport = BridgePeerSessionTransport()

    fun close() {
        connectionJob?.cancel()
        connectionJob = null
        activeSocket = null
        runCatching { client.close() }
    }

    private suspend fun ensureConnected() {
        connectionMutex.withLock {
            if (connectionJob?.isActive == true) return
            connectionJob =
                parentScope.launch {
                    runConnectionLoop()
                }
        }
    }

    private suspend fun stopConnection() {
        connectionMutex.withLock {
            connectionJob?.cancel()
            connectionJob = null
            activeSocket = null
            peersFlow.value = emptyList()
        }
    }

    private suspend fun runConnectionLoop() {
        var attempt = 0
        while (parentScope.isActive) {
            try {
                val targetUrl = buildTargetUrl()
                client.webSocket(
                    urlString = targetUrl,
                    request = {
                        header("X-Sendrift-Client", "native")
                    },
                ) {
                    activeSocket = this
                    attempt = 0
                    val heartbeatJob =
                        launch {
                            while (isActive) {
                                delay(25_000L.milliseconds)
                                runCatching { send(Frame.Text("""{"type":"ping"}""")) }
                            }
                        }
                    try {
                        for (frame in incoming) {
                            when (frame) {
                                is Frame.Text -> handleServerText(frame.readText())
                                is Frame.Binary -> handleServerBinary(frame.readBytes())
                                else -> Unit
                            }
                        }
                    } finally {
                        heartbeatJob.cancel()
                        if (activeSocket === this) {
                            activeSocket = null
                        }
                        peersFlow.value = emptyList()
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                peersFlow.value = emptyList()
            }
            val backoffMs = min(10_000L, 1_000L * (1L shl attempt.coerceAtMost(4)))
            attempt++
            delay(backoffMs.milliseconds)
        }
    }

    private fun buildTargetUrl(): String =
        URLBuilder(signalingUrl)
            .apply {
                parameters.append("name", identity.name)
                parameters.append("os", identity.os.name)
                parameters.append("transport", "relay")
            }.buildString()

    private suspend fun handleServerText(raw: String) {
        val msg = runCatching { json.decodeFromString<WsServerMessageDto>(raw) }.getOrNull() ?: return
        when (msg.type) {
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
            }

            "relay-control" -> {
                val fromPeerId = msg.fromPeerId ?: return
                val payload = msg.payload ?: return
                handleRelayControl(fromPeerId, payload)
            }
        }
    }

    private suspend fun handleServerBinary(rawBytes: ByteArray) {
        val (fromPeerId, envelopePayload) = WebRelayProtocol.decodeRelayEnvelope(rawBytes) ?: return
        val chunk = WebRelayProtocol.decodeWebChunkFrame(envelopePayload) ?: return
        val (itemId, data) = chunk

        val progressInfo =
            sessionMutex.withLock {
                val active = incomingSession ?: return@withLock null
                if (!active.accepted || active.remotePeerId != fromPeerId) return@withLock null
                val itemState = active.items[itemId] ?: return@withLock null
                Pair(active, itemState)
            } ?: return

        val (active, itemState) = progressInfo
        val target = itemState.target
        if (target != null) {
            target.writeChunk(data)
        } else {
            itemState.inlineBytes.addAll(data.toList())
        }
        itemState.bytesReceived += data.size.toLong()
        active.totalBytesReceived += data.size.toLong()

        val elapsedSeconds =
            active.startMark
                .elapsedNow()
                .inWholeMilliseconds
                .coerceAtLeast(1L) / 1000.0
        val throughput = (active.totalBytesReceived / elapsedSeconds).toLong().coerceAtLeast(0L)
        incomingEventsFlow.tryEmit(
            IncomingServerEvent.ReceiveProgress(
                sessionId = active.session.sessionId,
                update = ChunkProgress(itemId = itemId, bytesTransferred = itemState.bytesReceived, throughputBytesPerSecond = throughput),
            ),
        )
    }

    private suspend fun handleRelayControl(
        fromPeerId: String,
        payload: JsonObject,
    ) {
        val controlType = payload["type"]?.jsonPrimitive?.content ?: return
        when (controlType) {
            "OFFER" -> {
                val offer = runCatching { json.decodeFromJsonElement<WebWireOffer>(payload) }.getOrNull() ?: return
                val isBusy =
                    sessionMutex.withLock {
                        incomingSession != null || outgoingResponseWaiter != null || outgoingAckWaiter != null
                    }
                if (isBusy) {
                    sendRelayControl(
                        targetPeerId = fromPeerId,
                        payload = json.encodeToJsonElement(WebWireResponse(sessionId = offer.sessionId, decision = "BUSY")).jsonObject,
                    )
                    return
                }

                val session = offer.toIncomingTransferSession(fromPeerId)
                val relayItems =
                    session.items.associate { item ->
                        item.id to IncomingRelayItemState(item = item)
                    }
                sessionMutex.withLock {
                    incomingSession =
                        IncomingRelaySession(
                            session = session,
                            remotePeerId = fromPeerId,
                            items = relayItems,
                            startMark = TimeSource.Monotonic.markNow(),
                        )
                }
                val expiresAtMs = currentTimeMillis().let { if (it > 0L) it + 45_000L else 45_000L }
                incomingEventsFlow.tryEmit(
                    IncomingServerEvent.OfferReceived(
                        session = session,
                        verificationCode = offer.verificationCode,
                        expiresAtMs = expiresAtMs,
                    ),
                )
            }

            "RESPONSE" -> {
                val resp = runCatching { json.decodeFromJsonElement<WebWireResponse>(payload) }.getOrNull() ?: return
                val waiter =
                    sessionMutex.withLock {
                        outgoingResponseWaiter?.takeIf { it.first == resp.sessionId }?.also {
                            outgoingResponseWaiter = null
                        }
                    }
                waiter?.second?.complete(resp)
            }

            "FILE_START" -> {
                val event = runCatching { json.decodeFromJsonElement<WebWireFileEvent>(payload) }.getOrNull() ?: return
                val itemState =
                    sessionMutex.withLock {
                        incomingSession
                            ?.takeIf { it.session.sessionId == event.sessionId && it.accepted }
                            ?.items
                            ?.get(event.itemId)
                    } ?: return
                val isInline = itemState.item.kind == TransferItemKind.TEXT || itemState.item.kind == TransferItemKind.LINK
                if (!isInline && itemState.target == null) {
                    itemState.target = storage.openIncomingTarget(itemState.item)
                }
            }

            "FILE_END" -> {
                val event = runCatching { json.decodeFromJsonElement<WebWireFileEvent>(payload) }.getOrNull() ?: return
                val active =
                    sessionMutex.withLock {
                        incomingSession?.takeIf { it.session.sessionId == event.sessionId && it.accepted }
                    } ?: return
                val itemState = active.items[event.itemId] ?: return
                itemState.completed = true

                val target = itemState.target
                if (target != null) {
                    val result = target.commit()
                    itemState.savedUri = result.savedUri
                    if (result.savedFileName != null) {
                        itemState.savedFileName = result.savedFileName
                    }
                    if (itemState.item.textContent == null &&
                        itemState.bytesReceived in 1L..MAX_TEXT_PREVIEW_BYTES &&
                        isTextLikeFile(itemState.item.fileName, itemState.item.mimeType)
                    ) {
                        val previewBytes =
                            if (itemState.inlineBytes.isNotEmpty()) {
                                itemState.inlineBytes.toByteArray()
                            } else {
                                null
                            }
                        if (previewBytes != null) {
                            itemState.textPreview = previewBytes.decodeToString()
                        }
                    }
                } else if (itemState.inlineBytes.isNotEmpty()) {
                    itemState.textPreview = itemState.inlineBytes.toByteArray().decodeToString()
                }

                if (active.items.values.all { it.completed }) {
                    val finalItems =
                        active.session.items.map { base ->
                            val state = active.items[base.id]
                            if (state == null) {
                                base
                            } else {
                                base.copy(
                                    fileName = state.savedFileName ?: base.fileName,
                                    bytesTransferred = state.bytesReceived.coerceAtLeast(base.sizeBytes),
                                    localUri = state.savedUri ?: base.localUri,
                                    textContent = state.textPreview ?: base.textContent,
                                )
                            }
                        }
                    sendRelayControl(
                        targetPeerId = active.remotePeerId,
                        payload = json.encodeToJsonElement(WebWireSessionAck(sessionId = active.session.sessionId)).jsonObject,
                    )
                    sessionMutex.withLock {
                        if (incomingSession?.session?.sessionId == active.session.sessionId) {
                            incomingSession = null
                        }
                    }
                    incomingEventsFlow.tryEmit(
                        IncomingServerEvent.ReceiveCompleted(
                            sessionId = active.session.sessionId,
                            savedItems = finalItems,
                        ),
                    )
                }
            }

            "SESSION_ACK" -> {
                val ack = runCatching { json.decodeFromJsonElement<WebWireSessionAck>(payload) }.getOrNull() ?: return
                val waiter =
                    sessionMutex.withLock {
                        outgoingAckWaiter?.takeIf { it.first == ack.sessionId }?.also {
                            outgoingAckWaiter = null
                        }
                    }
                waiter?.second?.complete(Unit)
            }

            "CANCEL" -> {
                val cancel = runCatching { json.decodeFromJsonElement<WebWireCancel>(payload) }.getOrNull() ?: return
                val cancelledIncoming =
                    sessionMutex.withLock {
                        if (incomingSession?.session?.sessionId == cancel.sessionId) {
                            val removed = incomingSession
                            incomingSession = null
                            removed
                        } else {
                            if (outgoingResponseWaiter?.first == cancel.sessionId) {
                                outgoingCancelledSessionId = cancel.sessionId
                                outgoingResponseWaiter?.second?.complete(
                                    WebWireResponse(sessionId = cancel.sessionId, decision = "DECLINED", reason = cancel.reason),
                                )
                                outgoingResponseWaiter = null
                            }
                            if (outgoingAckWaiter?.first == cancel.sessionId) {
                                outgoingCancelledSessionId = cancel.sessionId
                                outgoingAckWaiter?.second?.complete(Unit)
                                outgoingAckWaiter = null
                            }
                            null
                        }
                    }
                if (cancelledIncoming != null) {
                    cancelledIncoming.items.values.forEach { item ->
                        runCatching { item.target?.abort() }
                    }
                    incomingEventsFlow.tryEmit(
                        IncomingServerEvent.RemoteCancelled(
                            sessionId = cancel.sessionId,
                            reason = cancel.reason,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun sendRelayControl(
        targetPeerId: String,
        payload: JsonObject,
    ) {
        val socket = activeSocket ?: throw IllegalStateException("Web signaling connection unavailable")
        val envelope = WsRelayControlOutgoingDto(targetPeerId = targetPeerId, payload = payload)
        socket.send(Frame.Text(json.encodeToString(envelope)))
    }

    private suspend fun sendRelayBinary(
        targetPeerId: String,
        chunkFrame: ByteArray,
    ) {
        val socket = activeSocket ?: throw IllegalStateException("Web signaling connection unavailable")
        socket.send(Frame.Binary(fin = true, data = WebRelayProtocol.encodeRelayEnvelope(targetPeerId, chunkFrame)))
    }

    private inner class BridgeDiscoveryDriver : LocalDiscoveryDriver {
        override fun discoverPeers(): Flow<List<PeerDevice>> =
            flow {
                ensureConnected()
                peersFlow.collect { emit(it) }
            }

        override suspend fun stop() {
            stopConnection()
        }
    }

    private inner class BridgePeerSessionTransport : PeerSessionTransport {
        override fun observeIncomingEvents(): Flow<IncomingServerEvent> = incomingEventsFlow.asSharedFlow()

        override suspend fun startServer(preferredPort: Int): Int {
            ensureConnected()
            return preferredPort
        }

        override suspend fun stopServer() {
            // Connection lifecycle is controlled by discovery/app stop
        }

        override fun sendOfferAndStream(
            session: TransferSession,
            verificationCode: String,
            approvalTimeoutMs: Long,
            chunkSizeBytes: Int,
        ): Flow<OutgoingTransferEvent> =
            flow {
                val remotePeerId =
                    WebRelayProtocol.extractRelayPeerId(session.peer.host)
                        ?: run {
                            emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Failed("Invalid Web peer address")))
                            return@flow
                        }

                emit(OutgoingTransferEvent.WaitingForApproval)
                val responseDeferred = CompletableDeferred<WebWireResponse>()
                val ackDeferred = CompletableDeferred<Unit>()
                sessionMutex.withLock {
                    outgoingCancelledSessionId = null
                    outgoingResponseWaiter = session.sessionId to responseDeferred
                    outgoingAckWaiter = session.sessionId to ackDeferred
                }

                try {
                    val offer =
                        WebWireOffer(
                            sessionId = session.sessionId,
                            verificationCode = verificationCode,
                            senderName = identity.name,
                            senderOs = identity.os.name,
                            items = session.items.map { it.toWebWireMeta() },
                        )
                    sendRelayControl(remotePeerId, json.encodeToJsonElement(offer).jsonObject)

                    val response = withTimeoutOrNull(approvalTimeoutMs.milliseconds) { responseDeferred.await() }
                    if (response == null) {
                        runCatching {
                            sendRelayControl(
                                remotePeerId,
                                json
                                    .encodeToJsonElement(
                                        WebWireCancel(sessionId = session.sessionId, reason = "Approval timed out"),
                                    ).jsonObject,
                            )
                        }
                        emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.TimedOut))
                        return@flow
                    }

                    val wasCancelled = sessionMutex.withLock { outgoingCancelledSessionId == session.sessionId }
                    if (wasCancelled) {
                        emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                        return@flow
                    }

                    when (response.decision) {
                        "ACCEPTED" -> emit(OutgoingTransferEvent.PeerAccepted)
                        "BUSY" -> {
                            emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Busy(response.reason)))
                            return@flow
                        }

                        else -> {
                            emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Declined(response.reason)))
                            return@flow
                        }
                    }

                    val startMark = TimeSource.Monotonic.markNow()
                    var totalSent = 0L
                    val effectiveChunkSize = chunkSizeBytes.coerceIn(4_096, RELAY_CHUNK_SIZE_BYTES)
                    val buffer = ByteArray(effectiveChunkSize)
                    val completedItems = mutableListOf<TransferItem>()

                    for (item in session.items) {
                        if (sessionMutex.withLock { outgoingCancelledSessionId == session.sessionId }) {
                            emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                            return@flow
                        }

                        sendRelayControl(
                            remotePeerId,
                            json
                                .encodeToJsonElement(
                                    WebWireFileEvent(type = "FILE_START", sessionId = session.sessionId, itemId = item.id),
                                ).jsonObject,
                        )

                        var itemTransferred = 0L
                        val textBytes = item.textContent?.encodeToByteArray()
                        if (textBytes != null && item.localUri.isNullOrBlank()) {
                            var offset = 0
                            while (offset < textBytes.size) {
                                val len = min(effectiveChunkSize, textBytes.size - offset)
                                val chunkFrame = WebRelayProtocol.encodeWebChunkFrame(item.id, textBytes, len, offset)
                                sendRelayBinary(remotePeerId, chunkFrame)
                                offset += len
                                itemTransferred += len.toLong()
                                totalSent += len.toLong()
                                val elapsedSec = startMark.elapsedNow().inWholeMilliseconds.coerceAtLeast(1L) / 1000.0
                                emit(
                                    OutgoingTransferEvent.Progress(
                                        ChunkProgress(
                                            itemId = item.id,
                                            bytesTransferred = itemTransferred,
                                            throughputBytesPerSecond = (totalSent / elapsedSec).toLong(),
                                        ),
                                    ),
                                )
                            }
                        } else {
                            val reader = storage.openOutgoingReader(item)
                            try {
                                while (true) {
                                    if (sessionMutex.withLock { outgoingCancelledSessionId == session.sessionId }) {
                                        emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Cancelled))
                                        return@flow
                                    }
                                    val read = reader.readChunk(buffer, buffer.size)
                                    if (read <= 0) break
                                    val chunkFrame = WebRelayProtocol.encodeWebChunkFrame(item.id, buffer, read, 0)
                                    sendRelayBinary(remotePeerId, chunkFrame)
                                    itemTransferred += read.toLong()
                                    totalSent += read.toLong()
                                    val elapsedSec = startMark.elapsedNow().inWholeMilliseconds.coerceAtLeast(1L) / 1000.0
                                    emit(
                                        OutgoingTransferEvent.Progress(
                                            ChunkProgress(
                                                itemId = item.id,
                                                bytesTransferred = itemTransferred,
                                                throughputBytesPerSecond = (totalSent / elapsedSec).toLong(),
                                            ),
                                        ),
                                    )
                                }
                            } finally {
                                reader.close()
                            }
                        }

                        sendRelayControl(
                            remotePeerId,
                            json
                                .encodeToJsonElement(
                                    WebWireFileEvent(type = "FILE_END", sessionId = session.sessionId, itemId = item.id),
                                ).jsonObject,
                        )
                        completedItems.add(item.copy(bytesTransferred = itemTransferred.coerceAtLeast(item.sizeBytes)))
                    }

                    withTimeoutOrNull(5_000L.milliseconds) { ackDeferred.await() }
                    emit(OutgoingTransferEvent.Completed(completedItems))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Throwable) {
                    emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.Failed(err.message ?: "Relay transfer failed")))
                } finally {
                    sessionMutex.withLock {
                        if (outgoingResponseWaiter?.first == session.sessionId) outgoingResponseWaiter = null
                        if (outgoingAckWaiter?.first == session.sessionId) outgoingAckWaiter = null
                    }
                }
            }

        override suspend fun respondToOffer(
            sessionId: String,
            accept: Boolean,
            busy: Boolean,
            reason: String?,
        ) {
            val active =
                sessionMutex.withLock {
                    val current = incomingSession?.takeIf { it.session.sessionId == sessionId } ?: return
                    if (accept) {
                        current.accepted = true
                        current.startMark = TimeSource.Monotonic.markNow()
                    } else {
                        incomingSession = null
                    }
                    current
                }
            val decision =
                when {
                    busy -> "BUSY"
                    accept -> "ACCEPTED"
                    else -> "DECLINED"
                }
            runCatching {
                sendRelayControl(
                    active.remotePeerId,
                    json.encodeToJsonElement(WebWireResponse(sessionId = sessionId, decision = decision, reason = reason)).jsonObject,
                )
            }
            if (accept) {
                incomingEventsFlow.tryEmit(IncomingServerEvent.ReceiveStarted(sessionId))
            }
        }

        override suspend fun cancelSession(
            sessionId: String,
            reason: String?,
        ) {
            val targetPeerId =
                sessionMutex.withLock {
                    outgoingCancelledSessionId = sessionId
                    val incoming = incomingSession?.takeIf { it.session.sessionId == sessionId }
                    if (incoming != null) {
                        incomingSession = null
                        incoming.items.values.forEach { item ->
                            runCatching { item.target?.abort() }
                        }
                        incoming.remotePeerId
                    } else {
                        outgoingResponseWaiter?.takeIf { it.first == sessionId }?.second?.complete(
                            WebWireResponse(sessionId = sessionId, decision = "DECLINED", reason = reason),
                        )
                        outgoingResponseWaiter = null
                        outgoingAckWaiter?.takeIf { it.first == sessionId }?.second?.complete(Unit)
                        outgoingAckWaiter = null
                        peersFlow.value.firstOrNull()?.let { WebRelayProtocol.extractRelayPeerId(it.host) }
                    }
                } ?: return

            runCatching {
                sendRelayControl(
                    targetPeerId,
                    json.encodeToJsonElement(WebWireCancel(sessionId = sessionId, reason = reason)).jsonObject,
                )
            }
        }
    }

    private class IncomingRelaySession(
        val session: TransferSession,
        val remotePeerId: String,
        val items: Map<String, IncomingRelayItemState>,
        var startMark: TimeMark,
        var accepted: Boolean = false,
        var totalBytesReceived: Long = 0L,
    )

    private class IncomingRelayItemState(
        val item: TransferItem,
        var target: IncomingItemTarget? = null,
        val inlineBytes: MutableList<Byte> = mutableListOf(),
        var bytesReceived: Long = 0L,
        var completed: Boolean = false,
        var savedUri: String? = null,
        var savedFileName: String? = null,
        var textPreview: String? = null,
    )
}

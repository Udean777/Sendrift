package id.sendrift.com.features.transfer.data.relay

import id.sendrift.com.core.network.createPlatformHttpClientEngine
import id.sendrift.com.features.transfer.data.WebRelayProtocol
import id.sendrift.com.features.transfer.data.WsRelayControlOutgoingDto
import id.sendrift.com.features.transfer.data.WsServerMessageDto
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import id.sendrift.com.features.transfer.domain.RelayInvitation
import io.ktor.client.HttpClient
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.concurrent.Volatile
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

internal interface RelayTransportLink {
    suspend fun sendControl(
        targetPeerId: String,
        payload: JsonObject,
    )

    suspend fun sendBinary(
        targetPeerId: String,
        chunkFrame: ByteArray,
    )
}

internal class RelayWebSocketClient(
    private val signalingUrl: String,
    private val identity: LocalDeviceIdentity,
    private val parentScope: CoroutineScope,
    private val onTextMessage: suspend (String) -> Unit,
    private val onBinaryMessage: suspend (ByteArray) -> Unit,
    private val onDisconnected: suspend () -> Unit,
    private val onRoomSwitched: () -> Unit,
    private val identityProvider: () -> LocalDeviceIdentity = { identity },
) : RelayTransportLink {
    private val json = WebRelayProtocol.json
    private val httpClient =
        lazy {
            HttpClient(createPlatformHttpClientEngine()) {
                install(WebSockets)
            }
        }

    private class RoomSelection(
        val code: String?,
    ) {
        val invite = code?.let(PrivateRelayInvitation::parse)
        var resumeToken: String? = null
    }

    @Serializable
    private data class PrivateRoomTokens(
        val pair: String,
        val hostToken: String,
        val guestToken: String,
        val inviteExpiresAt: Long? = null,
    )

    suspend fun createPrivateInvite(): RelayInvitation {
        val endpoint =
            privateUrl("/v2/pairs", null, null).apply {
                protocol = if (protocol == URLProtocol.WSS) URLProtocol.HTTPS else URLProtocol.HTTP
            }
        val response =
            httpClient.value.post(endpoint.buildString()) {
                header("X-Sendrift-Client", "native")
            }
        check(response.status.isSuccess()) { "Couldn’t create a private room." }
        val tokens = json.decodeFromString<PrivateRoomTokens>(response.bodyAsText())
        val key = privateRelayRandomKey()
        val host = PrivateRelayInvitation(tokens.pair, tokens.hostToken, key, true).format()
        val guest = PrivateRelayInvitation(tokens.pair, tokens.guestToken, key, false).format()
        require(PrivateRelayInvitation.parse(host) != null && PrivateRelayInvitation.parse(guest) != null)
        return RelayInvitation(host, guest, tokens.inviteExpiresAt)
    }

    private val roomSelection = MutableStateFlow(RoomSelection(null))
    private val status = MutableStateFlow(RelayConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<RelayConnectionStatus> = status.asStateFlow()
    private val privateAvailable = MutableStateFlow(false)
    val privateRelayEnabled: StateFlow<Boolean> = privateAvailable.asStateFlow()

    private val connectionMutex = Mutex()
    private var closed = false
    private var connectionJob: Job? = null

    private class ActiveConnection(
        val room: RoomSelection,
        val socket: DefaultClientWebSocketSession,
        val privateSession: PrivateRelaySession?,
    )

    @Volatile
    private var activeConnection: ActiveConnection? = null
    private val sendMutex = Mutex()

    fun markConnected(privateEnabled: Boolean) {
        privateAvailable.value = privateEnabled
        status.value = RelayConnectionStatus.CONNECTED
    }

    fun switchRoom(code: String?) {
        if (roomSelection.value.code == code) return
        onRoomSwitched()
        if (status.value != RelayConnectionStatus.DISCONNECTED) {
            status.value = RelayConnectionStatus.CONNECTING
        }
        roomSelection.value = RoomSelection(code)
    }

    fun sendRename(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val connection = activeConnection ?: return
        if (connection.privateSession != null) return
        parentScope.launch {
            try {
                sendMutex.withLock {
                    if (activeConnection === connection) {
                        val payload = json.encodeToString(WsRenameOutgoingDto(name = trimmed))
                        connection.socket.send(Frame.Text(payload))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort rename broadcast while connected
            }
        }
    }

    suspend fun ensureConnected() {
        connectionMutex.withLock {
            if (closed || connectionJob?.isActive == true) return
            connectionJob =
                parentScope.launch {
                    roomSelection.collectLatest { runConnectionLoop(it) }
                }
        }
    }

    suspend fun stopConnection() {
        connectionMutex.withLock { disconnect() }
    }

    suspend fun close() {
        connectionMutex.withLock {
            closed = true
            disconnect()
            if (httpClient.isInitialized()) httpClient.value.close()
        }
    }

    override suspend fun sendControl(
        targetPeerId: String,
        payload: JsonObject,
    ) {
        sendMutex.withLock {
            val connection = connectionFor(targetPeerId)
            val socket = connection.socket
            val cipher = connection.privateSession
            if (cipher == null) {
                val envelope = WsRelayControlOutgoingDto(targetPeerId = targetPeerId, payload = payload)
                socket.send(Frame.Text(json.encodeToString(envelope)))
            } else {
                val ciphertext = cipher.seal(targetPeerId, byteArrayOf(1) + json.encodeToString(payload).encodeToByteArray())
                check(activeConnection === connection) { "Private relay session changed" }
                socket.send(Frame.Binary(fin = true, data = WebRelayProtocol.encodeRelayEnvelope(targetPeerId, ciphertext)))
            }
        }
    }

    override suspend fun sendBinary(
        targetPeerId: String,
        chunkFrame: ByteArray,
    ) {
        sendMutex.withLock {
            val connection = connectionFor(targetPeerId)
            val socket = connection.socket
            val payload = connection.privateSession?.seal(targetPeerId, byteArrayOf(2) + chunkFrame) ?: chunkFrame
            check(activeConnection === connection) { "Relay session changed" }
            socket.send(Frame.Binary(fin = true, data = WebRelayProtocol.encodeRelayEnvelope(targetPeerId, payload)))
        }
    }

    private fun connectionFor(targetPeerId: String): ActiveConnection {
        val connection = activeConnection ?: error("Web signaling connection unavailable")
        check(connection.room === roomSelection.value) { "Relay room changed" }
        check((connection.privateSession != null) == PrivateRelaySession.isPrivatePeer(targetPeerId)) {
            "Recipient is not in the active relay room"
        }
        return connection
    }

    private suspend fun disconnect() {
        val socket = activeConnection?.socket
        if (socket != null) {
            try {
                withTimeoutOrNull(CLOSE_TIMEOUT_MS.milliseconds) {
                    socket.close(CloseReason(CloseReason.Codes.NORMAL, "Sendrift disconnected"))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A socket whose network connection already failed cannot send a close frame.
            }
        }
        connectionJob?.cancelAndJoin()
        connectionJob = null
        activeConnection = null
        onRoomSwitched()
        status.value = RelayConnectionStatus.DISCONNECTED
    }

    private suspend fun runConnectionLoop(room: RoomSelection) {
        var attempt = 0
        status.value = RelayConnectionStatus.CONNECTING
        while (isActiveConnection(room)) {
            try {
                val invite = room.invite
                val cipher = invite?.let { PrivateRelaySession(it) }
                val targetUrl =
                    if (invite == null || cipher == null) {
                        buildTargetUrl(room.code)
                    } else {
                        privateUrl("/v2/ws", invite.pairId, cipher.localPeerId).buildString()
                    }
                var terminalStatus: RelayConnectionStatus? = null
                httpClient.value.webSocket(
                    urlString = targetUrl,
                    request = {
                        expectSuccess = true
                        header("X-Sendrift-Client", "native")
                        if (invite != null) header("Sec-WebSocket-Protocol", "sendrift.v2, ${room.resumeToken ?: invite.token}")
                    },
                ) {
                    val connection = ActiveConnection(room, this, cipher)
                    activeConnection = connection
                    attempt = 0
                    val heartbeatJob =
                        launch {
                            while (isActive) {
                                delay(HEARTBEAT_INTERVAL_MS.milliseconds)
                                val ignoredHeartbeatResult = runCatching { send(Frame.Text("""{"type":"ping"}""")) }
                            }
                        }
                    try {
                        while (isActiveConnection(room)) {
                            val frame =
                                withTimeoutOrNull(RECEIVE_TIMEOUT_MS.milliseconds) {
                                    incoming.receiveCatching().getOrNull()
                                } ?: break
                            if (roomSelection.value !== room) break
                            // OkHttp does not support a configurable WebSocket frame size.
                            if (frame.data.size > MAX_RELAY_FRAME_BYTES) {
                                close(CloseReason(CloseReason.Codes.TOO_BIG, "Signaling frame exceeds limit"))
                                break
                            }
                            when (frame) {
                                is Frame.Text -> {
                                    val raw = frame.readText()
                                    if (cipher == null) onTextMessage(raw) else handlePrivateText(raw, room, cipher)
                                }
                                is Frame.Binary -> {
                                    val raw = frame.readBytes()
                                    if (cipher == null) onBinaryMessage(raw) else handlePrivatePacket(raw, cipher)
                                }
                                else -> Unit
                            }
                        }
                    } finally {
                        heartbeatJob.cancel()
                        val reason = withTimeoutOrNull(CLOSE_TIMEOUT_MS.milliseconds) { closeReason.await() }
                        terminalStatus =
                            when {
                                invite != null && reason?.message == "Private room expired" ->
                                    RelayConnectionStatus.INVITATION_UNAVAILABLE
                                reason?.code == 1008.toShort() || reason?.code == 1013.toShort() ->
                                    RelayConnectionStatus.DISCONNECTED
                                else -> null
                            }
                        if (activeConnection === connection) activeConnection = null
                        withContext(NonCancellable) { onDisconnected() }
                    }
                }
                terminalStatus?.let {
                    if (isActiveConnection(room)) status.value = it
                    return
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (rejected: ClientRequestException) {
                val rejection =
                    when {
                        room.invite != null && rejected.response.status == HttpStatusCode.Forbidden ->
                            RelayConnectionStatus.INVITATION_UNAVAILABLE
                        room.invite == null && room.code != null && rejected.response.status == HttpStatusCode.Gone ->
                            RelayConnectionStatus.ROOM_CODE_UNAVAILABLE
                        else -> null
                    }
                if (rejection != null) {
                    if (isActiveConnection(room)) status.value = rejection
                    return
                }
                onRoomSwitched()
            } catch (_: Throwable) {
                onRoomSwitched()
            }
            if (!isActiveConnection(room)) return
            status.value = RelayConnectionStatus.RECONNECTING
            val backoffMs = min(MAX_RECONNECT_BACKOFF_MS, BASE_RECONNECT_BACKOFF_MS * (1L shl attempt.coerceAtMost(4)))
            attempt++
            delay(backoffMs.milliseconds)
        }
    }

    private suspend fun handlePrivateText(
        raw: String,
        room: RoomSelection,
        cipher: PrivateRelaySession,
    ) {
        val message = json.decodeFromString<WsServerMessageDto>(raw)
        when (message.type) {
            "welcome" -> {
                val token = message.resumeToken
                require(message.peerId == cipher.localPeerId && token != null && token.matches(Regex("[A-Za-z0-9_-]{43}")))
                room.resumeToken = token
                onTextMessage(raw)
            }

            "peers", "peer-joined" -> {
                for (peer in message.peers + listOfNotNull(message.peer)) {
                    if (cipher.announced.put(peer.peerId, peer) != null) continue
                    sendPrivatePacket(cipher, peer.peerId, byteArrayOf(4))
                }
            }

            "peer-left" -> {
                cipher.announced.remove(message.peerId)
                cipher.verified.remove(message.peerId)
                onTextMessage(raw)
            }

            "pong" -> Unit
            else -> error("Private rooms accept encrypted frames")
        }
    }

    private suspend fun handlePrivatePacket(
        raw: ByteArray,
        cipher: PrivateRelaySession,
    ) {
        val (fromPeerId, ciphertext) = requireNotNull(WebRelayProtocol.decodeRelayEnvelope(raw))
        val peer = cipher.announced[fromPeerId] ?: return
        val plaintext = cipher.open(fromPeerId, ciphertext)
        check(plaintext.first() == 4.toByte() || fromPeerId in cipher.verified)
        val payload = plaintext.copyOfRange(1, plaintext.size)
        when (plaintext.first()) {
            1.toByte() -> {
                val control = json.parseToJsonElement(payload.decodeToString()).jsonObject
                val wrapped =
                    WsServerMessageDto(
                        type = "relay-control",
                        fromPeerId = fromPeerId,
                        payload = control,
                    )
                onTextMessage(json.encodeToString(wrapped))
            }
            2.toByte() -> onBinaryMessage(WebRelayProtocol.encodeRelayEnvelope(fromPeerId, payload))
            4.toByte() -> {
                require(payload.isEmpty())
                cipher.verified.add(fromPeerId)
                onTextMessage(json.encodeToString(WsServerMessageDto(type = "peer-joined", peer = peer)))
            }

            else -> error("Invalid private relay payload")
        }
    }

    private suspend fun sendPrivatePacket(
        cipher: PrivateRelaySession,
        peerId: String,
        payload: ByteArray,
    ) {
        sendMutex.withLock {
            val connection = activeConnection ?: return
            if (connection.privateSession !== cipher) return
            val socket = connection.socket
            val ciphertext = cipher.seal(peerId, payload)
            if (activeConnection === connection) {
                socket.send(Frame.Binary(fin = true, data = WebRelayProtocol.encodeRelayEnvelope(peerId, ciphertext)))
            }
        }
    }

    private fun privateUrl(
        path: String,
        pair: String?,
        connection: String?,
    ): URLBuilder =
        URLBuilder(signalingUrl).apply {
            require(
                protocol == URLProtocol.WSS ||
                    (protocol == URLProtocol.WS && isLocalRelayHost(host)),
            )
            encodedPath = path
            parameters.clear()
            fragment = ""
            if (pair != null) parameters.append("pair", pair)
            if (connection != null) parameters.append("connection", connection)
        }

    private fun isLocalRelayHost(rawHost: String): Boolean {
        val host =
            rawHost
                .trim()
                .lowercase()
                .removePrefix("[")
                .removeSuffix("]")
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host.endsWith(".local")) {
            return true
        }
        val octets = host.split('.').mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false
        val (a, b) = octets[0] to octets[1]
        return a == 10 ||
            (a == 192 && b == 168) ||
            (a == 172 && b in 16..31)
    }

    private fun isActiveConnection(room: RoomSelection): Boolean = parentScope.isActive && roomSelection.value === room

    private fun buildTargetUrl(code: String?): String =
        URLBuilder(signalingUrl)
            .apply {
                val currentIdentity = identityProvider()
                parameters.append("name", currentIdentity.name)
                parameters.append("os", currentIdentity.os.name)
                parameters.append("transport", "relay")
                parameters.remove("room")
                if (code != null) parameters.append("room", code)
            }.buildString()

    private companion object {
        const val MAX_RELAY_FRAME_BYTES = 256 * 1024
        const val CLOSE_TIMEOUT_MS = 1_000L
        const val HEARTBEAT_INTERVAL_MS = 25_000L
        const val RECEIVE_TIMEOUT_MS = 50_000L
        const val BASE_RECONNECT_BACKOFF_MS = 1_000L
        const val MAX_RECONNECT_BACKOFF_MS = 10_000L
    }
}

@Serializable
private data class WsRenameOutgoingDto(
    val type: String = "rename",
    val name: String,
)

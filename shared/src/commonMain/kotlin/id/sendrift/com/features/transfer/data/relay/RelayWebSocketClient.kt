package id.sendrift.com.features.transfer.data.relay

import id.sendrift.com.core.network.createPlatformHttpClientEngine
import id.sendrift.com.features.transfer.data.WebRelayProtocol
import id.sendrift.com.features.transfer.data.WsRelayControlOutgoingDto
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.http.URLBuilder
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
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
    )

    private val roomSelection = MutableStateFlow(RoomSelection(null))
    private val status = MutableStateFlow(RelayConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<RelayConnectionStatus> = status.asStateFlow()

    private val connectionMutex = Mutex()
    private var closed = false
    private var connectionJob: Job? = null
    private var activeSocket: DefaultClientWebSocketSession? = null

    fun markConnected() {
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
        val socket = activeSocket ?: throw IllegalStateException("Web signaling connection unavailable")
        val envelope = WsRelayControlOutgoingDto(targetPeerId = targetPeerId, payload = payload)
        socket.send(Frame.Text(json.encodeToString(envelope)))
    }

    override suspend fun sendBinary(
        targetPeerId: String,
        chunkFrame: ByteArray,
    ) {
        val socket = activeSocket ?: throw IllegalStateException("Web signaling connection unavailable")
        socket.send(Frame.Binary(fin = true, data = WebRelayProtocol.encodeRelayEnvelope(targetPeerId, chunkFrame)))
    }

    private suspend fun disconnect() {
        val socket = activeSocket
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
        activeSocket = null
        onRoomSwitched()
        status.value = RelayConnectionStatus.DISCONNECTED
    }

    private suspend fun runConnectionLoop(room: RoomSelection) {
        var attempt = 0
        status.value = RelayConnectionStatus.CONNECTING
        while (isActiveConnection(room)) {
            try {
                val targetUrl = buildTargetUrl(room.code)
                httpClient.value.webSocket(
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
                                delay(HEARTBEAT_INTERVAL_MS.milliseconds)
                                runCatching { send(Frame.Text("""{"type":"ping"}""")) }
                            }
                        }
                    try {
                        while (isActiveConnection(room)) {
                            val frame =
                                withTimeoutOrNull(RECEIVE_TIMEOUT_MS.milliseconds) {
                                    incoming.receiveCatching().getOrNull()
                                } ?: break
                            if (roomSelection.value !== room) break
                            when (frame) {
                                is Frame.Text -> onTextMessage(frame.readText())
                                is Frame.Binary -> onBinaryMessage(frame.readBytes())
                                else -> Unit
                            }
                        }
                    } finally {
                        heartbeatJob.cancel()
                        if (activeSocket === this) {
                            activeSocket = null
                        }
                        withContext(NonCancellable) { onDisconnected() }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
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

    private fun isActiveConnection(room: RoomSelection): Boolean = parentScope.isActive && roomSelection.value === room

    private fun buildTargetUrl(code: String?): String =
        URLBuilder(signalingUrl)
            .apply {
                parameters.append("name", identity.name)
                parameters.append("os", identity.os.name)
                parameters.append("transport", "relay")
                parameters.remove("room")
                if (code != null) parameters.append("room", code)
            }.buildString()

    private companion object {
        const val CLOSE_TIMEOUT_MS = 1_000L
        const val HEARTBEAT_INTERVAL_MS = 25_000L
        const val RECEIVE_TIMEOUT_MS = 50_000L
        const val BASE_RECONNECT_BACKOFF_MS = 1_000L
        const val MAX_RECONNECT_BACKOFF_MS = 10_000L
    }
}

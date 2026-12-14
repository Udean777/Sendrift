package id.sendrift.com.features.transfer.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.Network.nw_connection_cancel
import platform.Network.nw_connection_copy_endpoint
import platform.Network.nw_connection_receive
import platform.Network.nw_connection_send
import platform.Network.nw_connection_set_queue
import platform.Network.nw_connection_set_state_changed_handler
import platform.Network.nw_connection_start
import platform.Network.nw_connection_state_cancelled
import platform.Network.nw_connection_state_failed
import platform.Network.nw_connection_state_ready
import platform.Network.nw_connection_t
import platform.Network.nw_content_context_t
import platform.Network.nw_endpoint_copy_address_string
import platform.Network.nw_parameters_copy_default_protocol_stack
import platform.Network.nw_parameters_create
import platform.Network.nw_parameters_set_include_peer_to_peer
import platform.Network.nw_parameters_t
import platform.Network.nw_protocol_stack_set_transport_protocol
import platform.Network.nw_tcp_create_options
import platform.darwin.dispatch_data_apply
import platform.darwin.dispatch_data_create
import platform.darwin.dispatch_data_get_size
import platform.darwin.dispatch_queue_t
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class NwConnectionTransport(
    val connection: nw_connection_t,
    private val queue: dispatch_queue_t,
    private val frameMessageContext: nw_content_context_t,
    private val fallbackHost: String = "127.0.0.1",
) : PeerFrameTransport {
    private val reader = NwFrameReader(connection)

    override suspend fun sendFrame(frameBytes: ByteArray) {
        val ok = sendBytes(connection, queue, frameMessageContext, frameBytes)
        if (!ok) {
            throw IllegalStateException("Connection dropped while sending frame")
        }
    }

    override suspend fun receiveFrame(): PeerFrame? = reader.readNextFrame()

    override suspend fun sendCancel(
        sessionId: String,
        reason: String?,
    ) {
        sendBytes(
            connection,
            queue,
            frameMessageContext,
            PeerWireSessionRunner.controlFrame(
                PeerWireProtocol.TYPE_CANCEL,
                WireSessionCancel(sessionId, reason),
            ),
        )
    }

    override fun remoteHost(): String {
        val remoteEndpoint = nw_connection_copy_endpoint(connection)
        return remoteEndpoint
            ?.let { nw_endpoint_copy_address_string(it)?.toKString() }
            ?.takeIf { it.isNotBlank() }
            ?: fallbackHost
    }

    override suspend fun close() {
        connection?.let { nw_connection_cancel(it) }
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class NwFrameReader(
    private val connection: nw_connection_t,
) {
    private val chunks = ArrayDeque<ByteArray>()
    private var headOffset = 0
    private var bufferedBytes = 0

    suspend fun readNextFrame(): PeerFrame? {
        val header = readExact(4) ?: return null
        val length = PeerWireProtocol.readIntBigEndian(header, 0)
        if (length <= 0 || length > PeerWireProtocol.MAX_FRAME_BYTES) {
            throw IllegalStateException("Invalid frame length: $length")
        }
        val body = readExact(length) ?: return null
        val type = body[0]
        val payload = body.copyOfRange(1, body.size)
        return PeerFrame(type, payload)
    }

    private suspend fun readExact(count: Int): ByteArray? {
        if (count == 0) return ByteArray(0)
        while (bufferedBytes < count) {
            val chunk = receiveChunk() ?: return null
            if (chunk.isEmpty()) continue
            chunks.addLast(chunk)
            bufferedBytes += chunk.size
        }
        val result = ByteArray(count)
        var written = 0
        while (written < count) {
            val head = chunks.first()
            val available = head.size - headOffset
            val toCopy = min(available, count - written)
            head.copyInto(
                destination = result,
                destinationOffset = written,
                startIndex = headOffset,
                endIndex = headOffset + toCopy,
            )
            written += toCopy
            headOffset += toCopy
            bufferedBytes -= toCopy
            if (headOffset >= head.size) {
                chunks.removeFirst()
                headOffset = 0
            }
        }
        return result
    }

    private suspend fun receiveChunk(): ByteArray? =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                // Ensure cancelled waiters do not leak work; connection lifecycle handles teardown.
            }
            nw_connection_receive(connection, 1u, 65_536u) { content, _, isComplete, error ->
                if (!cont.isActive) return@nw_connection_receive
                if (error != null) {
                    cont.resume(null)
                    return@nw_connection_receive
                }
                if (content == null) {
                    if (isComplete) cont.resume(null) else cont.resume(ByteArray(0))
                    return@nw_connection_receive
                }
                val totalSize = dispatch_data_get_size(content).toInt()
                val out = ByteArray(totalSize)
                var offset = 0
                dispatch_data_apply(content) { _, _, bufPtr, size ->
                    if (bufPtr != null && size > 0uL) {
                        val len = size.toInt()
                        out.usePinned { pinned ->
                            memcpy(pinned.addressOf(offset), bufPtr, size)
                        }
                        offset += len
                    }
                    true
                }
                cont.resume(if (out.isEmpty() && isComplete) null else out)
            }
        }
}

@OptIn(ExperimentalForeignApi::class)
internal fun createTcpParameters(): nw_parameters_t {
    val params = nw_parameters_create()
    val stack = nw_parameters_copy_default_protocol_stack(params)
    nw_protocol_stack_set_transport_protocol(stack, nw_tcp_create_options())
    nw_parameters_set_include_peer_to_peer(params, true)
    return params
}

@OptIn(ExperimentalForeignApi::class)
internal suspend fun connectAndAwaitReady(
    connection: nw_connection_t,
    queue: dispatch_queue_t,
): Boolean =
    withTimeoutOrNull(5_000.milliseconds) {
        suspendCancellableCoroutine { cont ->
            nw_connection_set_queue(connection, queue)
            nw_connection_set_state_changed_handler(connection) { state, _ ->
                when (state) {
                    nw_connection_state_ready -> if (cont.isActive) cont.resume(true)
                    nw_connection_state_failed,
                    nw_connection_state_cancelled,
                    -> if (cont.isActive) cont.resume(false)
                    else -> Unit
                }
            }
            nw_connection_start(connection)
        }
    } ?: false

@OptIn(ExperimentalForeignApi::class)
internal suspend fun sendBytes(
    connection: nw_connection_t,
    queue: dispatch_queue_t,
    frameMessageContext: nw_content_context_t,
    bytes: ByteArray,
): Boolean =
    suspendCancellableCoroutine { cont ->
        val dispatchData =
            bytes.usePinned { pinned ->
                dispatch_data_create(pinned.addressOf(0), bytes.size.toULong(), queue, null)
            }
        nw_connection_send(
            connection,
            dispatchData,
            frameMessageContext,
            true,
        ) { error ->
            if (cont.isActive) {
                cont.resume(error == null)
            }
        }
    }

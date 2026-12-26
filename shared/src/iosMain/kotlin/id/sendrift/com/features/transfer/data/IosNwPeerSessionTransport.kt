package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DEFAULT_APPROVAL_TIMEOUT_MS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.Network.nw_connection_cancel
import platform.Network.nw_connection_create
import platform.Network.nw_connection_t
import platform.Network.nw_content_context_create
import platform.Network.nw_endpoint_create_host
import platform.Network.nw_listener_cancel
import platform.Network.nw_listener_create_with_port
import platform.Network.nw_listener_get_port
import platform.Network.nw_listener_set_advertise_descriptor
import platform.Network.nw_listener_set_new_connection_handler
import platform.Network.nw_listener_set_queue
import platform.Network.nw_listener_set_state_changed_handler
import platform.Network.nw_listener_start
import platform.Network.nw_listener_state_failed
import platform.Network.nw_listener_state_ready
import platform.Network.nw_listener_t
import platform.darwin.dispatch_queue_create
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalForeignApi::class)
internal class IosNwPeerSessionTransport(
    private val node: IosLocalNetworkNode,
) : PeerSessionTransport {
    private var transportJob: Job? = null
    private val incomingEvents = MutableSharedFlow<IncomingServerEvent>(extraBufferCapacity = 64)
    private val queue = dispatch_queue_create("id.sendrift.com.p2p", null)
    private val frameMessageContext = nw_content_context_create("sendrift-frame")
    private val runner =
        PeerWireSessionRunner(
            identity = node.identity,
            storage = IosIncomingStorage(),
            clockMs = { (NSDate().timeIntervalSince1970 * 1000.0).toLong() },
            identityProvider = { node.currentIdentity() },
        )

    private val sessions = PeerSessionRegistry<NwConnectionTransport>()
    private var activeListener: nw_listener_t = null
    private var stopping = false

    override fun observeIncomingEvents(): Flow<IncomingServerEvent> = incomingEvents.asSharedFlow()

    override suspend fun startServer(preferredPort: Int): Int {
        activeListener?.let { existing ->
            val port = nw_listener_get_port(existing).toInt()
            if (port > 0) return port
        }

        val params = createTcpParameters()
        val listener =
            nw_listener_create_with_port(preferredPort.toString(), params)
                ?: nw_listener_create_with_port("0", params)
                ?: throw IllegalStateException("Couldn’t get this device ready to receive files.")

        stopping = false
        activeListener = listener
        node.activeListener = listener
        nw_listener_set_queue(listener, queue)
        nw_listener_set_advertise_descriptor(listener, node.createAdvertiseDescriptor())

        val readyDeferred = CompletableDeferred<Int>()
        nw_listener_set_state_changed_handler(listener) { state, _ ->
            when (state) {
                nw_listener_state_ready -> {
                    val actualPort = nw_listener_get_port(listener).toInt()
                    node.activeListenerPort = if (actualPort > 0) actualPort else preferredPort
                    if (!readyDeferred.isCompleted) readyDeferred.complete(node.activeListenerPort)
                }

                nw_listener_state_failed -> {
                    if (!readyDeferred.isCompleted) {
                        readyDeferred.completeExceptionally(IllegalStateException("Couldn’t connect on your local Wi-Fi."))
                    }
                }

                else -> Unit
            }
        }

        val job = SupervisorJob()
        transportJob?.cancel()
        transportJob = job
        val scope = CoroutineScope(job + Dispatchers.Default)

        nw_listener_set_new_connection_handler(listener) { incomingConnection ->
            if (incomingConnection != null) {
                scope.launch { handleIncomingConnection(incomingConnection) }
            }
        }

        nw_listener_start(listener)
        return withTimeoutOrNull(3_000.milliseconds) { readyDeferred.await() } ?: preferredPort
    }

    override suspend fun stopServer() {
        stopping = true
        activeListener?.let { nw_listener_cancel(it) }
        activeListener = null
        node.activeListener = null
        sessions.drainAll().forEach { (_, handle) ->
            handle.transport.connection?.let { nw_connection_cancel(it) }
        }
        val job = transportJob
        transportJob = null
        job?.cancelAndJoin()
    }

    override fun sendOfferAndStream(
        session: TransferSession,
        verificationCode: String,
        approvalTimeoutMs: Long,
        chunkSizeBytes: Int,
    ): Flow<OutgoingTransferEvent> =
        runner
            .runOutgoing(
                session = session,
                verificationCode = verificationCode,
                approvalTimeoutMs = approvalTimeoutMs,
                chunkSizeBytes = chunkSizeBytes,
                listeningPortProvider = { node.activeListenerPort },
                openTransport = {
                    val params = createTcpParameters()
                    val endpoint =
                        node.endpointForPeer(session.peer.id)
                            ?: nw_endpoint_create_host(session.peer.host, session.peer.port.toString())
                    val connection = nw_connection_create(endpoint, params)
                    if (!connectAndAwaitReady(connection, queue)) {
                        nw_connection_cancel(connection)
                        throw IllegalStateException("Could not connect to ${session.peer.name}")
                    }
                    NwConnectionTransport(
                        connection = connection,
                        queue = queue,
                        frameMessageContext = frameMessageContext,
                        fallbackHost = session.peer.host,
                    )
                },
                onRegister = { id, frameTransport ->
                    check(sessions.register(id, frameTransport as NwConnectionTransport)) { "Session already exists" }
                },
                onUnregister = { id, frameTransport ->
                    sessions.unregister(id, frameTransport as NwConnectionTransport)
                },
            ).flowOn(Dispatchers.Default)

    override suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) = sessions.respondToOffer(sessionId, accept, busy, reason)

    override suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) = sessions.cancelSession(sessionId, reason)

    private suspend fun handleIncomingConnection(connection: nw_connection_t) {
        if (!connectAndAwaitReady(connection, queue)) {
            nw_connection_cancel(connection)
            return
        }
        val frameTransport =
            NwConnectionTransport(
                connection = connection,
                queue = queue,
                frameMessageContext = frameMessageContext,
                fallbackHost = "127.0.0.1",
            )
        runner.handleIncoming(
            transport = frameTransport,
            approvalTimeoutMs = DEFAULT_APPROVAL_TIMEOUT_MS,
            isBusyOrStopping = { stopping },
            onRegisterSession = { id, decisionDeferred ->
                sessions.register(id, frameTransport, decisionDeferred)
            },
            onUnregisterSession = { id -> sessions.unregister(id, frameTransport) },
            emitEvent = { incomingEvents.emit(it) },
        )
    }
}

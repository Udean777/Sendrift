package id.sendrift.com.features.transfer.data

import android.content.Context
import id.sendrift.com.features.transfer.domain.DEFAULT_APPROVAL_TIMEOUT_MS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

class AndroidPeerSessionTransport(
    context: Context,
    identity: LocalDeviceIdentity,
    private val activePort: AtomicInteger,
    identityProvider: () -> LocalDeviceIdentity = { identity },
) : PeerSessionTransport {
    private val incomingEvents = MutableSharedFlow<IncomingServerEvent>(extraBufferCapacity = 64)
    private val sessions = PeerSessionRegistry<SocketFrameTransport>()
    private val runner =
        PeerWireSessionRunner(
            identity = identity,
            storage = AndroidIncomingStorage(context.applicationContext),
            identityProvider = identityProvider,
        )

    private val serverMutex = Mutex()
    private var serverJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    private var stopping = false

    override fun observeIncomingEvents(): Flow<IncomingServerEvent> = incomingEvents.asSharedFlow()

    override suspend fun startServer(preferredPort: Int): Int =
        serverMutex.withLock {
            withContext(Dispatchers.IO) {
                val existing = serverSocket
                if (existing != null && !existing.isClosed && acceptJob?.isActive == true) {
                    return@withContext existing.localPort
                }

                val bound =
                    runCatching {
                        ServerSocket().apply {
                            reuseAddress = true
                            bind(InetSocketAddress(preferredPort))
                        }
                    }.getOrElse {
                        ServerSocket().apply {
                            reuseAddress = true
                            bind(InetSocketAddress(0))
                        }
                    }

                stopping = false
                serverSocket = bound
                activePort.set(bound.localPort)

                val job = SupervisorJob()
                serverJob = job
                val scope = CoroutineScope(job + Dispatchers.IO)
                acceptJob =
                    scope.launch {
                        while (isActive && !bound.isClosed) {
                            val client = runCatching { bound.accept() }.getOrNull() ?: break
                            val frameTransport = SocketFrameTransport(client)
                            launch {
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
                    }

                bound.localPort
            }
        }

    override suspend fun stopServer() {
        withContext(NonCancellable + Dispatchers.IO) {
            stopping = true
            acceptJob?.cancel()
            acceptJob = null
            val ignoredServerCloseResult = runCatching { serverSocket?.close() }
            serverSocket = null
            sessions.drainAll().forEach { (_, handle) ->
                val ignoredTransportCloseResult = runCatching { handle.transport.close() }
            }
            serverJob?.cancelAndJoin()
            serverJob = null
        }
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
                listeningPortProvider = { activePort.get() },
                openTransport = {
                    val socket = Socket()
                    try {
                        socket.soTimeout = 0
                        socket.connect(
                            InetSocketAddress(session.peer.host, session.peer.port),
                            CONNECT_TIMEOUT_MS,
                        )
                        SocketFrameTransport(socket)
                    } catch (failure: Throwable) {
                        val ignoredSocketCloseResult = runCatching { socket.close() }
                        throw failure
                    }
                },
                onRegister = { id, frameTransport ->
                    check(sessions.register(id, frameTransport as SocketFrameTransport)) { "Session already exists" }
                },
                onUnregister = { id, frameTransport ->
                    sessions.unregister(id, frameTransport as SocketFrameTransport)
                },
            ).flowOn(Dispatchers.IO)

    override suspend fun respondToOffer(
        sessionId: String,
        accept: Boolean,
        busy: Boolean,
        reason: String?,
    ) = sessions.respondToOffer(sessionId, accept, busy, reason)

    override suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) {
        withContext(Dispatchers.IO) {
            sessions.cancelSession(sessionId, reason)
        }
    }

    private class SocketFrameTransport(
        private val socket: Socket,
    ) : PeerFrameTransport {
        private val writeMutex = Mutex()
        private val input by lazy { DataInputStream(BufferedInputStream(socket.getInputStream())) }
        private val output by lazy { BufferedOutputStream(socket.getOutputStream()) }

        override suspend fun sendFrame(frameBytes: ByteArray) {
            writeMutex.withLock {
                withContext(Dispatchers.IO) {
                    output.write(frameBytes)
                    output.flush()
                }
            }
        }

        override suspend fun receiveFrame(): PeerFrame? =
            runInterruptible(Dispatchers.IO) {
                try {
                    val length = input.readInt()
                    if (length <= 0 || length > PeerWireProtocol.MAX_FRAME_BYTES) {
                        throw IOException("Invalid frame length: $length")
                    }
                    val type = input.readByte()
                    val payload = ByteArray(length - 1)
                    input.readFully(payload)
                    PeerFrame(type, payload)
                } catch (_: EOFException) {
                    null
                }
            }

        override suspend fun sendCancel(
            sessionId: String,
            reason: String?,
        ) {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching {
                    val out = socket.getOutputStream()
                    out.write(
                        PeerWireSessionRunner.controlFrame(
                            PeerWireProtocol.TYPE_CANCEL,
                            WireSessionCancel(sessionId, reason),
                        ),
                    )
                    out.flush()
                }
            }
        }

        override fun remoteHost(): String = socket.inetAddress?.hostAddress ?: "127.0.0.1"

        override suspend fun close() {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { socket.close() }
            }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
    }
}

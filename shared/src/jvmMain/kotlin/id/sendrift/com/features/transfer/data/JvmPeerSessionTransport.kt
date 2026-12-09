package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.DEFAULT_APPROVAL_TIMEOUT_MS
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.channels.ClosedChannelException
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

internal class JvmPeerSessionTransport(
    identity: LocalDeviceIdentity,
    downloadsDirectory: Path,
) : PeerSessionTransport {
    private val lifecycle = Mutex()
    private val connections = ConcurrentHashMap<String, SessionHandle>()
    private val events = MutableSharedFlow<IncomingServerEvent>()
    private var server: ServerSocketChannel? = null
    private var serverJob: Job? = null

    @Volatile
    private var stopping = false

    private val runner =
        PeerWireSessionRunner(
            identity = identity,
            storage = JvmIncomingStorage(downloadsDirectory),
            acceptInlineText = false,
            progressEmitIntervalChunks = 1,
        )

    private data class SessionHandle(
        val transport: SocketChannelFrameTransport,
        val decision: CompletableDeferred<WireOfferResponse>? = null,
    )

    override fun observeIncomingEvents(): Flow<IncomingServerEvent> = events.asSharedFlow()

    override suspend fun startServer(preferredPort: Int): Int =
        withContext(Dispatchers.IO) {
            lifecycle.withLock {
                server?.takeIf { it.isOpen }?.let { return@withLock it.socket().localPort }
                val listener =
                    try {
                        bind(preferredPort)
                    } catch (failure: BindException) {
                        if (preferredPort == 0) throw failure
                        bind(0)
                    }
                stopping = false
                server = listener
                val job = SupervisorJob()
                serverJob = job
                CoroutineScope(job + Dispatchers.IO).launch {
                    while (true) {
                        val channel =
                            try {
                                listener.accept()
                            } catch (_: ClosedChannelException) {
                                break
                            }
                        launch(start = CoroutineStart.UNDISPATCHED) {
                            channel.use { accepted ->
                                val frameTransport = SocketChannelFrameTransport(accepted)
                                runner.handleIncoming(
                                    transport = frameTransport,
                                    approvalTimeoutMs = DEFAULT_APPROVAL_TIMEOUT_MS,
                                    isBusyOrStopping = { stopping },
                                    onRegisterSession = { id, deferred ->
                                        connections.putIfAbsent(
                                            id,
                                            SessionHandle(frameTransport, deferred),
                                        ) == null
                                    },
                                    onUnregisterSession = { id -> connections.remove(id) },
                                    emitEvent = { events.emit(it) },
                                )
                            }
                        }
                    }
                }
                listener.socket().localPort
            }
        }

    override suspend fun stopServer() {
        withContext(NonCancellable + Dispatchers.IO) {
            lifecycle.withLock {
                stopping = true
                try {
                    connections.forEach { (id, handle) ->
                        handle.transport.sendCancel(id, "Sendrift closed")
                        handle.transport.close()
                    }
                } finally {
                    server?.close()
                    serverJob?.cancelAndJoin()
                    server = null
                    serverJob = null
                }
            }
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
                listeningPortProvider = { startServer(SENDRIFT_DEFAULT_PORT) },
                openTransport = {
                    val channel = SocketChannel.open()
                    try {
                        socketIo {
                            channel.socket().connect(
                                InetSocketAddress(session.peer.host, session.peer.port),
                                CONNECT_TIMEOUT_MS,
                            )
                        }
                        SocketChannelFrameTransport(channel)
                    } catch (failure: Throwable) {
                        runCatching { channel.close() }
                        throw failure
                    }
                },
                onRegister = { id, frameTransport ->
                    val jvmTransport = frameTransport as SocketChannelFrameTransport
                    lifecycle.withLock {
                        check(!stopping) { "The desktop listener is closing" }
                        check(connections.putIfAbsent(id, SessionHandle(jvmTransport)) == null) {
                            "Session already exists"
                        }
                    }
                },
                onUnregister = { id, frameTransport ->
                    connections.entries.removeIf { (key, value) ->
                        key == id && value.transport === frameTransport
                    }
                },
            ).flowOn(Dispatchers.IO)

    override suspend fun respondToOffer(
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
        connections[sessionId]?.decision?.complete(WireOfferResponse(sessionId, decision, reason))
    }

    override suspend fun cancelSession(
        sessionId: String,
        reason: String?,
    ) {
        val handle = connections[sessionId] ?: return
        handle.decision?.complete(WireOfferResponse(sessionId, PeerWireProtocol.DECISION_DECLINED, reason))
        try {
            handle.transport.sendCancel(sessionId, reason)
        } finally {
            handle.transport.close()
        }
    }

    private class SocketChannelFrameTransport(
        private val channel: SocketChannel,
    ) : PeerFrameTransport {
        private val input by lazy { DataInputStream(channel.socket().getInputStream().buffered()) }
        private val writing = Mutex()

        override suspend fun sendFrame(frameBytes: ByteArray) {
            require(frameBytes.size <= PeerWireProtocol.MAX_FRAME_BYTES + Int.SIZE_BYTES) { "Frame is too large" }
            val written =
                withTimeoutOrNull(PeerWireSessionRunner.DEFAULT_IO_TIMEOUT_MS.milliseconds) {
                    writing.withLock {
                        socketIo {
                            val out = channel.socket().getOutputStream()
                            out.write(frameBytes)
                            out.flush()
                        }
                    }
                }
            if (written == null) throw SocketTimeoutException("Peer stopped receiving transfer data")
        }

        override suspend fun receiveFrame(): PeerFrame? =
            try {
                socketIo {
                    val length = input.readInt()
                    if (length !in 1..PeerWireProtocol.MAX_FRAME_BYTES) {
                        throw IOException("Invalid frame length")
                    }
                    val type = input.readByte()
                    PeerFrame(type, ByteArray(length - 1).also { input.readFully(it) })
                }
            } catch (_: EOFException) {
                null
            }

        override suspend fun sendCancel(
            sessionId: String,
            reason: String?,
        ) {
            withContext(NonCancellable + Dispatchers.IO) {
                try {
                    withTimeoutOrNull(CANCEL_WRITE_TIMEOUT_MS) {
                        sendFrame(
                            PeerWireSessionRunner.controlFrame(
                                PeerWireProtocol.TYPE_CANCEL,
                                WireSessionCancel(sessionId, reason),
                            ),
                        )
                    }
                } catch (_: IOException) {
                    // A closed socket already ends the peer's session.
                }
            }
        }

        override fun remoteHost(): String = channel.socket().inetAddress.hostAddress ?: "127.0.0.1"

        override suspend fun close() {
            runCatching { channel.close() }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val CANCEL_WRITE_TIMEOUT_MS = 250L

        suspend fun <T> socketIo(block: () -> T): T =
            try {
                runInterruptible(block = block)
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                throw failure
            }

        fun bind(port: Int): ServerSocketChannel {
            val listener = ServerSocketChannel.open()
            try {
                return listener.bind(InetSocketAddress(port))
            } catch (failure: Throwable) {
                listener.close()
                throw failure
            }
        }
    }
}

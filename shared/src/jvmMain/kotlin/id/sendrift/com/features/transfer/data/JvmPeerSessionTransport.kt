package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.data.PeerWireProtocol.decodeJson
import id.sendrift.com.features.transfer.data.PeerWireProtocol.encodeChunkFrame
import id.sendrift.com.features.transfer.data.PeerWireProtocol.encodeControlFrame
import id.sendrift.com.features.transfer.data.PeerWireProtocol.encodeJson
import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.IncomingServerEvent
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.OutgoingTransferEvent
import id.sendrift.com.features.transfer.domain.PeerOfferOutcome
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.selects.select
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
import java.net.URI
import java.nio.channels.ClosedChannelException
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

internal class JvmPeerSessionTransport(
    private val identity: LocalDeviceIdentity,
    private val downloadsDirectory: Path,
) : PeerSessionTransport {
    private val lifecycle = Mutex()
    private val connections = ConcurrentHashMap<String, Connection>()
    private val events = MutableSharedFlow<IncomingServerEvent>()
    private var server: ServerSocketChannel? = null
    private var serverJob: Job? = null

    @Volatile
    private var stopping = false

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
                            channel.use { handleIncoming(Connection(it)) }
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
                    connections.forEach { (id, connection) ->
                        connection.sendCancel(id, "Sendrift closed")
                        connection.channel.close()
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
        flow {
            require(chunkSizeBytes in 1..(PeerWireProtocol.MAX_FRAME_BYTES - 1029))
            val port = startServer(SENDRIFT_DEFAULT_PORT)
            SocketChannel.open().use { channel ->
                val connection = Connection(channel)
                register(session.sessionId, connection)
                try {
                    socketIo {
                        channel.socket().connect(InetSocketAddress(session.peer.host, session.peer.port), CONNECT_TIMEOUT_MS)
                    }
                    val input = connection.input()
                    val offer = session.toWireOffer(identity.id, identity.name, identity.os, port, verificationCode)
                    connection.write(control(PeerWireProtocol.TYPE_OFFER, offer))
                    emit(OutgoingTransferEvent.WaitingForApproval)
                    val approval = withTimeoutOrNull(approvalTimeoutMs) { input.frame() }
                    if (approval == null) {
                        emit(OutgoingTransferEvent.Terminated(PeerOfferOutcome.TimedOut))
                        return@flow
                    }
                    approval.checkCancellation(session.sessionId)
                    require(approval.type == PeerWireProtocol.TYPE_RESPONSE) { "Expected offer response" }
                    val response = decodeJson<WireOfferResponse>(approval.payload)
                    require(response.sessionId == session.sessionId) { "Unexpected offer response" }
                    val outcome =
                        when (response.decision) {
                            PeerWireProtocol.DECISION_ACCEPTED -> null
                            PeerWireProtocol.DECISION_DECLINED -> PeerOfferOutcome.Declined(response.reason)
                            PeerWireProtocol.DECISION_BUSY -> PeerOfferOutcome.Busy(response.reason)
                            else -> PeerOfferOutcome.Failed("Invalid offer response")
                        }
                    if (outcome != null) {
                        emit(OutgoingTransferEvent.Terminated(outcome))
                        return@flow
                    }

                    emit(OutgoingTransferEvent.PeerAccepted)
                    val started = System.nanoTime()
                    var total = 0L
                    val buffer = ByteArray(chunkSizeBytes)
                    for (item in session.items) {
                        val start = WireFileStart(session.sessionId, item.id, item.fileName, item.mimeType, item.sizeBytes, item.kind)
                        connection.write(control(PeerWireProtocol.TYPE_FILE_START, start))
                        Files.newInputStream(Path.of(URI.create(requireNotNull(item.localUri)))).buffered().use { file ->
                            var sent = 0L
                            while (sent < item.sizeBytes) {
                                val read = file.read(buffer, 0, minOf(buffer.size.toLong(), item.sizeBytes - sent).toInt())
                                check(read > 0) { "${item.fileName} changed during transfer" }
                                connection.write(encodeChunkFrame(item.id, buffer, read))
                                sent += read
                                total += read
                                emit(OutgoingTransferEvent.Progress(progress(item.id, sent, total, started)))
                            }
                            check(file.read() == -1) { "${item.fileName} changed during transfer" }
                        }
                        connection.write(control(PeerWireProtocol.TYPE_FILE_END, WireFileEnd(session.sessionId, item.id)))
                        val ack =
                            withTimeoutOrNull(IO_TIMEOUT_MS) { input.frame() }
                                ?: throw SocketTimeoutException("Recipient did not acknowledge ${item.fileName}")
                        ack.checkCancellation(session.sessionId)
                        require(ack.type == PeerWireProtocol.TYPE_SESSION_ACK) { "Expected file acknowledgement" }
                        val received = decodeJson<WireSessionAck>(ack.payload)
                        require(received.sessionId == session.sessionId && received.bytesReceived == item.sizeBytes) {
                            "Recipient acknowledged an unexpected byte count or session"
                        }
                    }
                    emit(OutgoingTransferEvent.Completed(session.items.map { it.copy(bytesTransferred = it.sizeBytes) }))
                } catch (cancelled: CancellationException) {
                    connection.sendCancel(session.sessionId, "Cancelled by user")
                    throw cancelled
                } finally {
                    connections.remove(session.sessionId, connection)
                }
            }
        }.catch { failure ->
            val outcome =
                when (failure) {
                    is RemoteCancellation, is EOFException -> PeerOfferOutcome.Cancelled
                    else -> PeerOfferOutcome.Failed(failure.message ?: "Connection failed")
                }
            emit(OutgoingTransferEvent.Terminated(outcome))
        }.flowOn(Dispatchers.IO)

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
        val connection = connections[sessionId] ?: return
        try {
            connection.sendCancel(sessionId, reason)
        } finally {
            connection.channel.close()
        }
    }

    private suspend fun handleIncoming(connection: Connection) =
        coroutineScope {
            var sessionId: String? = null
            val frames = Channel<Frame>(Channel.RENDEZVOUS)
            val reader =
                launch {
                    try {
                        val input = connection.input()
                        while (true) frames.send(input.frame())
                    } catch (failure: IOException) {
                        frames.close(failure)
                    } finally {
                        frames.close()
                    }
                }

            try {
                val first = withTimeoutOrNull(IO_TIMEOUT_MS) { frames.receive() } ?: return@coroutineScope
                require(first.type == PeerWireProtocol.TYPE_OFFER) { "Expected transfer offer" }
                val offer = decodeJson<WireTransferOffer>(first.payload)
                require(
                    offer.items.isNotEmpty() &&
                        offer.items.all { it.sizeBytes >= 0 } &&
                        offer.items
                            .map { it.id }
                            .distinct()
                            .size == offer.items.size,
                ) { "Invalid transfer items" }
                if (offer.items.any { it.kind == TransferItemKind.TEXT || it.kind == TransferItemKind.LINK }) {
                    val response = WireOfferResponse(offer.sessionId, PeerWireProtocol.DECISION_DECLINED, "Desktop accepts files only")
                    connection.write(control(PeerWireProtocol.TYPE_RESPONSE, response))
                    return@coroutineScope
                }
                val session =
                    offer.toIncomingSession(
                        connection.channel
                            .socket()
                            .inetAddress.hostAddress,
                    )
                if (stopping || connections.putIfAbsent(session.sessionId, connection) != null) {
                    val response = WireOfferResponse(session.sessionId, PeerWireProtocol.DECISION_BUSY, "Session already exists")
                    connection.write(control(PeerWireProtocol.TYPE_RESPONSE, response))
                    return@coroutineScope
                }
                sessionId = session.sessionId
                val expires = System.currentTimeMillis() + APPROVAL_TIMEOUT_MS
                events.emit(IncomingServerEvent.OfferReceived(session, offer.verificationCode, expires))
                val reply =
                    withTimeoutOrNull((expires - System.currentTimeMillis()).coerceAtLeast(0L)) {
                        select {
                            connection.decision.onAwait { it }
                            frames.onReceive { frame ->
                                frame.checkCancellation(session.sessionId)
                                throw IOException("Unexpected frame before approval")
                            }
                        }
                    } ?: WireOfferResponse(session.sessionId, PeerWireProtocol.DECISION_DECLINED, "Request expired")
                connection.write(control(PeerWireProtocol.TYPE_RESPONSE, reply))
                if (reply.decision != PeerWireProtocol.DECISION_ACCEPTED) return@coroutineScope
                events.emit(IncomingServerEvent.ReceiveStarted(session.sessionId))
                receiveFiles(session, frames, connection)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                sessionId?.let { id ->
                    val event =
                        when (failure) {
                            is RemoteCancellation, is EOFException -> IncomingServerEvent.RemoteCancelled(id, failure.message)
                            else -> IncomingServerEvent.ReceiveFailed(id, failure.message ?: "Unable to receive files")
                        }
                    events.emit(event)
                }
            } finally {
                reader.cancelAndJoin()
                sessionId?.let { connections.remove(it, connection) }
            }
        }

    private suspend fun receiveFiles(
        session: TransferSession,
        frames: Channel<Frame>,
        connection: Connection,
    ) {
        val saved = mutableListOf<TransferItem>()
        val started = System.nanoTime()
        var total = 0L
        for (item in session.items) {
            val first = frames.next(session.sessionId)
            require(first.type == PeerWireProtocol.TYPE_FILE_START) { "Expected file start" }
            val start = decodeJson<WireFileStart>(first.payload)
            require(start.sessionId == session.sessionId && start.itemId == item.id && start.sizeBytes == item.sizeBytes) {
                "File metadata differs from the offer"
            }
            JvmReceivedFile(downloadsDirectory, item.fileName).use { file ->
                var received = 0L
                while (true) {
                    val frame = frames.next(session.sessionId)
                    if (frame.type == PeerWireProtocol.TYPE_FILE_END) {
                        val end = decodeJson<WireFileEnd>(frame.payload)
                        require(end.sessionId == session.sessionId && end.itemId == item.id && received == item.sizeBytes) {
                            "File ended before the expected bytes arrived"
                        }
                        break
                    }
                    require(frame.type == PeerWireProtocol.TYPE_FILE_CHUNK) { "Expected file chunk" }
                    val (id, bytes) = PeerWireProtocol.decodeChunkPayload(frame.payload)
                    require(id == item.id && bytes.isNotEmpty() && bytes.size <= item.sizeBytes - received) {
                        "Invalid chunk for ${item.fileName}"
                    }
                    file.output.write(bytes)
                    received += bytes.size
                    total += bytes.size
                    events.emit(IncomingServerEvent.ReceiveProgress(session.sessionId, progress(item.id, received, total, started)))
                }
                val path = file.commit()
                val ack = WireSessionAck(session.sessionId, received)
                connection.write(control(PeerWireProtocol.TYPE_SESSION_ACK, ack))
                saved.add(item.copy(fileName = path.fileName.toString(), localUri = path.toUri().toString(), bytesTransferred = received))
            }
        }
        events.emit(IncomingServerEvent.ReceiveCompleted(session.sessionId, saved))
    }

    private suspend fun register(
        id: String,
        connection: Connection,
    ) {
        lifecycle.withLock {
            check(!stopping) { "The desktop listener is closing" }
            check(connections.putIfAbsent(id, connection) == null) { "Session already exists" }
        }
    }

    private class Connection(
        val channel: SocketChannel,
    ) {
        val decision = CompletableDeferred<WireOfferResponse>()
        private val writing = Mutex()

        fun input(): DataInputStream = DataInputStream(channel.socket().getInputStream().buffered())

        suspend fun write(frame: ByteArray) {
            require(frame.size <= PeerWireProtocol.MAX_FRAME_BYTES + Int.SIZE_BYTES) { "Frame is too large" }
            val written =
                withTimeoutOrNull(IO_TIMEOUT_MS) {
                    writing.withLock {
                        socketIo { channel.socket().getOutputStream().write(frame) }
                    }
                }
            if (written == null) throw SocketTimeoutException("Peer stopped receiving transfer data")
        }

        suspend fun sendCancel(
            id: String,
            reason: String?,
        ) {
            withContext(NonCancellable + Dispatchers.IO) {
                try {
                    withTimeoutOrNull(CANCEL_WRITE_TIMEOUT_MS) {
                        write(control(PeerWireProtocol.TYPE_CANCEL, WireSessionCancel(id, reason)))
                    }
                } catch (_: IOException) {
                    // A closed socket already ends the peer's session.
                }
            }
        }
    }

    private class RemoteCancellation(
        message: String?,
    ) : IOException(message)

    private data class Frame(
        val type: Byte,
        val payload: ByteArray,
    ) {
        fun checkCancellation(id: String) {
            if (type == PeerWireProtocol.TYPE_CANCEL) {
                val cancel = decodeJson<WireSessionCancel>(payload)
                require(cancel.sessionId == id) { "Unexpected cancellation session" }
                throw RemoteCancellation(cancel.reason ?: "Peer cancelled transfer")
            }
        }
    }

    private companion object {
        const val APPROVAL_TIMEOUT_MS = 45_000L
        const val IO_TIMEOUT_MS = 30_000L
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

        inline fun <reified T> control(
            type: Byte,
            value: T,
        ): ByteArray = encodeControlFrame(type, encodeJson(value))

        suspend fun DataInputStream.frame(): Frame =
            socketIo {
                val length = readInt()
                if (length !in 1..PeerWireProtocol.MAX_FRAME_BYTES) throw IOException("Invalid frame length")
                val type = readByte()
                Frame(type, ByteArray(length - 1).also { readFully(it) })
            }

        suspend fun Channel<Frame>.next(id: String): Frame =
            (withTimeoutOrNull(IO_TIMEOUT_MS) { receive() } ?: throw SocketTimeoutException("File transfer timed out"))
                .also { it.checkCancellation(id) }

        fun progress(
            id: String,
            bytes: Long,
            total: Long,
            started: Long,
        ): ChunkProgress {
            val seconds = (System.nanoTime() - started).coerceAtLeast(1L) / 1_000_000_000.0
            return ChunkProgress(id, bytes, total * 8.0 / seconds / 1_000_000.0)
        }
    }
}

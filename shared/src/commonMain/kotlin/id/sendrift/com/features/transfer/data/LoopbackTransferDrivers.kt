package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.ChunkProgress
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.min

class SimulatedLocalDiscoveryDriver(
    private val initialPeers: List<PeerDevice> = defaultSimulatedPeers(),
    private val emitDelayMs: Long = 150L,
) : LocalDiscoveryDriver {
    private val active = MutableStateFlow(true)

    override fun discoverPeers(): Flow<List<PeerDevice>> =
        flow {
            active.value = true
            val discovered = mutableListOf<PeerDevice>()
            for (peer in initialPeers) {
                if (!active.value) break
                if (emitDelayMs > 0L) delay(emitDelayMs)
                discovered.add(peer)
                emit(discovered.toList())
            }
        }

    override suspend fun stop() {
        active.value = false
    }

    companion object {
        fun defaultSimulatedPeers(): List<PeerDevice> =
            listOf(
                PeerDevice(
                    id = "peer-macbook",
                    name = "MacBook Pro",
                    os = DeviceOS.MACOS,
                    host = "192.168.1.12",
                    port = 53317,
                    isTrusted = true,
                ),
                PeerDevice(
                    id = "peer-pixel",
                    name = "Pixel 8a",
                    os = DeviceOS.ANDROID,
                    host = "192.168.1.24",
                    port = 53317,
                    isTrusted = true,
                ),
                PeerDevice(
                    id = "peer-iphone",
                    name = "iPhone 16",
                    os = DeviceOS.IOS,
                    host = "192.168.1.31",
                    port = 53317,
                    isTrusted = false,
                ),
            )
    }
}

class ChunkedLoopbackTransport(
    private val tickDelayMs: Long = 50L,
    private val simulatedThroughputBytesPerSecond: Long = 6_000_000L,
    private val bulkStreamingThresholdBytes: Long = 100L * 1024L * 1024L,
    private val bulkProgressEmitIntervalChunks: Int = 16,
) : ChunkStreamTransport {
    private val mutex = Mutex()
    private val stoppedSessions = mutableSetOf<String>()

    override fun sendSession(
        session: TransferSession,
        chunkSizeBytes: Int,
    ): Flow<ChunkProgress> =
        flow {
            require(chunkSizeBytes > 0) { "chunkSizeBytes must be positive" }
            mutex.withLock { stoppedSessions.remove(session.sessionId) }

            val chunkBuffer = ByteArray(chunkSizeBytes)
            val totalSessionBytes = session.items.sumOf { it.sizeBytes }
            val isBulkStream = totalSessionBytes >= bulkStreamingThresholdBytes
            val emitEveryNChunks = if (isBulkStream) bulkProgressEmitIntervalChunks.coerceAtLeast(1) else 1
            val effectiveThroughput =
                if (isBulkStream) simulatedThroughputBytesPerSecond * 8L else simulatedThroughputBytesPerSecond

            for (item in session.items) {
                var transferred = item.bytesTransferred
                var chunkCounter = 0

                while (transferred < item.sizeBytes) {
                    val stopped = mutex.withLock { session.sessionId in stoppedSessions }
                    if (stopped) return@flow

                    val remaining = item.sizeBytes - transferred
                    val bytesThisChunk = min(chunkBuffer.size.toLong(), remaining).toInt()
                    chunkBuffer[0] = (bytesThisChunk and 0xFF).toByte()
                    transferred += bytesThisChunk
                    chunkCounter++

                    val isItemComplete = transferred >= item.sizeBytes
                    if (isItemComplete || chunkCounter % emitEveryNChunks == 0) {
                        if (isBulkStream) {
                            delay(1L)
                        } else if (tickDelayMs > 0L) {
                            delay(tickDelayMs)
                        }
                        emit(
                            ChunkProgress(
                                itemId = item.id,
                                bytesTransferred = transferred,
                                throughputBytesPerSecond = effectiveThroughput,
                            ),
                        )
                    }
                }
            }
        }

    override suspend fun pause(sessionId: String) {
        mutex.withLock { stoppedSessions.add(sessionId) }
    }

    override suspend fun cancel(sessionId: String) {
        mutex.withLock { stoppedSessions.add(sessionId) }
    }
}

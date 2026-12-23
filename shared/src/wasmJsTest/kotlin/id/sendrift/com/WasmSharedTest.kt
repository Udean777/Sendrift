package id.sendrift.com

import id.sendrift.com.core.di.sendriftWebModule
import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.application.sync.PendingSyncQueue
import id.sendrift.com.features.transfer.data.IndexedDbTransferHistoryRepository
import id.sendrift.com.features.transfer.data.StreamingSha256
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WasmSharedTest {
    @Test
    fun streamingSha256MatchesStandardVectors() {
        val emptyHasher = StreamingSha256()
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            emptyHasher.digestHex(),
        )

        val chunkedHasher = StreamingSha256()
        val input = "The quick brown fox jumps over the lazy dog".encodeToByteArray()
        chunkedHasher.update(input, 0, 10)
        chunkedHasher.update(input, 10, input.size)
        assertEquals(
            "d7a8fbb307d7809469ca9abcb0082e4f8d5651e46d3cdb762d02d0bf37c9e592",
            chunkedHasher.digestHex(),
        )
    }

    @Test
    fun webSyncWiringDependsOnConfiguredEndpoint() {
        val disabled = koinApplication { modules(sendriftWebModule(syncBaseUrl = " ", useSimulatedDiscovery = true)) }
        try {
            assertNull(disabled.koin.getOrNull<OfflineSyncEngine>())
            assertNull(disabled.koin.getOrNull<PendingSyncQueue>())
        } finally {
            disabled.close()
        }

        val enabled =
            koinApplication {
                modules(sendriftWebModule(syncBaseUrl = "https://sync.example", useSimulatedDiscovery = true))
            }
        try {
            assertNotNull(enabled.koin.get<OfflineSyncEngine>())
            assertNotNull(enabled.koin.get<PendingSyncQueue>())
        } finally {
            enabled.close()
        }
    }

    @Test
    fun indexedDbHistoryRepositorySavesSearchesAndDeletes() =
        runTest {
            val repo = IndexedDbTransferHistoryRepository()
            repo.clearAll()

            val record =
                TransferHistoryRecord(
                    id = "wasm-rec-1",
                    sessionId = "sess-wasm-1",
                    peerId = "peer-1",
                    peerName = "Pixel 9",
                    peerOs = DeviceOS.ANDROID,
                    fileName = "architecture.pdf",
                    mimeType = "application/pdf",
                    sizeBytes = 2048L,
                    status = TransferRecordStatus.COMPLETED,
                    isIncoming = true,
                    durationMs = 120L,
                    createdAt = 1_700_000_000_000L,
                )
            repo.save(record)

            assertEquals(1, repo.observeAll().first().size)
            assertEquals(1, repo.search("pixel").first().size)
            assertEquals(0, repo.search("nonexistent").first().size)

            repo.deleteById("wasm-rec-1")
            assertEquals(0, repo.observeAll().first().size)
        }
}

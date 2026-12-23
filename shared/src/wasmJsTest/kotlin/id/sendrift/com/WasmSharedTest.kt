package id.sendrift.com

import id.sendrift.com.features.transfer.data.IndexedDbTransferHistoryRepository
import id.sendrift.com.features.transfer.data.StreamingSha256
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.DeviceOS
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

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

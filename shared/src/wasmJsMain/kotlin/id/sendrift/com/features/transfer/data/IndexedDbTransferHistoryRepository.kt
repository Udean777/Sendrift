@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package id.sendrift.com.features.transfer.data

import id.sendrift.com.core.network.DefaultSendriftJson
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.coroutines.resume

@Serializable
private data class PersistedHistoryEntry(
    val id: String,
    val sessionId: String,
    val peerId: String,
    val peerName: String,
    val peerOs: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val status: String,
    val isIncoming: Boolean,
    val durationMs: Long,
    val createdAt: Long,
    val itemKind: String = TransferItemKind.FILE.name,
    val textContent: String? = null,
    val relativePath: String? = null,
    val folderName: String? = null,
    val savedUri: String? = null,
) {
    fun toDomain(): TransferHistoryRecord =
        TransferHistoryRecord(
            id = id,
            sessionId = sessionId,
            peerId = peerId,
            peerName = peerName,
            peerOs = runCatching { DeviceOS.valueOf(peerOs) }.getOrDefault(DeviceOS.WEB),
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            status = runCatching { TransferRecordStatus.valueOf(status) }.getOrDefault(TransferRecordStatus.COMPLETED),
            isIncoming = isIncoming,
            durationMs = durationMs,
            createdAt = createdAt,
            itemKind = runCatching { TransferItemKind.valueOf(itemKind) }.getOrDefault(TransferItemKind.FILE),
            textContent = textContent,
            relativePath = relativePath,
            folderName = folderName,
            savedUri = savedUri,
        )

    companion object {
        fun fromDomain(record: TransferHistoryRecord): PersistedHistoryEntry =
            PersistedHistoryEntry(
                id = record.id,
                sessionId = record.sessionId,
                peerId = record.peerId,
                peerName = record.peerName,
                peerOs = record.peerOs.name,
                fileName = record.fileName,
                mimeType = record.mimeType,
                sizeBytes = record.sizeBytes,
                status = record.status.name,
                isIncoming = record.isIncoming,
                durationMs = record.durationMs,
                createdAt = record.createdAt,
                itemKind = record.itemKind.name,
                textContent = record.textContent,
                relativePath = record.relativePath,
                folderName = record.folderName,
                savedUri = record.savedUri,
            )
    }
}

@JsFun("() => typeof indexedDB !== 'undefined'")
private external fun isIndexedDbAvailable(): Boolean

@JsFun(
    "(onDone) => {" +
        " try {" +
        "  const req = indexedDB.open('sendrift-history', 1);" +
        "  req.onupgradeneeded = () => {" +
        "   const db = req.result;" +
        "   if (!db.objectStoreNames.contains('records')) db.createObjectStore('records', { keyPath: 'id' });" +
        "  };" +
        "  req.onsuccess = () => {" +
        "   const db = req.result;" +
        "   const tx = db.transaction('records', 'readonly');" +
        "   const getAll = tx.objectStore('records').getAll();" +
        "   getAll.onsuccess = () => onDone(JSON.stringify(getAll.result || []));" +
        "   getAll.onerror = () => onDone('[]');" +
        "  };" +
        "  req.onerror = () => onDone('[]');" +
        " } catch (_) { onDone('[]'); }" +
        " }",
)
private external fun idbLoadAllJson(onDone: (String) -> Unit)

@JsFun(
    "(id, jsonStr, onDone) => {" +
        " try {" +
        "  const req = indexedDB.open('sendrift-history', 1);" +
        "  req.onupgradeneeded = () => {" +
        "   const db = req.result;" +
        "   if (!db.objectStoreNames.contains('records')) db.createObjectStore('records', { keyPath: 'id' });" +
        "  };" +
        "  req.onsuccess = () => {" +
        "   const db = req.result;" +
        "   const tx = db.transaction('records', 'readwrite');" +
        "   tx.objectStore('records').put(JSON.parse(jsonStr));" +
        "   tx.oncomplete = () => onDone();" +
        "   tx.onerror = () => onDone();" +
        "  };" +
        "  req.onerror = () => onDone();" +
        " } catch (_) { onDone(); }" +
        " }",
)
private external fun idbPutJson(
    id: String,
    jsonStr: String,
    onDone: () -> Unit,
)

@JsFun(
    "(id, onDone) => {" +
        " try {" +
        "  const req = indexedDB.open('sendrift-history', 1);" +
        "  req.onupgradeneeded = () => {" +
        "   const db = req.result;" +
        "   if (!db.objectStoreNames.contains('records')) db.createObjectStore('records', { keyPath: 'id' });" +
        "  };" +
        "  req.onsuccess = () => {" +
        "   const db = req.result;" +
        "   if (!db.objectStoreNames.contains('records')) { onDone(); return; }" +
        "   const tx = db.transaction('records', 'readwrite');" +
        "   tx.objectStore('records').delete(id);" +
        "   tx.oncomplete = () => onDone();" +
        "   tx.onerror = () => onDone();" +
        "  };" +
        "  req.onerror = () => onDone();" +
        " } catch (_) { onDone(); }" +
        " }",
)
private external fun idbDeleteById(
    id: String,
    onDone: () -> Unit,
)

@JsFun(
    "(onDone) => {" +
        " try {" +
        "  const req = indexedDB.open('sendrift-history', 1);" +
        "  req.onupgradeneeded = () => {" +
        "   const db = req.result;" +
        "   if (!db.objectStoreNames.contains('records')) db.createObjectStore('records', { keyPath: 'id' });" +
        "  };" +
        "  req.onsuccess = () => {" +
        "   const db = req.result;" +
        "   if (!db.objectStoreNames.contains('records')) { onDone(); return; }" +
        "   const tx = db.transaction('records', 'readwrite');" +
        "   tx.objectStore('records').clear();" +
        "   tx.oncomplete = () => onDone();" +
        "   tx.onerror = () => onDone();" +
        "  };" +
        "  req.onerror = () => onDone();" +
        " } catch (_) { onDone(); }" +
        " }",
)
private external fun idbClearAll(onDone: () -> Unit)

/**
 * Browser [TransferHistoryRepository] backed by IndexedDB with reactive in-memory state.
 */
class IndexedDbTransferHistoryRepository : TransferHistoryRepository {
    private val recordsFlow = MutableStateFlow<List<TransferHistoryRecord>>(emptyList())
    private var loaded = false

    suspend fun hydrate() {
        if (loaded || !isIndexedDbAvailable()) {
            loaded = true
            return
        }
        val raw =
            suspendCancellableCoroutine { cont ->
                idbLoadAllJson { json ->
                    if (cont.isActive) cont.resume(json)
                }
            }
        val parsed =
            runCatching {
                DefaultSendriftJson
                    .decodeFromString<List<PersistedHistoryEntry>>(raw)
                    .map { it.toDomain() }
                    .sortedByDescending { it.createdAt }
            }.getOrDefault(emptyList())
        recordsFlow.value = parsed
        loaded = true
    }

    override fun observeAll(): Flow<List<TransferHistoryRecord>> = recordsFlow

    override fun observeByStatus(status: TransferRecordStatus): Flow<List<TransferHistoryRecord>> =
        recordsFlow.map { list -> list.filter { it.status == status } }

    override fun search(query: String): Flow<List<TransferHistoryRecord>> =
        recordsFlow.map { list ->
            val q = query.trim()
            if (q.isEmpty()) {
                list
            } else {
                list.filter {
                    it.fileName.contains(q, ignoreCase = true) ||
                        it.peerName.contains(q, ignoreCase = true)
                }
            }
        }

    override suspend fun save(record: TransferHistoryRecord) {
        val current = recordsFlow.value.filterNot { it.id == record.id }
        recordsFlow.value = (listOf(record) + current).sortedByDescending { it.createdAt }
        if (isIndexedDbAvailable()) {
            val json = DefaultSendriftJson.encodeToString(PersistedHistoryEntry.fromDomain(record))
            suspendCancellableCoroutine { cont ->
                idbPutJson(record.id, json) {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    override suspend fun deleteById(id: String) {
        recordsFlow.value = recordsFlow.value.filterNot { it.id == id }
        if (isIndexedDbAvailable()) {
            suspendCancellableCoroutine { cont ->
                idbDeleteById(id) {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    override suspend fun clearAll() {
        recordsFlow.value = emptyList()
        if (isIndexedDbAvailable()) {
            suspendCancellableCoroutine { cont ->
                idbClearAll {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }
}

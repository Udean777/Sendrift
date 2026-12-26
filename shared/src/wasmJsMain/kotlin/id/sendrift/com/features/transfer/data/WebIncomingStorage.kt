@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Opaque JS handle for a browser `File` / `Blob` object.
 */
external interface BrowserFileHandle : JsAny {
    val name: String
    val size: Double
    val type: String
}

/**
 * In-memory registry mapping browser-picked [BrowserFileHandle] instances (keyed by synthetic `web-file://` URI)
 * so [WebIncomingStorage] can stream slices without loading entire files into Wasm memory.
 */
object WebPickedFileRegistry {
    private val files = mutableMapOf<String, BrowserFileHandle>()
    private var nextId = 0L

    fun register(file: BrowserFileHandle): String {
        nextId += 1L
        val key = "web-file://$nextId/${file.name}"
        files[key] = file
        return key
    }

    fun get(uri: String): BrowserFileHandle? = files[uri]

    fun unregister(uri: String) {
        files.remove(uri)
    }

    fun clear() {
        files.clear()
    }
}

@JsFun("(file, start, end) => file.slice(start, end)")
private external fun sliceBrowserBlob(
    file: BrowserFileHandle,
    start: Double,
    end: Double,
): JsAny

@JsFun(
    "(blob, onLoaded, onError) => {" +
        " const reader = new FileReader();" +
        " reader.onload = () => onLoaded(new Int8Array(reader.result));" +
        " reader.onerror = () => onError();" +
        " reader.readAsArrayBuffer(blob);" +
        " }",
)
private external fun readJsBlobAsInt8Array(
    blob: JsAny,
    onLoaded: (JsAny) -> Unit,
    onError: () -> Unit,
)

@JsFun("(arr) => arr.length")
private external fun jsInt8ArrayLength(arr: JsAny): Int

@JsFun("(arr, index) => arr[index]")
private external fun jsInt8ArrayGet(
    arr: JsAny,
    index: Int,
): Byte

@JsFun("(length) => new Int8Array(length)")
private external fun jsNewInt8Array(length: Int): JsAny

@JsFun("(arr, index, value) => { arr[index] = value; }")
private external fun jsInt8ArraySet(
    arr: JsAny,
    index: Int,
    value: Byte,
)

@JsFun("(parts, mimeType) => URL.createObjectURL(new Blob(parts, { type: mimeType }))")
private external fun createBlobObjectUrl(
    parts: JsArray<JsAny>,
    mimeType: String,
): String

internal class WebIncomingStorage : PlatformTransferStorage {
    override suspend fun openOutgoingReader(item: TransferItem): OutgoingItemReader {
        if (item.kind == TransferItemKind.TEXT || item.kind == TransferItemKind.LINK) {
            val payload = (item.textContent ?: "").encodeToByteArray()
            return ByteArrayOutgoingReader(payload)
        }
        val uri = item.localUri ?: error("Missing localUri for ${item.fileName}")
        val file = WebPickedFileRegistry.get(uri) ?: error("Browser file handle expired for ${item.fileName}")
        return BrowserFileOutgoingReader(file)
    }

    override suspend fun openIncomingTarget(item: TransferItem): IncomingItemTarget = BrowserBlobIncomingTarget(item)
}

private class ByteArrayOutgoingReader(
    private val data: ByteArray,
) : OutgoingItemReader {
    private var offset = 0

    override suspend fun readChunk(
        buffer: ByteArray,
        maxBytes: Int,
    ): Int {
        if (offset >= data.size) return -1
        val toRead = minOf(maxBytes, buffer.size, data.size - offset)
        data.copyInto(buffer, destinationOffset = 0, startIndex = offset, endIndex = offset + toRead)
        offset += toRead
        return toRead
    }

    override suspend fun close() = Unit
}

private class BrowserFileOutgoingReader(
    private val file: BrowserFileHandle,
) : OutgoingItemReader {
    private var offset = 0.0
    private val totalSize = file.size

    override suspend fun readChunk(
        buffer: ByteArray,
        maxBytes: Int,
    ): Int {
        if (offset >= totalSize) return -1
        val sliceSize = minOf(maxBytes.toDouble(), buffer.size.toDouble(), totalSize - offset)
        val blob = sliceBrowserBlob(file, offset, offset + sliceSize)
        val bytes = readBlobBytes(blob)
        bytes.copyInto(buffer, destinationOffset = 0, startIndex = 0, endIndex = bytes.size)
        offset += bytes.size
        return bytes.size
    }

    override suspend fun close() = Unit
}

private class BrowserBlobIncomingTarget(
    private val item: TransferItem,
) : IncomingItemTarget {
    private val chunks = mutableListOf<ByteArray>()

    override suspend fun writeChunk(bytes: ByteArray) {
        if (bytes.isNotEmpty()) {
            chunks += bytes.copyOf()
        }
    }

    override suspend fun commit(): IncomingTargetResult {
        if (item.kind == TransferItemKind.TEXT || item.kind == TransferItemKind.LINK) {
            return IncomingTargetResult(savedUri = null, savedFileName = item.fileName)
        }
        val jsParts = JsArray<JsAny>()
        chunks.forEachIndexed { idx, chunk ->
            val int8 = jsNewInt8Array(chunk.size)
            for (i in chunk.indices) {
                jsInt8ArraySet(int8, i, chunk[i])
            }
            jsParts[idx] = int8
        }
        val mime = item.mimeType.ifBlank { "application/octet-stream" }
        val objectUrl = createBlobObjectUrl(jsParts, mime)
        chunks.clear()
        return IncomingTargetResult(savedUri = objectUrl, savedFileName = item.fileName)
    }

    override suspend fun abort() {
        chunks.clear()
    }
}

private suspend fun readBlobBytes(blob: JsAny): ByteArray =
    suspendCancellableCoroutine { cont ->
        readJsBlobAsInt8Array(
            blob = blob,
            onLoaded = { arr ->
                if (cont.isActive) {
                    val len = jsInt8ArrayLength(arr)
                    val out = ByteArray(len) { idx -> jsInt8ArrayGet(arr, idx) }
                    cont.resume(out)
                }
            },
            onError = {
                if (cont.isActive) {
                    cont.resumeWithException(IllegalStateException("Couldn’t read the selected file in your browser."))
                }
            },
        )
    }

package id.sendrift.com.features.transfer.data

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.SHA256
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.protectReservedFileName
import id.sendrift.com.features.transfer.domain.sanitizeRelativePath
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object PeerWireProtocol {
    const val TYPE_OFFER: Byte = 0x01
    const val TYPE_RESPONSE: Byte = 0x02
    const val TYPE_CANCEL: Byte = 0x03
    const val TYPE_FILE_START: Byte = 0x10
    const val TYPE_FILE_CHUNK: Byte = 0x11
    const val TYPE_FILE_END: Byte = 0x12
    const val TYPE_SESSION_ACK: Byte = 0x13

    const val DECISION_ACCEPTED = "ACCEPTED"
    const val DECISION_DECLINED = "DECLINED"
    const val DECISION_BUSY = "BUSY"

    const val MAX_FRAME_BYTES = 2 * 1024 * 1024
    const val MAX_INLINE_TEXT_BYTES = 256 * 1024L

    val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun encodeControlFrame(
        type: Byte,
        payloadJson: String,
    ): ByteArray {
        val payload = payloadJson.encodeToByteArray()
        return encodeRawFrame(type, payload)
    }

    fun encodeChunkFrame(
        itemId: String,
        chunkBytes: ByteArray,
        length: Int = chunkBytes.size,
        startIndex: Int = 0,
    ): ByteArray {
        val idBytes = itemId.encodeToByteArray()
        require(idBytes.size in 1..1024) { "itemId exceeds max encoded length" }
        require(startIndex >= 0 && length >= 0 && startIndex <= chunkBytes.size && length <= chunkBytes.size - startIndex) {
            "Invalid chunk length $length from offset $startIndex"
        }
        val bodyLength = 1 + 4 + idBytes.size + length
        val frame = ByteArray(4 + bodyLength)
        writeIntBigEndian(frame, 0, bodyLength)
        frame[4] = TYPE_FILE_CHUNK
        writeIntBigEndian(frame, 5, idBytes.size)
        idBytes.copyInto(frame, destinationOffset = 9)
        chunkBytes.copyInto(
            frame,
            destinationOffset = 9 + idBytes.size,
            startIndex = startIndex,
            endIndex = startIndex + length,
        )
        return frame
    }

    fun decodeChunkPayload(payload: ByteArray): Pair<String, ByteArray> {
        require(payload.size >= 4) { "Malformed chunk payload" }
        val idLength = readIntBigEndian(payload, 0)
        require(idLength in 1..1024 && idLength < payload.size - 4) { "Invalid itemId length $idLength" }
        val itemId = payload.decodeToString(startIndex = 4, endIndex = 4 + idLength, throwOnInvalidSequence = true)
        val data = payload.copyOfRange(4 + idLength, payload.size)
        return itemId to data
    }

    fun encodeRawFrame(
        type: Byte,
        payload: ByteArray,
    ): ByteArray {
        val bodyLength = 1 + payload.size
        val frame = ByteArray(4 + bodyLength)
        writeIntBigEndian(frame, 0, bodyLength)
        frame[4] = type
        payload.copyInto(frame, destinationOffset = 5)
        return frame
    }

    fun writeIntBigEndian(
        dest: ByteArray,
        offset: Int,
        value: Int,
    ) {
        dest[offset] = ((value ushr 24) and 0xFF).toByte()
        dest[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        dest[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        dest[offset + 3] = (value and 0xFF).toByte()
    }

    fun readIntBigEndian(
        src: ByteArray,
        offset: Int,
    ): Int =
        ((src[offset].toInt() and 0xFF) shl 24) or
            ((src[offset + 1].toInt() and 0xFF) shl 16) or
            ((src[offset + 2].toInt() and 0xFF) shl 8) or
            (src[offset + 3].toInt() and 0xFF)

    inline fun <reified T> encodeJson(value: T): String = json.encodeToString(value)

    inline fun <reified T> decodeJson(payload: ByteArray): T = json.decodeFromString(payload.decodeToString(throwOnInvalidSequence = true))
}

@Serializable
internal data class WireTransferOffer(
    val sessionId: String,
    val senderId: String,
    val senderName: String,
    val senderOs: DeviceOS,
    val senderPort: Int,
    val verificationCode: String,
    val items: List<WireTransferItem>,
)

@Serializable
internal data class WireTransferItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: TransferItemKind = TransferItemKind.FILE,
    val relativePath: String? = null,
)

@Serializable
internal data class WireOfferResponse(
    val sessionId: String,
    val decision: String,
    val reason: String? = null,
)

@Serializable
internal data class WireSessionCancel(
    val sessionId: String,
    val reason: String? = null,
)

@Serializable
internal data class WireFileStart(
    val sessionId: String,
    val itemId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: TransferItemKind = TransferItemKind.FILE,
    val resumeOffset: Long = 0L,
)

@Serializable
internal data class WireFileEnd(
    val sessionId: String,
    val itemId: String,
    val sha256: String? = null,
)

internal class StreamingSha256 {
    private val hashFunction =
        CryptographyProvider.Default
            .get(SHA256)
            .hasher()
            .createHashFunction()

    fun update(
        bytes: ByteArray,
        startIndex: Int = 0,
        endIndex: Int = bytes.size,
    ) {
        if (endIndex > startIndex) {
            hashFunction.update(bytes, startIndex, endIndex)
        }
    }

    fun digestHex(): String =
        hashFunction.hashToByteArray().joinToString(separator = "") { byte ->
            val value = byte.toInt() and 0xFF
            value.toString(16).padStart(2, '0')
        }
}

@Serializable
internal data class WireSessionAck(
    val sessionId: String,
    val bytesReceived: Long,
)

internal fun generateVerificationCode(sessionId: String): String {
    val hash = sessionId.hashCode().toUInt().toInt()
    val positive = kotlin.math.abs(hash % 10_000)
    return positive.toString().padStart(4, '0')
}

internal fun sanitizePeerDisplayName(raw: String): String =
    raw
        .filter { it.code >= 32 && it.code != 127 }
        .trim()
        .take(48)
        .ifBlank { "Nearby Device" }

internal fun isValidWireId(value: String): Boolean =
    value.isNotBlank() &&
        value.length <= 1024 &&
        value.encodeToByteArray().size <= 1024 &&
        value.none { it.code < 32 || it.code == 127 }

internal fun isValidWireItem(
    id: String,
    fileName: String,
    mimeType: String,
    sizeBytes: Long,
    kind: TransferItemKind,
    relativePath: String?,
): Boolean =
    isValidWireId(id) &&
        fileName.isNotBlank() &&
        fileName.length <= 1024 &&
        mimeType.length <= 256 &&
        mimeType.none { it.code < 32 || it.code == 127 } &&
        sizeBytes >= 0 &&
        (
            (kind != TransferItemKind.TEXT && kind != TransferItemKind.LINK) ||
                sizeBytes <= PeerWireProtocol.MAX_INLINE_TEXT_BYTES
        ) &&
        (relativePath?.length ?: 0) <= 4096

internal fun WireTransferOffer.isValid(): Boolean {
    if (!isValidWireId(sessionId) ||
        !isValidWireId(senderId) ||
        senderName.length > 256 ||
        senderPort !in 0..65535 ||
        !verificationCode.matches(Regex("[0-9]{4,6}")) ||
        items.size !in 1..1024
    ) {
        return false
    }
    val ids = mutableSetOf<String>()
    var total = 0L
    return items.all { item ->
        if (!isValidWireItem(item.id, item.fileName, item.mimeType, item.sizeBytes, item.kind, item.relativePath) ||
            !ids.add(item.id) ||
            item.sizeBytes > Long.MAX_VALUE - total
        ) {
            return@all false
        }
        total += item.sizeBytes
        true
    }
}

internal fun sanitizeReceivedFileName(rawName: String): String {
    val leaf = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
    val cleaned =
        buildString(leaf.length) {
            for (ch in leaf) {
                when {
                    ch == '\u0000' || ch.code < 32 || ch.code == 127 -> append('_')
                    ch in setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|') -> append('_')
                    else -> append(ch)
                }
            }
        }.trim('.', ' ')
    return cleaned.takeIf { it.isNotBlank() && it != ".." && it != "." }?.take(180)?.let(::protectReservedFileName) ?: "sendrift_file"
}

internal fun WireTransferOffer.toIncomingSession(remoteHost: String): TransferSession =
    TransferSession(
        sessionId = sessionId,
        peer =
            PeerDevice(
                id = senderId,
                name = sanitizePeerDisplayName(senderName),
                os = senderOs,
                host = remoteHost,
                port = if (senderPort > 0) senderPort else SENDRIFT_DEFAULT_PORT,
                isTrusted = false,
            ),
        items =
            items.map { item ->
                TransferItem(
                    id = item.id,
                    fileName = sanitizeReceivedFileName(item.fileName),
                    mimeType = item.mimeType,
                    sizeBytes = item.sizeBytes,
                    bytesTransferred = 0L,
                    kind = item.kind,
                    relativePath = sanitizeRelativePath(item.relativePath),
                )
            },
        isIncoming = true,
    )

internal fun TransferSession.toWireOffer(
    senderId: String,
    senderName: String,
    senderOs: DeviceOS,
    senderPort: Int,
    verificationCode: String,
): WireTransferOffer =
    WireTransferOffer(
        sessionId = sessionId,
        senderId = senderId,
        senderName = senderName,
        senderOs = senderOs,
        senderPort = senderPort,
        verificationCode = verificationCode,
        items =
            items.map { item ->
                WireTransferItem(
                    id = item.id,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    sizeBytes = item.sizeBytes,
                    kind = item.kind,
                    relativePath = sanitizeRelativePath(item.relativePath),
                )
            },
    )

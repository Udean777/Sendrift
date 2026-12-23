package id.sendrift.com.features.transfer.data

import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.data.relay.PrivateRelayInvitation
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.sanitizePeerDisplayName
import id.sendrift.com.features.transfer.domain.sanitizeReceivedFileName
import id.sendrift.com.features.transfer.domain.sanitizeRelativePath
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

internal const val WS_PEER_HOST_PREFIX = "ws-peer:"
internal const val RELAY_CHUNK_SIZE_BYTES = 65_536
internal const val RELAY_FLOW_WINDOW_BYTES = 2 * 1024 * 1024L
internal const val RELAY_FLOW_ACK_INTERVAL_BYTES = 512 * 1024L

internal object WebRelayProtocol {
    const val ENVELOPE_VERSION: Byte = 0x01

    val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private val roomCodePattern = Regex("[A-Z0-9]{6}")

    fun normalizeRoomCode(rawCode: String): String? {
        val trimmed = rawCode.trim()
        return PrivateRelayInvitation.parse(trimmed)?.format()
            ?: trimmed.uppercase().takeIf(roomCodePattern::matches)
    }

    fun isRelayPeerHost(host: String): Boolean = host.startsWith(WS_PEER_HOST_PREFIX)

    fun extractRelayPeerId(host: String): String? =
        if (host.startsWith(WS_PEER_HOST_PREFIX)) {
            host.removePrefix(WS_PEER_HOST_PREFIX).takeIf { it.isNotBlank() }
        } else {
            null
        }

    fun encodeRelayEnvelope(
        peerId: String,
        payload: ByteArray,
    ): ByteArray {
        val idBytes = peerId.encodeToByteArray()
        require(idBytes.size in 1..255) { "peerId length must be 1..255 bytes" }
        val frame = ByteArray(2 + idBytes.size + payload.size)
        frame[0] = ENVELOPE_VERSION
        frame[1] = idBytes.size.toByte()
        idBytes.copyInto(frame, destinationOffset = 2)
        payload.copyInto(frame, destinationOffset = 2 + idBytes.size)
        return frame
    }

    fun decodeRelayEnvelope(frame: ByteArray): Pair<String, ByteArray>? {
        if (frame.size !in 3..(256 * 1024) || frame[0] != ENVELOPE_VERSION) return null
        val idLen = frame[1].toInt() and 0xFF
        if (idLen <= 0 || 2 + idLen > frame.size) return null
        val peerId = frame.decodeWireId(2, 2 + idLen) ?: return null
        val payload = frame.copyOfRange(2 + idLen, frame.size)
        return peerId to payload
    }

    fun encodeWebChunkFrame(
        itemId: String,
        chunk: ByteArray,
        length: Int = chunk.size,
        startIndex: Int = 0,
    ): ByteArray {
        val idBytes = itemId.encodeToByteArray()
        require(idBytes.size in 1..1024) { "itemId length must be 1..1024 bytes" }
        require(startIndex >= 0 && length >= 0 && startIndex <= chunk.size && length <= chunk.size - startIndex) {
            "Invalid chunk bounds"
        }
        val frame = ByteArray(4 + idBytes.size + length)
        PeerWireProtocol.writeIntBigEndian(frame, 0, idBytes.size)
        idBytes.copyInto(frame, destinationOffset = 4)
        chunk.copyInto(
            frame,
            destinationOffset = 4 + idBytes.size,
            startIndex = startIndex,
            endIndex = startIndex + length,
        )
        return frame
    }

    fun decodeWebChunkFrame(frame: ByteArray): Pair<String, ByteArray>? {
        if (frame.size !in 6..(4 + 1024 + RELAY_CHUNK_SIZE_BYTES)) return null
        val idLength = PeerWireProtocol.readIntBigEndian(frame, 0)
        if (idLength !in 1..1024 || idLength >= frame.size - 4) return null
        val itemId = frame.decodeWireId(4, 4 + idLength) ?: return null
        val data = frame.copyOfRange(4 + idLength, frame.size)
        return itemId to data
    }

    private fun ByteArray.decodeWireId(
        start: Int,
        end: Int,
    ): String? =
        runCatching { decodeToString(startIndex = start, endIndex = end, throwOnInvalidSequence = true) }
            .getOrNull()
            ?.takeIf(::isValidWireId)

    fun decodeRelayBinaryChunk(frame: ByteArray): Triple<String, String, ByteArray>? {
        if (frame.size !in 9..(256 * 1024) || frame[0] != ENVELOPE_VERSION) return null
        val peerIdLen = frame[1].toInt() and 0xFF
        val payloadOffset = 2 + peerIdLen
        if (peerIdLen <= 0 || payloadOffset + 5 > frame.size) return null
        val itemIdLen = PeerWireProtocol.readIntBigEndian(frame, payloadOffset)
        if (itemIdLen !in 1..1024 || itemIdLen >= frame.size - payloadOffset - 4) return null
        val dataOffset = payloadOffset + 4 + itemIdLen
        if (frame.size - dataOffset > RELAY_CHUNK_SIZE_BYTES) return null
        val peerId = frame.decodeWireId(2, payloadOffset) ?: return null
        val itemId = frame.decodeWireId(payloadOffset + 4, dataOffset) ?: return null
        val data = frame.copyOfRange(dataOffset, frame.size)
        return Triple(peerId, itemId, data)
    }
}

@Serializable
internal data class WsPeerSummaryDto(
    val peerId: String,
    val name: String,
    val os: String = "WEB",
    val transport: String = "webrtc",
    val joinedAtMs: Long = 0L,
)

@Serializable
internal data class WsServerMessageDto(
    val type: String,
    val peerId: String? = null,
    val roomId: String? = null,
    val roomMode: String? = null,
    val resumeToken: String? = null,
    val privateRelayEnabled: Boolean = false,
    val peers: List<WsPeerSummaryDto> = emptyList(),
    val peer: WsPeerSummaryDto? = null,
    val fromPeerId: String? = null,
    val payload: JsonObject? = null,
    val message: String? = null,
)

@Serializable
internal data class WsRelayControlOutgoingDto(
    val type: String = "relay-control",
    val targetPeerId: String,
    val payload: JsonObject,
)

@Serializable
internal data class WebWireItemMeta(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: TransferItemKind = TransferItemKind.FILE,
    val textContent: String? = null,
    val relativePath: String? = null,
)

@Serializable
internal data class WebWireOffer(
    val type: String = "OFFER",
    val sessionId: String,
    val verificationCode: String,
    val senderName: String,
    val senderOs: String,
    val items: List<WebWireItemMeta>,
    val ackFlowControl: Boolean = false,
)

@Serializable
internal data class WebWireResponse(
    val type: String = "RESPONSE",
    val sessionId: String,
    val decision: String,
    val reason: String? = null,
    val ackFlowControl: Boolean = false,
)

@Serializable
internal data class WebWireFileEvent(
    val type: String,
    val sessionId: String,
    val itemId: String,
    val resumeOffset: Long = 0L,
)

@Serializable
internal data class WebWireProgressAck(
    val type: String = "PROGRESS_ACK",
    val sessionId: String,
    val itemId: String,
    val bytesReceived: Long,
)

@Serializable
internal data class WebWireSessionAck(
    val type: String = "SESSION_ACK",
    val sessionId: String,
)

@Serializable
internal data class WebWireCancel(
    val type: String = "CANCEL",
    val sessionId: String,
    val reason: String? = null,
)

internal fun WsPeerSummaryDto.toPeerDevice(): PeerDevice =
    PeerDevice(
        id = "ws:$peerId",
        name = name,
        os = parseEnumOrDefault(os, DeviceOS.WEB),
        host = "$WS_PEER_HOST_PREFIX$peerId",
        port = 0,
        isTrusted = false,
        isRelay = true,
    )

internal fun TransferItem.toWebWireMeta(): WebWireItemMeta =
    WebWireItemMeta(
        id = id,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        kind = kind,
        relativePath = sanitizeRelativePath(relativePath),
    )

internal fun WebWireOffer.toIncomingTransferSession(fromPeerId: String): TransferSession =
    TransferSession(
        sessionId = sessionId,
        peer =
            PeerDevice(
                id = "ws:$fromPeerId",
                name = sanitizePeerDisplayName(senderName),
                os = parseEnumOrDefault(senderOs, DeviceOS.WEB),
                host = "$WS_PEER_HOST_PREFIX$fromPeerId",
                port = 0,
                isTrusted = false,
                isRelay = true,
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

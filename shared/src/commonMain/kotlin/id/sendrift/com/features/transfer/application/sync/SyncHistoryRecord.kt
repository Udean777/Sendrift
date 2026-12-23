package id.sendrift.com.features.transfer.application.sync

import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.MAX_TRANSFER_INLINE_TEXT_BYTES
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import id.sendrift.com.features.transfer.domain.sanitizePeerDisplayName
import id.sendrift.com.features.transfer.domain.sanitizeReceivedFileName

/** Retains the original values for retries and normalizes them when applied to local history. */
data class SyncHistoryRecord(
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
    val updatedAt: Long = createdAt,
    val itemKind: String = TransferItemKind.FILE.name,
    val textContent: String? = null,
) {
    fun toDomain(): TransferHistoryRecord {
        val parsedKind = parseEnumOrDefault(itemKind, TransferItemKind.FILE)
        val sanitizedMime =
            mimeType
                .filterNot { it.code < 32 || it.code == 127 }
                .trim()
                .take(256)
                .ifBlank { "application/octet-stream" }
        val boundedText =
            textContent?.takeIf {
                (parsedKind == TransferItemKind.TEXT || parsedKind == TransferItemKind.LINK) &&
                    it.encodeToByteArray().size.toLong() <= MAX_TRANSFER_INLINE_TEXT_BYTES
            }
        val safeKind =
            if (parsedKind == TransferItemKind.LINK && (boundedText == null || !isSafeHttpLink(boundedText.trim()))) {
                TransferItemKind.TEXT
            } else {
                parsedKind
            }
        return TransferHistoryRecord(
            id = id,
            sessionId = sessionId,
            peerId = peerId,
            peerName = sanitizePeerDisplayName(peerName),
            peerOs = parseEnumOrDefault(peerOs, DeviceOS.ANDROID),
            fileName = sanitizeReceivedFileName(fileName),
            mimeType = sanitizedMime,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            status = parseEnumOrDefault(status, TransferRecordStatus.COMPLETED),
            isIncoming = isIncoming,
            durationMs = durationMs.coerceAtLeast(0L),
            createdAt = createdAt.coerceAtLeast(0L),
            itemKind = safeKind,
            textContent = boundedText,
        )
    }
}

fun TransferHistoryRecord.toSyncHistoryRecord(updatedAt: Long = createdAt): SyncHistoryRecord =
    SyncHistoryRecord(
        id = id,
        sessionId = sessionId,
        peerId = peerId,
        peerName = peerName,
        peerOs = peerOs.name,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        status = status.name,
        isIncoming = isIncoming,
        durationMs = durationMs,
        createdAt = createdAt,
        updatedAt = updatedAt,
        itemKind = itemKind.name,
        textContent = textContent,
    )

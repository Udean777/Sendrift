package id.sendrift.com.core.network

import id.sendrift.com.core.util.parseEnumOrDefault
import id.sendrift.com.features.transfer.data.PeerWireProtocol
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.data.sanitizePeerDisplayName
import id.sendrift.com.features.transfer.data.sanitizeReceivedFileName
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val DefaultSendriftJson: Json =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

@Serializable
data class TransferHistoryDto(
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
                    it.encodeToByteArray().size.toLong() <= PeerWireProtocol.MAX_INLINE_TEXT_BYTES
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

fun TransferHistoryRecord.toDto(updatedAt: Long = createdAt): TransferHistoryDto =
    TransferHistoryDto(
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

@Serializable
enum class SyncOperationType {
    UPSERT,
    DELETE,
}

@Serializable
data class SyncOperationDto(
    val operationId: String,
    val recordId: String,
    val type: SyncOperationType,
    val payload: TransferHistoryDto? = null,
    val clientUpdatedAt: Long,
)

@Serializable
data class SyncPushRequest(
    val operations: List<SyncOperationDto>,
)

@Serializable
data class SyncConflictDto(
    val operationId: String,
    val recordId: String,
    val serverRecord: TransferHistoryDto,
)

@Serializable
data class SyncPushResponse(
    val acceptedOperationIds: List<String> = emptyList(),
    val conflicts: List<SyncConflictDto> = emptyList(),
    val serverTimestampMs: Long = 0L,
)

class SendriftApiException(
    val statusCode: Int,
    override val message: String,
) : Exception(message)

interface SendriftSyncApi {
    suspend fun pushOperations(operations: List<SyncOperationDto>): SyncPushResponse

    suspend fun fetchHistorySince(sinceTimestampMs: Long): List<TransferHistoryDto>
}

class KtorSendriftSyncApi(
    private val httpClient: HttpClient,
    private val baseUrl: String,
    private val json: Json = DefaultSendriftJson,
) : SendriftSyncApi {
    private val normalizedBaseUrl = baseUrl.trimEnd('/')

    override suspend fun pushOperations(operations: List<SyncOperationDto>): SyncPushResponse {
        val response =
            httpClient.post("$normalizedBaseUrl/v1/transfers/sync") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(SyncPushRequest(operations)))
            }
        val body = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw SendriftApiException(
                statusCode = response.status.value,
                message = "Sync push failed (HTTP ${response.status.value})",
            )
        }
        return json.decodeFromString<SyncPushResponse>(body)
    }

    override suspend fun fetchHistorySince(sinceTimestampMs: Long): List<TransferHistoryDto> {
        val response =
            httpClient.get("$normalizedBaseUrl/v1/transfers/history") {
                parameter("since", sinceTimestampMs)
            }
        val body = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw SendriftApiException(
                statusCode = response.status.value,
                message = "History fetch failed (HTTP ${response.status.value})",
            )
        }
        return json.decodeFromString<List<TransferHistoryDto>>(body)
    }
}

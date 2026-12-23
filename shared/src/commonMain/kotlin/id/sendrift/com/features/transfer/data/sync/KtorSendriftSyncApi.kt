package id.sendrift.com.features.transfer.data.sync

import id.sendrift.com.core.network.DefaultSendriftJson
import id.sendrift.com.features.transfer.application.sync.PendingSyncOperation
import id.sendrift.com.features.transfer.application.sync.SendriftSyncApi
import id.sendrift.com.features.transfer.application.sync.SyncConflict
import id.sendrift.com.features.transfer.application.sync.SyncHistoryRecord
import id.sendrift.com.features.transfer.application.sync.SyncPushResult
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SendriftApiException(
    val statusCode: Int,
    override val message: String,
) : Exception(message)

class KtorSendriftSyncApi(
    private val httpClient: HttpClient,
    private val baseUrl: String,
    private val json: Json = DefaultSendriftJson,
) : SendriftSyncApi {
    private val normalizedBaseUrl = baseUrl.trimEnd('/')

    override suspend fun pushOperations(operations: List<PendingSyncOperation>): SyncPushResult {
        val response =
            httpClient.post("$normalizedBaseUrl/v1/transfers/sync") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(SyncPushRequest(operations.map { it.toDto() })))
            }
        val body = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw SendriftApiException(
                statusCode = response.status.value,
                message = "Sync push failed (HTTP ${response.status.value})",
            )
        }
        val result = json.decodeFromString<SyncPushResponse>(body)
        return SyncPushResult(
            acceptedOperationIds = result.acceptedOperationIds,
            conflicts =
                result.conflicts.map {
                    SyncConflict(it.operationId, it.recordId, it.serverRecord.toSyncHistoryRecord())
                },
            serverTimestampMs = result.serverTimestampMs,
        )
    }

    override suspend fun fetchHistorySince(sinceTimestampMs: Long): List<SyncHistoryRecord> {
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
        return json.decodeFromString<List<TransferHistoryDto>>(body).map { it.toSyncHistoryRecord() }
    }
}

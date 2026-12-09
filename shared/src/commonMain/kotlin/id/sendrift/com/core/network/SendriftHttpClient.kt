package id.sendrift.com.core.network

import io.ktor.client.HttpClient
import io.ktor.client.call.HttpClientCall
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

interface TokenProvider {
    suspend fun getAccessToken(): String?

    suspend fun refreshAccessToken(): String?
}

class InMemoryTokenProvider(
    initialToken: String? = null,
    private val onRefresh: suspend () -> String? = { null },
) : TokenProvider {
    private val mutex = Mutex()
    private var currentToken: String? = initialToken

    override suspend fun getAccessToken(): String? = mutex.withLock { currentToken }

    override suspend fun refreshAccessToken(): String? =
        mutex.withLock {
            val refreshed = onRefresh()
            if (refreshed != null) {
                currentToken = refreshed
            }
            refreshed
        }
}

data class RetryPolicy(
    val maxRetries: Int = 3,
    val baseDelayMs: Long = 200L,
    val maxDelayMs: Long = 2_000L,
) {
    fun delayForAttempt(attempt: Int): Long {
        val multiplier = 1L shl attempt.coerceIn(0, 10)
        return min(baseDelayMs * multiplier, maxDelayMs)
    }
}

private val RETRYABLE_STATUS_CODES =
    setOf(
        HttpStatusCode.RequestTimeout.value,
        HttpStatusCode.TooManyRequests.value,
    )

private fun isRetryableStatus(statusCode: Int): Boolean = statusCode in RETRYABLE_STATUS_CODES || statusCode in 500..599

fun createSendriftHttpClient(
    engine: HttpClientEngine,
    tokenProvider: TokenProvider,
    retryPolicy: RetryPolicy = RetryPolicy(),
    delayFn: suspend (Long) -> Unit = { delay(it.milliseconds) },
): HttpClient {
    val refreshMutex = Mutex()
    val client =
        HttpClient(engine) {
            expectSuccess = false
        }

    client.plugin(HttpSend).intercept { request ->
        var tokenUsed = tokenProvider.getAccessToken()
        request.applyBearerToken(tokenUsed)

        var attempt = 0
        var hasRefreshed = false
        var finalCall: HttpClientCall? = null

        while (finalCall == null) {
            val call =
                try {
                    execute(request)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Throwable) {
                    if (attempt >= retryPolicy.maxRetries) throw e
                    delayFn(retryPolicy.delayForAttempt(attempt))
                    attempt++
                    continue
                }

            val status = call.response.status.value

            if (status == HttpStatusCode.Unauthorized.value && !hasRefreshed) {
                hasRefreshed = true
                val newToken =
                    refreshMutex.withLock {
                        val latest = tokenProvider.getAccessToken()
                        if (latest != null && latest != tokenUsed) {
                            latest
                        } else {
                            tokenProvider.refreshAccessToken()
                        }
                    }
                if (newToken != null) {
                    tokenUsed = newToken
                    request.applyBearerToken(newToken)
                    continue
                }
                finalCall = call
                continue
            }

            if (isRetryableStatus(status) && attempt < retryPolicy.maxRetries) {
                delayFn(retryPolicy.delayForAttempt(attempt))
                attempt++
                continue
            }

            finalCall = call
        }

        finalCall
    }

    return client
}

private fun HttpRequestBuilder.applyBearerToken(token: String?) {
    headers.remove(HttpHeaders.Authorization)
    if (!token.isNullOrBlank()) {
        header(HttpHeaders.Authorization, "Bearer $token")
    }
}

package id.sendrift.com.core.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SendriftHttpClientTest {
    @Test
    fun `attaches bearer token from token provider`() =
        runTest {
            var capturedAuth: String? = null
            val engine =
                MockEngine { request ->
                    capturedAuth = request.headers[HttpHeaders.Authorization]
                    respond("ok", HttpStatusCode.OK)
                }
            val client =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider(initialToken = "token-abc"),
                    delayFn = {},
                )

            val response = client.get("https://sync.sendrift.local/ping")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("Bearer token-abc", capturedAuth)
            client.close()
        }

    @Test
    fun `refreshes token on 401 and retries request once`() =
        runTest {
            val seenTokens = mutableListOf<String?>()
            var refreshCalls = 0
            val engine =
                MockEngine { request ->
                    val auth = request.headers[HttpHeaders.Authorization]
                    seenTokens.add(auth)
                    if (auth == "Bearer expired-token") {
                        respond("unauthorized", HttpStatusCode.Unauthorized)
                    } else {
                        respond("refreshed-ok", HttpStatusCode.OK)
                    }
                }
            val tokenProvider =
                InMemoryTokenProvider(initialToken = "expired-token") {
                    refreshCalls++
                    "fresh-token"
                }
            val client =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = tokenProvider,
                    delayFn = {},
                )

            val response = client.get("https://sync.sendrift.local/v1/transfers/history")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("refreshed-ok", response.bodyAsText())
            assertEquals(1, refreshCalls)
            assertEquals<List<String?>>(
                listOf("Bearer expired-token", "Bearer fresh-token"),
                seenTokens,
            )
            client.close()
        }

    @Test
    fun `does not loop infinitely when 401 persists after refresh`() =
        runTest {
            var attempts = 0
            var refreshCalls = 0
            val engine =
                MockEngine {
                    attempts++
                    respond("still unauthorized", HttpStatusCode.Unauthorized)
                }
            val tokenProvider =
                InMemoryTokenProvider(initialToken = "old") {
                    refreshCalls++
                    "still-bad"
                }
            val client =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = tokenProvider,
                    delayFn = {},
                )

            val response = client.get("https://sync.sendrift.local/v1/transfers/history")

            assertEquals(HttpStatusCode.Unauthorized, response.status)
            assertEquals(1, refreshCalls)
            assertEquals(2, attempts)
            client.close()
        }

    @Test
    fun `retries 503 and 429 with exponential backoff until success`() =
        runTest {
            var attempts = 0
            val recordedDelays = mutableListOf<Long>()
            val engine =
                MockEngine {
                    attempts++
                    when (attempts) {
                        1 -> respond("busy", HttpStatusCode.ServiceUnavailable)
                        2 -> respond("rate limited", HttpStatusCode.TooManyRequests)
                        else -> respond("recovered", HttpStatusCode.OK)
                    }
                }
            val client =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider(initialToken = "valid"),
                    retryPolicy = RetryPolicy(maxRetries = 3, baseDelayMs = 100L, maxDelayMs = 1_000L),
                    delayFn = { recordedDelays.add(it) },
                )

            val response = client.get("https://sync.sendrift.local/v1/transfers/history")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("recovered", response.bodyAsText())
            assertEquals(3, attempts)
            assertEquals(listOf(100L, 200L), recordedDelays)
            client.close()
        }

    @Test
    fun `retries transient network exceptions and throws after max retries`() =
        runTest {
            var attempts = 0
            val engine =
                MockEngine {
                    attempts++
                    throw IllegalStateException("Connection reset by peer")
                }
            val client =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider(),
                    retryPolicy = RetryPolicy(maxRetries = 2, baseDelayMs = 50L),
                    delayFn = {},
                )

            assertFailsWith<IllegalStateException> {
                client.get("https://sync.sendrift.local/v1/transfers/history")
            }
            assertEquals(3, attempts)
            client.close()
        }

    @Test
    fun `does not retry non-retryable 400 client error`() =
        runTest {
            var attempts = 0
            val engine =
                MockEngine {
                    attempts++
                    respond(
                        content = """{"error":"bad request"}""",
                        status = HttpStatusCode.BadRequest,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            val client =
                createSendriftHttpClient(
                    engine = engine,
                    tokenProvider = InMemoryTokenProvider(),
                    retryPolicy = RetryPolicy(maxRetries = 3),
                    delayFn = {},
                )

            val response = client.get("https://sync.sendrift.local/v1/transfers/history")

            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertEquals(1, attempts)
            client.close()
        }
}

package com.pafoid.skate.engine.net.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Timeouts of one attempt, and how long and how often a sleeping service is retried. */
data class WakePolicy(
    val connectTimeoutMs: Int = 5_000,
    val readTimeoutMs: Int = 20_000,
    /** A sleeping free-plan service answers within about a minute. */
    val wakeBudgetMs: Long = 75_000,
    val retryDelaysMs: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L),
)

/**
 * [OnlineHttp] over [HttpURLConnection], which exists on desktop and Android (`java.net.http` does not). A service
 * on a free plan sleeps when idle and takes up to a minute to wake: while it wakes, connections fail or the proxy
 * answers 502 to 504, so those are retried with growing pauses until the policy's wake budget has passed since the
 * first try. Bodies are not streamed: a streaming [HttpURLConnection] throws on a 401 instead of giving its status.
 */
class HttpOnlineHttp(
    baseUrl: String,
    private val policy: WakePolicy = WakePolicy(),
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val clock: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) : OnlineHttp {
    private val root = baseUrl.trim().trimEnd('/') + "/v1"

    override suspend fun send(request: OnlineRequest): OnlineResponse {
        val start = clock()
        var attempt = 0
        while (true) {
            val outcome = try {
                withContext(Dispatchers.IO) { once(request) }
            } catch (e: IOException) {
                e
            }
            if (outcome is OnlineResponse && outcome.status !in WAKING) return outcome
            val delays = policy.retryDelaysMs
            val wait = delays[minOf(attempt, delays.lastIndex)]
            if (clock() - start + wait >= policy.wakeBudgetMs) {
                return outcome as? OnlineResponse ?: throw outcome as IOException
            }
            pause(wait)
            attempt++
        }
    }

    private fun once(request: OnlineRequest): OnlineResponse {
        val c = open(URL(root + request.path))
        try {
            c.requestMethod = request.method
            c.connectTimeout = policy.connectTimeoutMs
            c.readTimeout = policy.readTimeoutMs
            c.useCaches = false
            c.instanceFollowRedirects = false
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("User-Agent", "skate-engine")
            request.bearer?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            request.body?.let { body ->
                val bytes = body.toByteArray(Charsets.UTF_8)
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(bytes) }
            }
            val status = c.responseCode
            val stream = if (status >= HttpURLConnection.HTTP_BAD_REQUEST) c.errorStream else c.inputStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val retryAfter = c.getHeaderField("Retry-After")?.trim()?.toIntOrNull()
            return OnlineResponse(status, text, retryAfter)
        } finally {
            c.disconnect()
        }
    }

    private companion object {
        val WAKING = setOf(502, 503, 504)
    }
}

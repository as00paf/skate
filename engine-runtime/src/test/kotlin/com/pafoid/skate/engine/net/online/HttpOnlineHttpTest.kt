package com.pafoid.skate.engine.net.online

import kotlinx.coroutines.test.runTest
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The HTTP transport over fake connections: no socket is opened. */
class HttpOnlineHttpTest {
    private class FakeConnection(
        url: URL,
        private val status: Int?,
        private val body: String,
        private val headers: Map<String, String>,
    ) : HttpURLConnection(url) {
        val sentBody = ByteArrayOutputStream()
        val properties = mutableMapOf<String, String>()
        var disconnected = false

        override fun connect() = Unit
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun setRequestProperty(key: String, value: String) { properties[key] = value }
        override fun getOutputStream(): OutputStream = sentBody
        override fun getResponseCode(): Int = status ?: throw IOException("connect timed out")
        override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray())
        override fun getErrorStream(): InputStream = ByteArrayInputStream(body.toByteArray())
        override fun getHeaderField(name: String): String? = headers[name]
    }

    private val opened = mutableListOf<FakeConnection>()
    private var now = 0L
    private val pauses = mutableListOf<Long>()

    /** Each attempt answers the next status of [statuses]; null is a network failure. */
    private fun http(
        vararg statuses: Int?,
        body: String = "{}",
        headers: Map<String, String> = emptyMap(),
        budget: Long = 75_000,
    ) =
        HttpOnlineHttp("https://online.example.com/", WakePolicy(wakeBudgetMs = budget),
            open = { url -> FakeConnection(url, statuses[opened.size], body, headers).also { opened += it } },
            clock = { now }, pause = { pauses += it; now += it })

    @Test
    fun `a request goes to the v1 path with its method, headers and body`() = runTest {
        val request = OnlineRequest("POST", "/installs", """{"name":"Ada"}""", "tok")
        val r = http(201, body = """{"ok":true}""").send(request)
        assertEquals(OnlineResponse(201, """{"ok":true}"""), r)
        val c = opened.single()
        assertEquals("https://online.example.com/v1/installs", c.url.toString())
        assertEquals("POST", c.requestMethod)
        assertEquals("Bearer tok", c.properties["Authorization"])
        assertTrue(c.properties.getValue("Content-Type").startsWith("application/json"))
        assertEquals("""{"name":"Ada"}""", c.sentBody.toString())
        assertTrue(c.disconnected)
    }

    @Test
    fun `an error status returns its body and Retry-After without retrying`() = runTest {
        val limited = http(429, body = """{"error":"slow down"}""", headers = mapOf("Retry-After" to " 7 "))
        val r = limited.send(OnlineRequest("GET", "/ip"))
        assertEquals(OnlineResponse(429, """{"error":"slow down"}""", 7), r)
        assertEquals(1, opened.size)
    }

    @Test
    fun `a waking service is retried until it answers`() = runTest {
        val r = http(null, 503, 502, 200).send(OnlineRequest("GET", "/games/g/boards"))
        assertEquals(200, r.status)
        assertEquals(4, opened.size)
        assertEquals(listOf(1_000L, 2_000L, 4_000L), pauses)
    }

    @Test
    fun `past the wake budget the last failure is returned`() = runTest {
        val statuses = arrayOfNulls<Int>(20)
        assertFailsWith<IOException> { http(*statuses, budget = 20_000).send(OnlineRequest("GET", "/ip")) }
        assertTrue(now < 20_000, "waited $now ms")
        opened.clear()
        now = 0
        val gateway = Array<Int?>(20) { 504 }
        assertEquals(504, http(*gateway, budget = 5_000).send(OnlineRequest("GET", "/ip")).status)
    }
}

package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.JoinCodeRequest
import com.pafoid.skate.engine.net.JoinCodeResult
import com.pafoid.skate.testing.orFail
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HostedJoinCodeTest {
    private val request = JoinCodeRequest(port = 27_015, protocol = 2, lanAddresses = listOf("192.168.1.20"))

    private fun TestScope.setup(onChanged: (String) -> Unit = {}): Pair<FakeOnlineService, HostedJoinCode> {
        val service = FakeOnlineService(now = { testScheduler.currentTime })
        val resolver = ServiceJoinCodeResolver(service.client("203.0.113.5"), "crashbang") { "host-token" }
        return service to HostedJoinCode(resolver, request, onCodeChanged = onChanged)
    }

    @Test
    fun `heartbeats every 30 s keep the code alive past its 90 s lifetime`() = runTest {
        val (service, hosted) = setup()
        hosted.publish()
        val code = assertNotNull(hosted.code)
        val beats = backgroundScope.launch { hosted.runHeartbeats() }
        advanceTimeBy(10 * 60_000L)
        runCurrent()
        assertTrue(service.isLive(code))
        assertEquals(20, service.requests.count { it.method == "PUT" })
        beats.cancel()
    }

    @Test
    fun `without heartbeats the code expires`() = runTest {
        val (service, hosted) = setup()
        hosted.publish()
        advanceTimeBy(90_001)
        assertFalse(service.isLive(hosted.code.orFail()))
    }

    @Test
    fun `a code the service forgot is published again with the same code`() = runTest {
        val changed = mutableListOf<String>()
        val (service, hosted) = setup { changed += it }
        hosted.publish()
        val code = hosted.code.orFail()
        service.restart()
        assertTrue(hosted.beat())
        assertEquals(code, hosted.code)
        assertTrue(service.isLive(code))
        assertTrue(changed.isEmpty())
        assertEquals("\"code\":\"$code\"" in service.requests.last().body.orFail(), true)
    }

    @Test
    fun `a forgotten code taken by another host is replaced and reported`() = runTest {
        val changed = mutableListOf<String>()
        val (service, hosted) = setup { changed += it }
        hosted.publish()
        val code = hosted.code.orFail()
        service.restart()
        ServiceJoinCodeResolver(service.client("198.51.100.7"), "crashbang") { "other" }
            .publish(request.copy(preferredCode = code))
        assertTrue(hosted.beat())
        assertEquals(listOf(hosted.code.orFail()), changed)
        assertTrue(hosted.code != code)
    }

    @Test
    fun `a sleeping service keeps the code and the next beat recovers`() = runTest {
        val (service, hosted) = setup()
        hosted.publish()
        val code = hosted.code.orFail()
        service.down = true
        assertTrue(hosted.beat())
        assertNotNull(hosted.lastFailure)
        assertEquals(code, hosted.code)
        service.down = false
        assertTrue(hosted.beat())
        assertNull(hosted.lastFailure)
    }

    @Test
    fun `unpublish deletes the code and stops the heartbeats`() = runTest {
        val (service, hosted) = setup()
        hosted.publish()
        val code = hosted.code.orFail()
        val beats = backgroundScope.launch { hosted.runHeartbeats() }
        advanceTimeBy(31_000)
        hosted.unpublish()
        assertNull(hosted.code)
        assertFalse(service.isLive(code))
        val puts = service.requests.count { it.method == "PUT" }
        advanceTimeBy(120_000)
        assertEquals(puts, service.requests.count { it.method == "PUT" })
        assertTrue(beats.isCompleted)
        assertFalse(hosted.beat())
    }

    @Test
    fun `a failed publish leaves no code`() = runTest {
        val (service, hosted) = setup()
        service.down = true
        val r = hosted.publish()
        assertTrue(r is JoinCodeResult.Failed)
        assertNull(hosted.code)
        assertNotNull(hosted.lastFailure)
    }
}

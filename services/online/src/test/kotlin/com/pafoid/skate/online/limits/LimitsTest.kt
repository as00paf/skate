package com.pafoid.skate.online.limits

import com.pafoid.skate.online.FakeClock
import com.pafoid.skate.online.HOUR_MS
import com.pafoid.skate.online.MINUTE_MS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RateLimiterTest {
    private val clock = FakeClock()

    @Test
    fun Acquire_FullBucketThenRetryAfterTheNextToken() {
        val limiter = RateLimiter(Rate(30, MINUTE_MS), clock)
        repeat(30) { assertEquals(0, limiter.acquire("ip")) }
        assertEquals(2, limiter.acquire("ip"), "one token every 2 s")
        assertEquals(0, limiter.acquire("other"), "keys are separate")
        clock.advance(2000)
        assertEquals(0, limiter.acquire("ip"))
        assertTrue(limiter.acquire("ip") > 0)
    }

    @Test
    fun Acquire_RefillsUpToTheCapacityOnly() {
        val limiter = RateLimiter(Rate(5, HOUR_MS), clock)
        clock.advance(10 * HOUR_MS)
        repeat(5) { assertEquals(0, limiter.acquire("ip")) }
        assertEquals(720, limiter.acquire("ip"))
    }

    @Test
    fun Prune_DropsFullBucketsAndKeepsEmptyOnes() {
        val limiter = RateLimiter(Rate(1, MINUTE_MS), clock, maxKeys = 2)
        limiter.acquire("a")
        clock.advance(MINUTE_MS)
        limiter.acquire("b")
        limiter.acquire("c")
        assertTrue(limiter.acquire("b") > 0, "b stayed limited through the prune")
    }
}

class ViolationTrackerTest {
    private val clock = FakeClock()

    @Test
    fun FiveInADay_LockForTheLockTime_OldOnesForgotten() {
        val tracker = ViolationTracker(5, HOUR_MS, clock)
        repeat(4) { tracker.record("i") }
        clock.advance(25 * HOUR_MS)
        tracker.record("i")
        assertEquals(0, tracker.lockedForS("i"), "the first four are older than a day")
        repeat(4) { tracker.record("i") }
        assertEquals(3600, tracker.lockedForS("i"))
        clock.advance(HOUR_MS)
        assertEquals(0, tracker.lockedForS("i"))
    }
}

class NameRulesTest {
    private val rules = NameRules(listOf("badword", "Mod Erator"))

    @Test
    fun Check_TrimsCollapsesAndAcceptsTheAllowedCharacters() {
        assertEquals(NameCheck.Ok("Zoé_K-9.x y"), rules.check("  Zoé_K-9.x    y "))
        assertEquals(NameCheck.Ok("abc"), rules.check("abc"))
        assertEquals(NameCheck.Ok("x".repeat(16)), rules.check("x".repeat(16)))
    }

    @Test
    fun Check_RefusesLengthCharactersAndBlockedWords() {
        assertIs<NameCheck.Invalid>(rules.check("ab"))
        assertIs<NameCheck.Invalid>(rules.check("x".repeat(17)))
        assertIs<NameCheck.Invalid>(rules.check("a@b.c"))
        assertIs<NameCheck.Invalid>(rules.check("tab\tname\u0000"))
        assertIs<NameCheck.Invalid>(rules.check("xX B4D-w0rd Xx"))
        assertIs<NameCheck.Invalid>(rules.check("moderator"))
    }

    @Test
    fun FromResource_LoadsTheShippedList() {
        assertIs<NameCheck.Invalid>(NameRules.fromResource().check("Admin"))
    }
}

class ClientIpPolicyTest {
    @Test
    fun Resolve_TakesTheProxysEntryNotTheClients() {
        val policy = ClientIpPolicy()
        val forged = policy.resolve("1.2.3.4, 203.0.113.5", "10.1.1.1")
        assertEquals("203.0.113.5", forged, "a forged left entry is ignored")
        assertEquals("203.0.113.5", policy.resolve(" 203.0.113.5 ", "10.1.1.1"))
        assertEquals("10.1.1.1", policy.resolve(null, "10.1.1.1"))
        assertEquals("10.1.1.1", policy.resolve(" , ", "10.1.1.1"))
        assertEquals("1.2.3.4", ClientIpPolicy(trustedHops = 2).resolve("1.2.3.4, 203.0.113.5", "10.1.1.1"))
        assertEquals("10.1.1.1", ClientIpPolicy(trustedHops = 0).resolve("1.2.3.4", "10.1.1.1"))
    }
}

package com.pafoid.skate.online.codes

import com.pafoid.skate.online.FakeClock
import java.util.Random
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JoinCodeRegistryTest {
    private val clock = FakeClock()
    private val host = UUID.randomUUID()

    private fun JoinCodeRegistry.add(install: UUID = host, wanted: String? = null, game: String = "g") =
        register(game, install, HostAddress("203.0.113.5", 27015, 2, emptyList()), wanted)

    @Test
    fun Register_CodesUseTheCrockfordAlphabet() {
        val registry = JoinCodeRegistry(clock, Random(1))
        repeat(50) {
            val code = assertNotNull(registry.add(UUID.randomUUID())).code
            assertEquals(6, code.length)
            assertTrue(code.all { it in JoinCodeRegistry.ALPHABET }, code)
        }
        assertEquals(50, registry.size())
    }

    @Test
    fun Register_CollisionPicksAnotherCode_FullRegistryRefuses() {
        val registry = JoinCodeRegistry(clock, Random(7), maxCodes = 2)
        val a = assertNotNull(registry.add(UUID.randomUUID())).code
        val b = assertNotNull(registry.add(UUID.randomUUID())).code
        assertNotEquals(a, b)
        assertNull(registry.add(UUID.randomUUID()))
    }

    @Test
    fun Expiry_FollowsTheLastHeartbeat() {
        val registry = JoinCodeRegistry(clock, ttlMs = 90_000)
        val code = assertNotNull(registry.add()).code
        clock.advance(89_999)
        assertEquals(HostCheck.OK, registry.heartbeat("g", code, host))
        clock.advance(89_999)
        assertNotNull(registry.lookup("g", code))
        clock.advance(1)
        assertNull(registry.lookup("g", code))
        assertEquals(HostCheck.NOT_FOUND, registry.heartbeat("g", code, host))
    }

    @Test
    fun Wanted_GivenBackWhenFreeOrOwn_NotWhenAnotherHostHoldsIt() {
        val registry = JoinCodeRegistry(clock)
        val code = assertNotNull(registry.add()).code
        assertEquals(code, registry.add(wanted = code)?.code, "re-registering keeps the own code")
        assertNotEquals(code, registry.add(UUID.randomUUID(), wanted = code)?.code)
        assertEquals("7KQ2MX", registry.add(UUID.randomUUID(), wanted = "7kq-2mx")?.code)
        assertEquals("7KQ2MX", registry.add(UUID.randomUUID(), wanted = "7KQ2MX", game = "other")?.code, "per game")
    }

    @Test
    fun Normalize_MatchesTheEnginesJoinCode() {
        assertEquals("7KQ2MX", JoinCodeRegistry.normalize(" 7kq-2mx "))
        assertEquals("101100", JoinCodeRegistry.normalize("lOi1oo"))
        assertNull(JoinCodeRegistry.normalize("7KQ2M"))
        assertNull(JoinCodeRegistry.normalize("7KQ2MU"), "U is not in Crockford's alphabet")
    }
}

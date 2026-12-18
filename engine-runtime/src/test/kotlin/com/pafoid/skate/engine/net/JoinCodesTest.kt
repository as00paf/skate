package com.pafoid.skate.engine.net

import kotlinx.coroutines.test.runTest
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JoinCodesTest {
    @Test
    fun `endpoints parse with and without a port`() {
        assertEquals(HostEndpoint("203.0.113.5", 27_015), HostEndpoint.parse("203.0.113.5", 27_015))
        assertEquals(HostEndpoint("203.0.113.5", 27_016), HostEndpoint.parse(" 203.0.113.5:27016 ", 27_015))
        assertEquals(HostEndpoint("2001:db8::5", 27_015), HostEndpoint.parse("2001:db8::5", 27_015))
        assertEquals(HostEndpoint("2001:db8::5", 27_015), HostEndpoint.parse("[2001:db8::5]", 27_015))
        assertEquals(HostEndpoint("2001:db8::5", 27_016), HostEndpoint.parse("[2001:db8::5]:27016", 27_015))
        assertEquals(HostEndpoint("host.example", 27_015), HostEndpoint.parse("host.example", 27_015))
        val invalid = listOf("", " ", "1.2.3.4:", "1.2.3.4:0", "1.2.3.4:70000", "1.2.3.4:x")
        val invalidBracketed = listOf("[::1", "[]:1", "[::1]x", "[1.2.3.4]", "a b")
        for (bad in invalid + invalidBracketed) assertNull(HostEndpoint.parse(bad, 27_015), bad)
    }

    @Test
    fun `endpoints print IPv6 in brackets`() {
        assertEquals("203.0.113.5:27015", HostEndpoint("203.0.113.5", 27_015).toString())
        assertEquals("[2001:db8::5]:27015", HostEndpoint("2001:db8::5", 27_015).toString())
    }

    @Test
    fun `codes normalize like Crockford base32`() {
        assertEquals("7KQ2MX", JoinCode.normalize("7kq2mx"))
        assertEquals("7KQ2MX", JoinCode.normalize(" 7KQ-2MX "))
        assertEquals("010110", JoinCode.normalize("OlOIiO"))
        for (bad in listOf("", "7KQ2M", "7KQ2MXX", "7KQ2MU", "7KQ2M!")) assertNull(JoinCode.normalize(bad), bad)
    }

    @Test
    fun `only a joiner behind the same public address gets LAN candidates`() {
        val lan = listOf("192.168.1.20", "not an address", "fd00::20")
        val public = listOf(HostEndpoint("203.0.113.5", 27_015))
        assertEquals(public, joinCandidates("203.0.113.5", lan, "198.51.100.7", 27_015))
        assertEquals(public, joinCandidates("203.0.113.5", lan, null, 27_015))
        assertEquals(
            listOf(HostEndpoint("192.168.1.20", 27_015), HostEndpoint("fd00::20", 27_015)) + public,
            joinCandidates("203.0.113.5", lan, "203.0.113.5", 27_015),
        )
    }

    @Test
    fun `IPv6 public addresses compare by value`() {
        val c = joinCandidates("2001:db8:0:0::5", listOf("192.168.1.20"), "2001:DB8::5", 27_015)
        assertEquals(listOf(HostEndpoint("192.168.1.20", 27_015), HostEndpoint("2001:db8:0:0::5", 27_015)), c)
    }

    @Test
    fun `the unreachable message names the port`() {
        assertEquals(
            "Could not reach the host. The host must forward UDP port 27015 to their computer.",
            JoinMessages.unreachableHost(27_015),
        )
    }

    @Test
    fun `connectFirst stops at the first answer and names the port when none answers`() = runTest {
        val a = HostEndpoint("192.168.1.20", 4000)
        val b = HostEndpoint("203.0.113.5", 4000)
        val tried = mutableListOf<HostEndpoint>()
        assertEquals(JoinOutcome.Connected(a), connectFirst(listOf(a, b), 4000) { tried += it; true })
        assertEquals(listOf(a), tried)
        assertEquals(JoinOutcome.Failed(JoinMessages.unreachableHost(4000)), connectFirst(listOf(a, b), 4000) { false })
    }

    @Test
    fun `LAN addresses drop loopback, link-local and wildcard, IPv4 first`() {
        val all = listOf("fd00::20", "127.0.0.1", "192.168.1.20", "fe80::1", "169.254.3.4", "0.0.0.0", "::1")
            .plus("10.0.0.5")
            .map { InetAddress.getByName(it) }
        val expected = listOf("192.168.1.20", "10.0.0.5", "fd00:0:0:0:0:0:0:20")
        assertEquals(expected, LanAddresses.filter(all + InetAddress.getByName("192.168.1.20")))
    }
}

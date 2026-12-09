package com.pafoid.skate.engine.assets.ai

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

/** AST-74: the `.aiprofile` JSON format round-trips, fills missing values with defaults, and refuses newer files. */
class AiProfileTest {
    private val shooter = AiProfile(preferredRange = 12f, strafe = true, fleeHealth = 0.25f, patrolMode = PatrolMode.PING_PONG, patrolRoute = "Route A")

    @Test
    fun Profile_RoundTrips() {
        val text = shooter.encode()
        assertTrue("\"version\": ${AiProfile.VERSION}" in text, text)
        assertEquals(shooter, AiProfile.decode(text))
    }

    @Test
    fun MissingValues_AreTheDefaults() {
        val rusher = AiProfile.decode("""{ "version": 1, "preferredRange": 0, "fleeHealth": 0, "sightRange": 30 }""")
        assertEquals(AiProfile(sightRange = 30f), rusher)
        assertEquals(110f, rusher.fieldOfView)
    }

    @Test
    fun NewerAndBrokenFiles_AreRefused() {
        assertTrue("newer" in assertThrows<IOException> { AiProfile.decode("""{ "version": ${AiProfile.VERSION + 1} }""") }.message!!)
        assertThrows<IOException> { AiProfile.decode("not json") }
        assertThrows<IOException> { AiProfile.decode("""{ "patrolMode": "TELEPORT" }""") }
    }
}

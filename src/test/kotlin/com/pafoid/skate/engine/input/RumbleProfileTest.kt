package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.assets.serialization.engineJson
import kotlinx.serialization.encodeToString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** INP-17: rumble profiles saved with the project's input mappings. */
class RumbleProfileTest {
    private val hit = RumbleProfile("hit", strong = 1f, weak = 0.2f, duration = 0.15f)
    private val land = RumbleProfile("land", strong = 0.6f, weak = 0.6f, duration = 0.4f, pattern = RumblePattern.RAMP_DOWN)

    @Test
    fun RumbleProfile_ClampedKeepsValuesInRange() {
        val c = RumbleProfile("x", strong = 3f, weak = -1f, duration = 99f).clamped()
        assertEquals(RumbleProfile("x", strong = 1f, weak = 0f, duration = RUMBLE_MAX_DURATION), c)
        assertEquals(RUMBLE_MIN_DURATION, RumbleProfile("x", duration = 0f).clamped().duration)
    }

    @Test
    fun RumbleProfile_IdProblems() {
        val list = listOf(hit, land)
        assertEquals(RumbleProfileProblem.INVALID_ID, list.rumbleIdProblem("Big Hit"))
        assertEquals(RumbleProfileProblem.INVALID_ID, list.rumbleIdProblem(""))
        assertEquals(RumbleProfileProblem.DUPLICATE_ID, list.rumbleIdProblem("land"))
        assertEquals(RumbleProfileProblem.DUPLICATE_ID, list.rumbleIdProblem("land", replacing = "hit"))
        assertNull(list.rumbleIdProblem("hit", replacing = "hit"))
        assertNull(list.rumbleIdProblem("hit.big", replacing = "hit"))
        assertNull(list.rumbleIdProblem("crash"))
    }

    @Test
    fun RumbleProfile_WithProfileAddsReplacesAndRenamesInPlace() {
        val list = listOf(hit, land)
        assertEquals(listOf(hit, land, RumbleProfile("crash")), list.withProfile(RumbleProfile("crash")))
        assertEquals(listOf(hit.copy(strong = 0.5f), land), list.withProfile(hit.copy(strong = 0.5f)))
        assertEquals(listOf(hit.copy(id = "hit.big"), land), list.withProfile(hit.copy(id = "hit.big"), replacing = "hit"))
        assertEquals(listOf(hit.copy(strong = 1f), land), list.withProfile(hit.copy(strong = 7f)), "saved clamped")
        assertEquals(listOf(land), list.withoutProfile("hit"))
        assertEquals(land, list.profile("land"))
        assertNull(list.profile("nope"))
    }

    @Test
    fun RumbleProfile_PlaysThroughTheManager() {
        val sent = mutableListOf<Pair<Float, Float>>()
        val m = RumbleManager(object : RumbleBackend {
            override val supported = true
            override fun setRumble(pad: Int, strong: Float, weak: Float) { sent += strong to weak }
        })
        m.play(0, hit)
        assertEquals(1f to 0.2f, sent.last())
        m.update(0.2f)
        assertEquals(0f to 0f, sent.last(), "stops after the profile's duration")
    }

    @Test
    fun InputMappings_SavesRumbleProfilesAndReadsOldFiles() {
        val mappings = InputMappings(rumbleProfiles = listOf(hit, land))
        val back = engineJson.decodeFromString<InputMappings>(engineJson.encodeToString(mappings))
        assertEquals(listOf(hit, land), back.rumbleProfiles)
        assertTrue(engineJson.decodeFromString<InputMappings>("{}").rumbleProfiles.isEmpty(), "projects saved before INP-17")
    }
}

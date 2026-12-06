package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.assets.serialization.Serializer
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-46: the flick's shape, timing and playback, without ECS, window or GL. */
class FlickTest {

    private val profile = FlickProfile(durationSec = 0.4f, peak = 0.25f, lift = 0.2f, pitchDeg = 30f)

    @Test
    fun Flick_EnvelopeRisesToThePeakAndSettlesBack() {
        assertEquals(0f, Flick.envelope(profile, 0f), 1e-6f)
        assertEquals(1f, Flick.envelope(profile, 0.25f), 1e-6f)
        assertEquals(0f, Flick.envelope(profile, 1f), 1e-6f)
        assertTrue(Flick.envelope(profile, 0.1f) in 0f..1f)
        assertTrue(Flick.envelope(profile, 0.2f) > Flick.envelope(profile, 0.1f), "rising before the peak")
        assertTrue(Flick.envelope(profile, 0.8f) < Flick.envelope(profile, 0.5f), "settling after it")
        // Out-of-range input is clamped; a peak at 1 holds to the end, at 0 starts at full.
        assertEquals(0f, Flick.envelope(profile, -1f), 1e-6f)
        assertEquals(1f, Flick.envelope(profile.copy(peak = 1f), 1f), 1e-6f)
        assertEquals(1f, Flick.envelope(profile.copy(peak = 0f), 0f), 1e-6f)
    }

    @Test
    fun Flick_SnapFrontLoadsATurnAndAlwaysEndsComplete() {
        assertEquals(0.5f, Flick.timing(1f, 0.5f), 1e-6f)
        assertEquals(0.75f, Flick.timing(2f, 0.5f), 1e-6f)
        assertTrue(Flick.timing(0.5f, 0.5f) < 0.5f, "below 1 the turn is late")
        listOf(0.5f, 1f, 2f, 4f).forEach {
            assertEquals(0f, Flick.timing(it, 0f), 1e-6f)
            assertEquals(1f, Flick.timing(it, 1f), 1e-6f)
        }
        assertEquals(1f, Flick.timing(0f, 1f), 1e-6f, "a zero snap is clamped, not a division by zero")
    }

    @Test
    fun Flick_PoseIsTheProfileAtItsPeakScaledByStrength() {
        val offset = Vector3f()
        val rotation = Quaternionf()
        Flick.pose(profile, 0.25f, offset, rotation)
        assertEquals(0.2f, offset.y, 1e-5f)
        // Pitch tips the front (+Z) up.
        val nose = rotation.transform(Vector3f(0f, 0f, 1f))
        assertEquals(Math.sin(Math.toRadians(30.0)).toFloat(), nose.y, 1e-4f)

        Flick.pose(profile.copy(strength = 2f), 0.25f, offset, rotation)
        assertEquals(0.4f, offset.y, 1e-5f)
        Flick.pose(profile.copy(strength = 0f), 0.25f, offset, rotation)
        assertEquals(0f, offset.length(), 1e-6f)
        assertEquals(1f, rotation.w, 1e-6f)

        Flick.pose(FlickProfile(peak = 0.5f, side = 0.1f, forward = 0.3f, yawDeg = 90f), 0.5f, offset, rotation)
        assertEquals(Vector3f(0.1f, 0f, 0.3f), offset)
        assertEquals(1f, rotation.transform(Vector3f(0f, 0f, 1f)).x, 1e-4f, "yaw turns left: the front goes to +X")
    }

    @Test
    fun Flick_PlaybackRunsForItsDurationOrTheActionsTime() {
        val p = FlickPlayback()
        val offset = Vector3f()
        val rotation = Quaternionf()
        assertFalse(p.pose(offset, rotation))
        p.play(profile)
        assertEquals(0.4f, p.length)
        assertFalse(p.advance(0.1f))
        assertTrue(p.pose(offset, rotation))
        assertEquals(0.2f, offset.y, 1e-5f, "at 0.1 s of 0.4 s the board is at its peak")
        assertTrue(p.advance(0.3f), "ends at its duration")
        assertFalse(p.playing)
        assertFalse(p.pose(offset, rotation))
        assertEquals(0f, offset.length())

        p.play(profile.copy(durationSec = 0f), actionSec = 0.6f)
        assertEquals(0.6f, p.length, "a duration of 0 lasts the action")
        p.play(profile.copy(durationSec = 0f))
        assertEquals(Flick.FALLBACK_SEC, p.length)
        p.play(profile.copy(strength = 0f))
        assertFalse(p.playing, "strength 0 plays nothing")
    }

    @Test
    fun Flick_ProfileRoundTripsAndOldFilesGetDefaults() {
        val json = Serializer().json
        val tuned = FlickProfile(strength = 1.5f, durationSec = 0.2f, snap = 3f, rollDeg = 10f, repeat = true)
        assertEquals(tuned, json.decodeFromString(FlickProfile.serializer(), json.encodeToString(FlickProfile.serializer(), tuned)))
        assertEquals(FlickProfile(), json.decodeFromString(FlickProfile.serializer(), "{}"))
    }
}

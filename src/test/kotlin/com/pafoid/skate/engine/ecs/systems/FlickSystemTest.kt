package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.FlickComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.FlickProfile
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-46: a flick reused off the board, played from a character's state on any object placed by code. */
class FlickSystemTest {

    private val dt = 0.05f
    private val system = FlickSystem()

    private fun step(flick: FlickComponent, state: String, frames: Int = 1) = repeat(frames) { system.step(flick, state, dt) }

    @Test
    fun Flick_RepeatsWhileWalkingAndFinishesItsStepAfter() {
        val flick = FlickComponent(profile = FlickProfile(durationSec = 0.2f, lift = 0.05f, repeat = true))
        step(flick, "IDLE")
        assertFalse(flick.playback.playing, "standing: no step")
        step(flick, "walk")
        assertTrue(flick.playback.playing, "states match whatever their case")
        step(flick, "WALK", frames = 4)
        assertTrue(flick.playback.playing, "a repeating flick starts again while the character walks")
        assertTrue(flick.playback.time < 0.2f)

        step(flick, "IDLE")
        assertTrue(flick.playback.playing, "stopping lets the step finish")
        step(flick, "IDLE", frames = 4)
        assertFalse(flick.playback.playing)
    }

    @Test
    fun Flick_OneShotPlaysOncePerEntry() {
        val flick = FlickComponent(states = listOf("AIR"), profile = FlickProfile(durationSec = 0.1f, lift = 0.1f))
        step(flick, "AIR")
        assertTrue(flick.playback.playing)
        step(flick, "AIR", frames = 5)
        assertFalse(flick.playback.playing, "no repeat: once per jump")
        step(flick, "IDLE")
        step(flick, "AIR")
        assertTrue(flick.playback.playing, "the next jump flicks again")
    }

    @Test
    fun Flick_IsPutOnTheTransformAndTakenOffNextFrame() {
        val flick = FlickComponent(profile = FlickProfile(durationSec = 0.2f, peak = 0.5f, lift = 0.1f, forward = 0.2f, rollDeg = 10f))
        val transform = Transform(Vector3f(1f, 2f, 3f), Vector3f(1f), Vector3f(0f, 90f, 0f))
        step(flick, "WALK", frames = 3) // started on the first frame, then 0.1 s of 0.2 s: the peak

        system.apply(flick, transform)
        assertEquals(2.1f, transform.translation.y, 1e-4f)
        assertEquals(1.2f, transform.translation.x, 1e-4f, "forward in the object's own frame: +X when it faces +X")
        assertTrue(transform.rotation.distance(Vector3f(0f, 90f, 0f)) > 1f, "the roll turned it")

        FlickRestoreSystem.restore(flick, transform)
        assertEquals(Vector3f(1f, 2f, 3f), transform.translation)
        assertEquals(Vector3f(0f, 90f, 0f), transform.rotation)
    }

    @Test
    fun Flick_RestoreKeepsAPoseAnotherSystemWrote() {
        val flick = FlickComponent(profile = FlickProfile(durationSec = 0.2f, peak = 0.5f, lift = 0.1f))
        val transform = Transform(Vector3f(0f, 1f, 0f))
        step(flick, "WALK", frames = 2)
        system.apply(flick, transform)
        transform.translation.set(5f, 5f, 5f) // a camera placed itself again
        FlickRestoreSystem.restore(flick, transform)
        assertEquals(Vector3f(5f, 5f, 5f), transform.translation)

        // Nothing playing: the transform is left alone.
        val idle = FlickComponent()
        val still = Transform(Vector3f(0f, 1f, 0f))
        system.apply(idle, still)
        FlickRestoreSystem.restore(idle, still)
        assertEquals(Vector3f(0f, 1f, 0f), still.translation)
    }

    @Test
    fun FlickComponent_IsSavedAndCanBeAdded() {
        val c = FlickComponent(characterName = "Skater", states = listOf("RUN"), profile = FlickProfile(lift = 0.07f, repeat = true))
        val json = Serializer().json
        val text = json.encodeToString(Component.serializer(), c)
        val back = json.decodeFromString(Component.serializer(), text) as FlickComponent
        assertEquals("Skater", back.characterName)
        assertEquals(listOf("RUN"), back.states)
        assertEquals(c.profile, back.profile)
        assertFalse("applied" in text || "playback" in text, text)
        assertEquals(ComponentType.FLICK, ComponentType.FLICK.instantiate()!!.type)
    }
}

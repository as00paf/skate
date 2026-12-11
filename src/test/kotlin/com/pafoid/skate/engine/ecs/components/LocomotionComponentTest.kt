package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.LocomotionConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test

/** GPL-51 (EDT-121 review): inspector limits on the tuning, and an animations map of each component's own. */
class LocomotionComponentTest {

    private fun range(field: String): Range {
        val range: Range? = LocomotionComponent::class.java.getDeclaredField(field).getAnnotation(Range::class.java)
        assertNotNull(range, "$field has no @Range")
        return range!!
    }

    @Test
    fun `speeds, acceleration, rotation, jump height and times cannot go negative`() {
        listOf("walkSpeed", "runSpeed", "acceleration", "rotationSpeed", "jumpHeight", "takeOffTime", "coyoteTime", "jumpBufferTime", "minAirTime")
            .forEach { field ->
                val r = range(field)
                assertEquals(0.0, r.min, field)
                assertEquals(Double.MAX_VALUE, r.max, field)
            }
    }

    @Test
    fun `dead zone, run threshold, air control and jump release scale are fractions`() {
        listOf("moveDeadZone", "runInputThreshold", "airControl", "jumpReleaseScale").forEach { field ->
            val r = range(field)
            assertEquals(0.0, r.min, field)
            assertEquals(1.0, r.max, field)
        }
    }

    @Test
    fun `default components never share the animations map, with each other or the defaults`() {
        val a = LocomotionComponent()
        val b = LocomotionComponent()

        assertNotSame(a.animations, b.animations)
        assertNotSame(LocomotionConfig.DEFAULT_ANIMATIONS, a.animations)
        assertEquals(LocomotionConfig.DEFAULT_ANIMATIONS, a.animations)
        assertEquals(LocomotionConfig.DEFAULT_ANIMATIONS.keys.toList(), a.animations.keys.toList(), "order kept")
    }

    @Test
    fun `applyPreset and toPreset copy the animations map`() {
        val preset = LocomotionConfig(animations = linkedMapOf("IDLE" to "idle.fbx", "WALK" to "walk.fbx"))
        val a = locomotionOf(preset)
        val b = locomotionOf(preset)

        assertNotSame(preset.animations, a.animations)
        assertNotSame(a.animations, b.animations)
        assertEquals(preset.animations, a.animations)
        assertNotSame(a.animations, a.toPreset().animations)
        assertEquals(a.animations, a.toPreset().animations)
    }
}

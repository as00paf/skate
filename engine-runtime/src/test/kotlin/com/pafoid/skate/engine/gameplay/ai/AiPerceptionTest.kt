package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AiPerceptionTest {

    private val tuning = AiProfile(sightRange = 20f, fieldOfView = 90f)
    private val eye = Vector3f(0f, 1.6f, 0f)
    private val world = SightWorld()
    private val target = GameObject("Player")

    private fun sees(feet: Vector3f, yaw: Float = 0f, profile: AiProfile = tuning): Boolean {
        world.box(target, Vector3f(feet).add(-0.3f, 0f, -0.3f), Vector3f(feet).add(0.3f, 1.8f, 0.3f))
        val viewer = AiPerception.Viewer(eye, yaw, profile)
        val chest = Vector3f(feet).add(0f, 1.26f, 0f)
        val head = Vector3f(feet).add(0f, 1.66f, 0f)
        val seen = AiPerception.sight(world, viewer, target, chest, head) != AiPerception.Sight.HIDDEN
        world.boxes.removeIf { it.go === target }
        return seen
    }

    @Test
    fun Sight_Range() {
        assertTrue(sees(Vector3f(0f, 0f, 19f)))
        assertFalse(sees(Vector3f(0f, 0f, 21f)), "beyond the sight range")
        assertTrue(sees(Vector3f(0f, 0f, 21f), profile = tuning.copy(sightRange = 25f)))
    }

    @Test
    fun Sight_Cone_RoundTheVerticalAxis() {
        assertTrue(sees(Vector3f(4f, 0f, 5f)), "39° off, inside a 90° cone")
        assertFalse(sees(Vector3f(6f, 0f, 5f)), "50° off")
        assertFalse(sees(Vector3f(0f, 0f, -5f)), "behind")
        assertTrue(sees(Vector3f(0f, 0f, -5f), yaw = Math.PI.toFloat()), "turned round")
        assertTrue(sees(Vector3f(0f, 6f, 6f)), "high above, ahead: the cone is measured across the floor")
        assertTrue(sees(Vector3f(10f, 0f, 0f), profile = tuning.copy(fieldOfView = 200f)), "a wide cone sees sideways")
    }

    @Test
    fun Sight_Occluded_ByAWall_ButSeenOverALowOne() {
        val wall = world.box(GameObject("Wall"), Vector3f(-2f, 0f, 4f), Vector3f(2f, 3f, 4.5f))
        assertFalse(sees(Vector3f(0f, 0f, 8f)), "a 3 m wall hides it")
        world.boxes.remove(wall)
        world.box(GameObject("Crate"), Vector3f(-2f, 0f, 4f), Vector3f(2f, 1.5f, 4.5f))
        assertTrue(sees(Vector3f(0f, 0f, 8f)), "a crate hides the chest, not the head")
        world.boxes.clear()
        world.box(GameObject("Cover"), Vector3f(-2f, 0f, 4f), Vector3f(2f, 1.75f, 4.5f))
        assertFalse(sees(Vector3f(0f, 0f, 8f)), "higher cover hides both")
    }

    @Test
    fun Sight_AChildOfTheTarget_DoesNotHideIt() {
        val gun = GameObject("Gun").also { target.addChild(it) }
        world.box(gun, Vector3f(-0.5f, 0f, 6.5f), Vector3f(0.5f, 3f, 6.6f))
        assertTrue(sees(Vector3f(0f, 0f, 7f)))
    }

    @Test
    fun Hearing_LoudnessTimesHearingRange() {
        val listener = Vector3f()
        assertTrue(AiPerception.hears(listener, Vector3f(29f, 0f, 0f), 30f, AiProfile()))
        assertFalse(AiPerception.hears(listener, Vector3f(31f, 0f, 0f), 30f, AiProfile()))
        assertTrue(AiPerception.hears(listener, Vector3f(9f, 0f, 0f), 6f, AiProfile(hearingRange = 2f)), "keen ears")
        assertFalse(AiPerception.hears(listener, Vector3f(4f, 0f, 0f), 6f, AiProfile(hearingRange = 0.5f)), "dull ears")
        assertFalse(AiPerception.hears(listener, Vector3f(1f, 0f, 0f), 30f, AiProfile(hearing = false)), "deaf")
    }

    @Test
    fun Angles_HeadingAndPitch() {
        assertEquals(0f, AiPerception.headingTo(Vector3f(), Vector3f(0f, 0f, 3f)), 1e-5f)
        assertEquals(Math.PI.toFloat() / 2f, AiPerception.headingTo(Vector3f(), Vector3f(3f, 0f, 0f)), 1e-5f)
        assertEquals(45f, AiPerception.pitchTo(Vector3f(0f, 2f, 0f), Vector3f(0f, 0f, 2f)), 1e-3f, "down is positive")
        assertEquals(-45f, AiPerception.pitchTo(Vector3f(), Vector3f(2f, 2f, 0f)), 1e-3f)
        assertEquals(-0.2f, AiPerception.angleBetween(3.1f, 2.9f), 1e-4f)
        assertEquals(0.1f, AiPerception.angleBetween(3.1f, -3.0831853f), 1e-3f, "across ±π")
    }
}

package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.PatrolMode
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.gameplay.navigation.NavBaker
import com.pafoid.skate.engine.gameplay.navigation.dist2d
import com.pafoid.skate.engine.gameplay.navigation.settings
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** The AI's pure helpers: profile overrides, patrol order, where to flee, and factions. */
class AiHelpersTest {

    @Test
    fun Tuning_TheComponentsChangedValuesOverrideTheProfile() {
        val profile = AiProfile(sightRange = 40f, aimError = 8f, strafe = true, patrolMode = PatrolMode.RANDOM, patrolRoute = "Route A")
        val own = AiProfile(aimError = 1f, patrolRoute = "Route B")
        val tuning = AiTuning.resolve(profile, own)
        assertEquals(40f, tuning.sightRange, "left at its default: the profile's")
        assertEquals(1f, tuning.aimError, "changed on the component: its own")
        assertEquals("Route B", tuning.patrolRoute)
        assertTrue(tuning.strafe)
        assertEquals(PatrolMode.RANDOM, tuning.patrolMode)
        assertEquals(own, AiTuning.resolve(null, own), "no profile: its own")
    }

    @Test
    fun Patrol_LoopPingPongRandom() {
        val random = Random(1)
        assertEquals(1 to 1, AiPatrol.next(PatrolMode.LOOP, 3, 0, 1, random))
        assertEquals(0 to 1, AiPatrol.next(PatrolMode.LOOP, 3, 2, 1, random))
        var at = 0
        var dir = 1
        val visits = (1..6).map { AiPatrol.next(PatrolMode.PING_PONG, 3, at, dir, random).also { (i, d) -> at = i; dir = d }.first }
        assertEquals(listOf(1, 2, 1, 0, 1, 2), visits)
        repeat(20) {
            val (next, _) = AiPatrol.next(PatrolMode.RANDOM, 4, 2, 1, random)
            assertNotEquals(2, next)
            assertTrue(next in 0..3)
        }
        assertEquals(0 to 1, AiPatrol.next(PatrolMode.PING_PONG, 1, 0, 1, random), "one point")
    }

    @Test
    fun Flee_TheWalkablePointFarthestFromTheThreat_WithinTheRadius() {
        val world = FakeNavWorld().apply { floor(20f) }
        val grid = NavBaker.bake(settings(20f), world, world.isStatic, 0L)
        val position = Vector3f(0f, 0f, 0f)
        val threat = Vector3f(-5f, 0f, 0f)
        val to = AiFlee.point(grid, position, threat, 15f)
        assertTrue(to.x > 13f, "runs away from the threat: $to")
        assertTrue(dist2d(to, position) <= 15.5f)
        assertTrue(grid.isWalkable(to))

        val walled = FakeNavWorld().apply { floor(20f); box(4f, 0f, -20f, 5f, 3f, 20f) }
        val cornered = AiFlee.point(NavBaker.bake(settings(20f), walled, walled.isStatic, 0L), position, threat, 15f)
        assertTrue(cornered.x < 4f, "never through a wall's cells: $cornered")
        assertTrue(dist2d(cornered, threat) > dist2d(position, threat))
    }

    @Test
    fun Factions_AnAisOwn_PlayersArePlayer_PropsTakeNoSide() {
        val guard = GameObject("Guard").addComponent(AiComponent(faction = "bandits"))
        val other = GameObject("Other").addComponent(AiComponent(faction = "bandits"))
        val robot = GameObject("Robot").addComponent(AiComponent(faction = "robots"))
        val player = GameObject("Player").addComponent(PlayerController())
        val crate = GameObject("Crate")
        assertEquals(Factions.PLAYER, Factions.of(player))
        assertTrue(Factions.allied(guard, other))
        assertTrue(Factions.hostile(guard, player))
        assertTrue(Factions.hostile(guard, robot))
        assertFalse(Factions.hostile(guard, crate), "a prop is no target")
        assertFalse(Factions.allied(crate, GameObject("Box")), "no side is no alliance")
        val aiWithController = GameObject("Enemy").addComponent(PlayerController()).addComponent(AiComponent())
        assertEquals("enemy", Factions.of(aiWithController), "an AI's own faction wins over its controller")
    }
}

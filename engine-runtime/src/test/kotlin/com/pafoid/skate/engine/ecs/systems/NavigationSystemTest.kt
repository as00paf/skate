package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.gameplay.navigation.NavPathStatus
import com.pafoid.skate.engine.gameplay.navigation.NavSources
import com.pafoid.skate.engine.gameplay.navigation.settings
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NavigationSystemTest {

    private val dt = 1f / 60f
    private val world = FakeNavWorld().apply {
        floor(6f)
        box(-0.25f, 0f, -6f, 0.25f, 2f, 3f)
    }
    private val scene = Scene("nav")
    private val navObject = GameObject("Navigation").addComponent(Transform())
        .addComponent(NavigationComponent(size = Vector3f(12f, 6f, 12f), maxExpansionsPerFrame = 40))
    private val nav get() = navObject.requireComponent<NavigationComponent>()
    private val system = NavigationSystem { world }

    init {
        scene.addChild(navObject)
        system.init(scene)
    }

    private fun play() {
        scene.isRunning = true
        system.update(dt)
    }

    private fun stop() {
        scene.isRunning = false
        system.update(dt)
    }

    @Test
    fun Play_BakesTheMissingGrid_OnlyOnce() {
        system.update(dt)
        assertEquals(null, nav.grid, "no bake in edit mode")
        play()
        val grid = nav.grid.orFail()
        assertTrue(nav.bakedCells > 0)
        assertEquals(grid.walkableCount, nav.bakedCells)
        repeat(3) { system.update(dt) }
        assertSame(grid, nav.grid)
    }

    @Test
    fun ANewPlay_KeepsAFreshGrid_AndRebakesAStaleOne() {
        play()
        val first = nav.grid
        stop()
        play()
        assertSame(first, nav.grid, "nothing changed")
        stop()
        nav.agentRadius = 0.6f
        play()
        assertNotSame(first, nav.grid, "the settings changed")
        assertTrue(nav.grid.orFail().walkableCount < first.orFail().walkableCount)
    }

    @Test
    fun PathRequests_ShareTheFrameBudget_AndAllFinish() {
        play()
        val requests = listOf(
            system.requestPath(Vector3f(-3f, 0f, 0f), Vector3f(3f, 0f, 0f)),
            system.requestPath(Vector3f(-3f, 0f, -4f), Vector3f(3f, 0f, -4f)),
            system.requestPath(Vector3f(-4f, 0f, 2f), Vector3f(4f, 0f, 2f)),
        )
        fun spent() = requests.sumOf { it.query.orFail().expansions }
        var frames = 0
        while (requests.any { !it.done } && frames < 500) {
            val before = spent()
            system.update(dt)
            assertTrue(spent() - before <= 40, "at most the budget per frame")
            frames++
        }
        assertTrue(frames > 3, "spread over frames: $frames")
        assertTrue(requests.all { it.done && it.path.status == NavPathStatus.COMPLETE })
        assertTrue(requests[0].path.points.any { it.z > 3f }, "round the wall")
    }

    @Test
    fun WithoutAGrid_ARequestIsDoneAtOnce_WithNoPath() {
        val request = system.requestPath(Vector3f(), Vector3f(1f, 0f, 0f))
        assertTrue(request.done)
        assertEquals(NavPathStatus.FAILED, request.path.status)
    }

    @Test
    fun Sources_OnlyStaticCollidersCount_AndMovingOneChangesTheHash() {
        val wall = GameObject("Wall").addComponent(Transform()).addComponent(BoxCollider3D(Vector3f(1f)))
        val crate = GameObject("Crate").addComponent(Transform()).addComponent(BoxCollider3D(Vector3f(1f)))
            .addComponent(RigidBody3D(5f))
        val walker = GameObject("Walker").addComponent(Transform()).addComponent(CharacterBody3D())
        val child = GameObject("Ledge").addComponent(Transform()).addComponent(BoxCollider3D(Vector3f(1f)))
        val pier = GameObject("Pier").addComponent(Transform()).addComponent(RigidBody3D(0f).also { it.bodyType = BodyType.Static })
        pier.addChild(child)
        assertTrue(NavSources.isStatic(wall), "a collider with no body")
        assertFalse(NavSources.isStatic(crate), "a dynamic body")
        assertFalse(NavSources.isStatic(walker), "a character")
        assertFalse(NavSources.isStatic(GameObject("Ragdoll").addComponent(RagdollComponent())), "a ragdoll")
        assertTrue(NavSources.isStatic(child), "a collider of a static body")
        assertFalse(NavSources.isStatic(null))

        listOf(wall, crate).forEach { scene.addChild(it) }
        val s = settings(6f)
        val before = NavSources.hash(scene, s)
        crate.requireComponent<Transform>().worldMatrix.translation(3f, 0f, 0f)
        assertEquals(before, NavSources.hash(scene, s), "a moving crate does not make the bake stale")
        wall.requireComponent<Transform>().worldMatrix.translation(3f, 0f, 0f)
        assertNotEquals(before, NavSources.hash(scene, s))
    }
}

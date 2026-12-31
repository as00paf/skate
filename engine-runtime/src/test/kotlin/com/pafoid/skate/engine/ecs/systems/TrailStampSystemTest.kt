package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.events.Teleported
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrailStampSystemTest {

    private val dt = 1f / 60f

    /** A flat 16 m terrain centred at the origin, painted [layer] with [surface]. */
    private val terrainObject = GameObject("Terrain").apply {
        addComponent(Transform(Vector3f()))
        addComponent(TerrainComponent(sizeMetres = 16f, sampleSpacing = 0.5f, chunkQuads = 8).apply {
            recipe = TerrainPreset.FLAT.recipe()
            biomes.clear()
            biomes += Biome("sand", layerRules = listOf(LayerRule(layer = 0)))
            layers[0] = layers[0].copy(surface = "sand")
            runtime.ensureBuilt(key(1L), parallel = false)
        })
    }
    private val trails get() = terrainObject.requireComponent<TerrainComponent>().runtime.trails

    /** The terrain's ground at y = 0 over |x|, |z| < 8; a [ramp] box over it from x = 2 to 4, 0.5 m up. */
    private val ramp = GameObject("Ramp")
    private val hull = RigidBody3D()
    private val queries = object : ScenePhysicsQueries {
        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
            val under = hull.gameObject.takeIf { excludeBody !== hull }
            if (under != null && HULL_BOTTOM in to.y..from.y) {
                return PhysicsHit(under, Vector3f(from.x, HULL_BOTTOM, from.z), Vector3f(0f, 1f, 0f), 0f)
            }
            if (from.x in 2f..4f && from.y >= 0.5f && to.y <= 0.5f) return PhysicsHit(ramp, Vector3f(from.x, 0.5f, from.z), Vector3f(0f, 1f, 0f), 0f)
            if (from.y < 0f || to.y > 0f || kotlin.math.abs(from.x) >= 8f || kotlin.math.abs(from.z) >= 8f) return null
            return PhysicsHit(terrainObject, Vector3f(from.x, 0f, from.z), Vector3f(0f, 1f, 0f), from.y / (from.y - to.y))
        }
        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) = listOfNotNull(raycast(from, to, layerMask, excludeBody))
        override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? = null
        override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?) = emptyList<GameObject>()
    }
    private val surfaces = SurfaceQueries()
    private val events = EventSystem()
    private val system = TrailStampSystem(queries, surfaces, events)
    private val scene = Scene()
    private val manager = SystemManager().apply { addSystem(system); start() }

    private fun mover(name: String, writer: TrailWriterComponent, at: Vector3f) = GameObject(name).apply {
        addComponent(Transform(Vector3f(at)).also { it.worldMatrix.translation(at) })
        addComponent(writer)
    }

    private fun GameObject.moveTo(x: Float, y: Float, z: Float) {
        requireComponent<Transform>().apply { translation.set(x, y, z); worldMatrix.translation(x, y, z) }
    }

    private fun start(vararg objects: GameObject) {
        scene.addChild(terrainObject)
        objects.forEach { scene.addChild(it) }
        manager.loadScene(scene)
        scene.isRunning = true
        surfaces.refresh(listOf(terrainObject), null, 0f)
    }

    private fun depth(x: Float, z: Float) = trails.depthAt(x, z)

    @Test
    fun `a board rolling across sand leaves wheel lines, pressed at each fixed step`() {
        val board = mover("Board", TrailWriterComponent(wheels = true, wheelHeight = -0.05f), Vector3f(-1f, 0.05f, -4f))
        start(board)
        var steps = 0
        for (i in 0..60) {
            board.moveTo(-1f, 0.05f, -4f + i * 0.1f)
            manager.update(dt)
            steps++
            val c = board.requireComponent<TrailWriterComponent>()
            assertTrue(c.pending.isEmpty(), "nothing waits past the fixed step")
        }
        assertTrue(depth(-1.08f, -1f) > 0f, "left wheel line: ${depth(-1.08f, -1f)}")
        assertTrue(depth(-0.92f, 0f) > 0f, "right wheel line")
        assertEquals(0f, depth(-1f, 0f), "nothing between the wheels")
        assertEquals(0f, depth(3f, 0f), "nothing off the path")
    }

    private fun wheel() = TrailWriterComponent(wheels = true, wheelHalfTrack = 0f, wheelHalfBase = 0f)

    /** Rides to z = -3 at x = -1, runs [putElsewhere], which moves it 2 m on, then rides on from there. */
    private fun rideWithBreak(sled: GameObject, putElsewhere: () -> Unit) {
        start(sled)
        for (i in 0..10) {
            sled.moveTo(-1f, 0f, -4f + i * 0.1f)
            manager.update(dt)
        }
        putElsewhere()
        for (i in 0..10) {
            sled.moveTo(-1f, 0f, -1f + i * 0.1f)
            manager.update(dt)
        }
        assertTrue(depth(-1f, -3.5f) > 0f, "the line before")
        assertTrue(depth(-1f, -0.5f) > 0f, "the line after")
    }

    @Test
    fun `switching a writer off ends its line, however short`() {
        val sled = mover("Sled", wheel(), Vector3f(-1f, 0f, -4f))
        rideWithBreak(sled) {
            sled.isEnabled = false
            repeat(3) { manager.update(dt) }
            sled.isEnabled = true
        }
        assertEquals(0f, depth(-1f, -2f), "nothing between")
    }

    @Test
    fun `switched off and on again between two fixed steps, its line ends too`() {
        val sled = mover("Sled", wheel(), Vector3f(-1f, 0f, -4f))
        rideWithBreak(sled) {
            sled.isEnabled = false
            sled.isEnabled = true
        }
        assertEquals(0f, depth(-1f, -2f), "nothing between")
    }

    @Test
    fun `switching off only the component ends the line`() {
        val sled = mover("Sled", wheel(), Vector3f(-1f, 0f, -4f))
        rideWithBreak(sled) {
            sled.requireComponent<TrailWriterComponent>().enabled = false
            manager.update(dt)
            sled.requireComponent<TrailWriterComponent>().enabled = true
        }
        assertEquals(0f, depth(-1f, -2f), "nothing between")
    }

    @Test
    fun `a teleport ends the lines of the writers under the object`() {
        val sled = GameObject("Sled").addComponent(Transform(Vector3f(-1f, 0f, -4f)))
        sled.addChild(mover("Groove", wheel(), Vector3f()))
        rideWithBreak(sled) {
            sled.moveTo(-1f, 0f, -1f)
            events.publish(Teleported(sled))
        }
        assertEquals(0f, depth(-1f, -2f), "nothing between")
    }

    @Test
    fun `an object that a teleport moves every step, as an online player, leaves a line`() {
        val sled = mover("Sled", wheel(), Vector3f(-1f, 0f, -4f))
        start(sled)
        for (i in 0..20) {
            sled.moveTo(-1f, 0f, -4f + i * 0.2f)
            events.publish(Teleported(sled))
            manager.update(dt)
        }
        for (z in listOf(-3f, -2f, -1f)) assertTrue(depth(-1f, z) > 0f, "at $z")
    }

    @Test
    fun `a wheel under the ground leaves its line below the body that carries it`() {
        val sled = GameObject("Sled").addComponent(Transform(Vector3f(-1f, 0f, -4f))).addComponent(hull)
        sled.addChild(mover("Groove", wheel(), Vector3f(0f, -0.08f, 0f)))
        start(sled)
        for (i in 0..10) {
            sled.moveTo(-1f, 0f, -4f + i * 0.1f)
            manager.update(dt)
        }
        assertTrue(depth(-1f, -3.5f) > 0f)
    }

    @Test
    fun `nothing is pressed until the fixed step runs`() {
        val walker = mover("Walker", TrailWriterComponent(feet = true), Vector3f(0f, 0f, 0f))
        start(walker)
        manager.fixedTimeStep = 1f
        events.publish(AnimationEvent(walker, "footstep_l", "walk"))
        assertEquals(1, walker.requireComponent<TrailWriterComponent>().pending.size, "queued")
        manager.update(0.5f)
        assertEquals(0f, depth(0.11f, 0f), "not before the step")
        manager.update(0.5f)
        assertTrue(depth(0.11f, 0f) > 0f, "pressed at the step: the left foot (+X facing +Z)")
    }

    @Test
    fun `footstep markers print feet, not while mounted and not on a ramp over the sand`() {
        val walker = mover("Walker", TrailWriterComponent(feet = true), Vector3f(-3f, 0f, 2f))
        start(walker)
        events.publish(AnimationEvent(walker, "footstep_r", "walk"))
        events.publish(AnimationEvent(walker, "jump", "walk"))
        manager.update(dt)
        assertTrue(depth(-3.11f, 2f) > 0f, "the right foot")

        walker.moveTo(3f, 0.5f, 2f)
        events.publish(AnimationEvent(walker, "footstep_l", "walk"))
        manager.update(dt)
        assertEquals(0f, depth(3.11f, 2f), "the ramp shields the sand below")

        walker.moveTo(-5f, 0f, -5f)
        walker.addComponent(MountRiderComponent(startMounted = true))
        events.publish(AnimationEvent(walker, "footstep_l", "walk"))
        manager.update(dt)
        assertEquals(0f, depth(-4.89f, -5f), "riding: the feet are on the board")
    }

    @Test
    fun `a bail crater queued by the game is pressed at the next fixed step, and nothing runs while editing`() {
        val skater = mover("Skater", TrailWriterComponent(), Vector3f(0f, 0f, -6f))
        start(skater)
        com.pafoid.skate.engine.gameplay.trails.TrailWriters.crater(
            skater.requireComponent<TrailWriterComponent>(), Vector3f(0f, 0f, -6f), Vector3f(0f, 0f, 1f), 8f,
        )
        scene.isRunning = false
        manager.update(dt)
        assertEquals(0f, depth(0f, -5.5f), "edit mode: no stamps")
        scene.isRunning = true
        manager.update(dt)
        assertTrue(depth(0f, -5.5f) > depth(0f, -4f), "a crater along the fall")
        assertTrue(depth(0f, -5.5f) > 0.02f, "deep: most of sand's 4 cm")
    }

    private companion object {
        /** Where a ray from above meets the sled's own body. */
        const val HULL_BOTTOM = 0.02f
    }
}

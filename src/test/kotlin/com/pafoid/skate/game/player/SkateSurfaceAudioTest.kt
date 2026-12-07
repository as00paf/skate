package com.pafoid.skate.game.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.events.SurfaceContact
import com.pafoid.skate.engine.events.SurfaceLanded
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

/** GPL-52: the board publishes AUD-19's surface events with the surface under it. */
class SkateSurfaceAudioTest {

    private fun mesh(name: String, surface: String) = GameObject(name)
        .addComponent(Transform())
        .addComponent(RenderComponent(material = Material().apply { this.surface = surface }))

    private fun hitOn(go: GameObject?, point: Vector3f = Vector3f(1f, 0f, 2f)) = PhysicsHit(go, point, Vector3f(0f, 1f, 0f), 0.5f)

    // --- BoardSurfaceEvents (pure) ----------------------------------------------------------------------------------

    @Test
    fun `contact splits the speed along and across the board and names the mesh's surface`() {
        val board = GameObject("Skateboard")
        // Yaw 90 degrees: the nose (+Z) points along +X.
        val heading = Quaternionf().rotateY((PI / 2).toFloat())

        val e = BoardSurfaceEvents.contact(board, hitOn(mesh("Ramp", "plywood")), Vector3f(), Vector3f(3f, -1f, -0.5f), heading, rolling = true)

        assertSame(board, e.body)
        assertEquals(Vector3f(1f, 0f, 2f), e.point)
        assertEquals(3f, e.rollSpeed, 1e-5f)
        assertEquals(0.5f, e.slideSpeed, 1e-5f)
        assertTrue(e.grounded)
        assertEquals("plywood", e.surface)
    }

    @Test
    fun `terrain and empty hits leave the surface to the audio system's blend`() {
        val terrain = GameObject("Terrain").addComponent(Transform()).addComponent(TerrainComponent())

        assertNull(BoardSurfaceEvents.surfaceOf(hitOn(terrain)))
        assertNull(BoardSurfaceEvents.surfaceOf(hitOn(null)))
        assertNull(BoardSurfaceEvents.surfaceOf(null))
        assertEquals("concrete", BoardSurfaceEvents.surfaceOf(hitOn(GameObject("Bare").addComponent(Transform()))), "a mesh without a material is concrete")
    }

    @Test
    fun `no ground or no rolling state means no contact`() {
        val board = GameObject("Skateboard")
        val noHit = BoardSurfaceEvents.contact(board, null, Vector3f(4f, 1f, 0f), Vector3f(0f, 0f, 5f), Quaternionf(), rolling = true)
        assertFalse(noHit.grounded)
        assertEquals(0f, noHit.rollSpeed)
        assertEquals(Vector3f(4f, 1f, 0f), noHit.point)

        assertFalse(BoardSurfaceEvents.rolling(SkateState.AIR, grounded = true))
        assertFalse(BoardSurfaceEvents.rolling(SkateState.GRIND, grounded = true))
        assertFalse(BoardSurfaceEvents.rolling(SkateState.RIDE, grounded = false))
        assertTrue(BoardSurfaceEvents.rolling(SkateState.MANUAL, grounded = true))
    }

    @Test
    fun `landed carries the impact speed and the surface landed on`() {
        val board = GameObject("Skateboard")
        val e = BoardSurfaceEvents.landed(board, hitOn(mesh("Rail", "metal")), Vector3f(), 4.5f)

        assertSame(board, e.body)
        assertEquals(4.5f, e.speed)
        assertEquals("metal", e.surface)
        assertEquals(Vector3f(1f, 0f, 2f), e.point)
    }

    // --- SkateSurfaceAudioSystem ------------------------------------------------------------------------------------

    private class Rig {
        val events = EventSystem()
        val published = ArrayList<Event>()
        val scene = Scene("S").apply { isRunning = true }
        val board = GameObject("Skateboard").addComponent(Transform())
        val skater = GameObject("Skater").addComponent(Transform()).addComponent(RigidBody3D(80f)).withSkateComponents()
        var under: GameObject? = null
        val queries = object : GroundQueries {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
                under?.let { PhysicsHit(it, Vector3f(from.x, 0f, from.z), Vector3f(0f, 1f, 0f), 0.5f) }
            override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) = null
        }
        val system = SkateSurfaceAudioSystem(queries, events)

        init {
            events.subscribe<SurfaceContact> { published += it }
            events.subscribe<SurfaceLanded> { published += it }
            scene.addChild(board)
            scene.addChild(skater)
            skater.skater.rider.mountTargetName = "Skateboard"
            skater.skater.rider.mounted = true
            system.init(scene)
        }

        fun step(state: SkateState, grounded: Boolean = true): List<Event> {
            published.clear()
            skater.skater.skate.state = state
            skater.skater.skate.grounded = grounded
            system.fixedUpdate(1f / 60f)
            return published.toList()
        }
    }

    @Test
    fun `riding publishes the board's contact on the surface under it every step`() {
        val r = Rig()
        r.under = mesh("QuarterPipe", "plywood")

        repeat(3) {
            val contact = r.step(SkateState.RIDE).single() as SurfaceContact
            assertSame(r.board, contact.body)
            assertTrue(contact.grounded)
            assertEquals("plywood", contact.surface)
        }
        r.under = mesh("Floor", "asphalt")
        assertEquals("asphalt", (r.step(SkateState.PUSH).single() as SurfaceContact).surface)
    }

    @Test
    fun `leaving the air publishes a landing with the fall speed and the surface landed on`() {
        val r = Rig()
        r.under = mesh("Floor", "asphalt")
        r.step(SkateState.RIDE)

        val inAir = r.step(SkateState.AIR, grounded = false)
        assertFalse((inAir.single() as SurfaceContact).grounded, "the roll fades in the air")

        r.under = mesh("Bank", "park_concrete")
        r.skater.skater.skate.landingImpact = 3.2f
        val touchdown = r.step(SkateState.RIDE)
        val landed = touchdown.filterIsInstance<SurfaceLanded>().single()
        assertSame(r.board, landed.body)
        assertEquals(3.2f, landed.speed)
        assertEquals("park_concrete", landed.surface)
        assertTrue(touchdown.filterIsInstance<SurfaceContact>().single().grounded)

        assertTrue(r.step(SkateState.RIDE).none { it is SurfaceLanded }, "one landing per touchdown")
    }

    @Test
    fun `getting off the board fades the roll once, then nothing on foot`() {
        val r = Rig()
        r.under = mesh("Floor", "asphalt")
        r.step(SkateState.RIDE)

        r.skater.skater.rider.mounted = false
        val off = r.step(SkateState.IDLE).single() as SurfaceContact
        assertSame(r.board, off.body)
        assertFalse(off.grounded)

        assertTrue(r.step(SkateState.IDLE).isEmpty())
    }
}

package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** GPL-53 (ANI-33 slice i4): the traversal sensor over a fake physics world of axis-aligned boxes. */
class TraversalSensorTest {

    /** Static boxes answering rays and box overlaps (what IkProbes' ground and ledge probes use). */
    private class FakeWorld : ScenePhysicsQueries {
        class Box(val go: GameObject, val min: Vector3f, val max: Vector3f)

        val boxes = ArrayList<Box>()

        fun box(name: String, min: Vector3f, max: Vector3f) = GameObject(name).also { boxes += Box(it, min, max) }

        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
            val d = Vector3f(to).sub(from)
            return boxes.mapNotNull { slab(from, d, it) }.minByOrNull { it.fraction }
        }

        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
            listOfNotNull(raycast(from, to, layerMask, excludeBody))

        override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? = null

        override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> {
            val h = (shape as ColliderShape.Box).halfExtents
            val ext = Vector3f()
            for (axis in 0..2) {
                val v = Vector3f(if (axis == 0) h.x else 0f, if (axis == 1) h.y else 0f, if (axis == 2) h.z else 0f).rotate(rotation)
                ext.add(abs(v.x), abs(v.y), abs(v.z))
            }
            val min = Vector3f(position).sub(ext)
            val max = Vector3f(position).add(ext)
            return boxes.filter { b ->
                b.min.x < max.x && b.max.x > min.x && b.min.y < max.y && b.max.y > min.y && b.min.z < max.z && b.max.z > min.z
            }.map { it.go }
        }

        private fun slab(o: Vector3f, d: Vector3f, b: Box): PhysicsHit? {
            var tMin = 0f
            var tMax = 1f
            var axisHit = -1
            var sign = 0f
            for (axis in 0..2) {
                val oa = o.get(axis); val da = d.get(axis); val lo = b.min.get(axis); val hi = b.max.get(axis)
                if (abs(da) < 1e-9f) {
                    if (oa < lo || oa > hi) return null
                    continue
                }
                var t1 = (lo - oa) / da
                var t2 = (hi - oa) / da
                var s = -1f
                if (t1 > t2) { val t = t1; t1 = t2; t2 = t; s = 1f }
                if (t1 > tMin) { tMin = t1; axisHit = axis; sign = s }
                tMax = minOf(tMax, t2)
                if (tMin > tMax) return null
            }
            val normal = Vector3f()
            if (axisHit >= 0) normal.setComponent(axisHit, sign) else normal.set(d).negate().normalize()
            return PhysicsHit(b.go, Vector3f(o).fma(tMin, d), normal, tMin)
        }
    }

    private val world = FakeWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    private val sensor = TraversalSensor(IkProbes(world))
    private val origin = Vector3f()
    private val north = Vector3f(0f, 0f, 1f)

    /** A wide obstacle across the path, from [near] to [far] along +Z and [height] tall. */
    private fun obstacle(name: String, near: Float, far: Float, height: Float) =
        world.box(name, Vector3f(-2f, 0f, near), Vector3f(2f, height, far))

    private fun assertVec(expected: Vector3f, actual: Vector3f?, message: String = "") =
        assertTrue(actual != null && expected.distance(actual) < 1e-3f, "$message expected $expected, got $actual")

    // --- Height bands -----------------------------------------------------------------------------------------------

    @Test
    fun `flat ground ahead is nothing`() {
        assertEquals(TraversalResult.NOTHING, sensor.classify(origin, north))
        assertNull(sensor.sense(origin, north))
    }

    @Test
    fun `a rise inside the step band is a step on its tread`() {
        val kerb = obstacle("Kerb", 0.3f, 3f, 0.3f)
        val r = sensor.classify(origin, north)
        assertEquals(TraversalMove.STEP, r.move)
        assertEquals(0.3f, r.height, 1e-3f)
        assertVec(Vector3f(0f, 0.3f, 0.5f), r.edge, "the tread under the step probe")
        assertSame(kerb, r.gameObject)

        world.boxes.removeLast()
        obstacle("Lip", 0.3f, 3f, 0.05f)
        assertEquals(TraversalMove.NONE, sensor.classify(origin, north).move, "below stepMinHeight is flat ground")
    }

    @Test
    fun `a thin obstacle in the vault band is a vault with its depth and landing behind it`() {
        val box = obstacle("Box", 0.8f, 1.2f, 1f)
        val r = sensor.classify(origin, north)
        assertEquals(TraversalMove.VAULT, r.move)
        assertVec(Vector3f(0f, 1f, 0.8f), r.edge, "the near top edge")
        assertVec(Vector3f(0f, 0f, -1f), r.wallNormal)
        assertEquals(1f, r.height, 1e-3f)
        assertEquals(0.8f, r.distance, 1e-3f)
        assertEquals(0.4f, r.depth, 0.06f)
        assertTrue(r.landing!!.z > 1.2f && abs(r.landing!!.y) < 1e-3f, "lands on the floor behind the box: ${r.landing}")
        assertSame(box, r.gameObject)
    }

    @Test
    fun `an edge in the ledge band is a ledge to grab`() {
        obstacle("Wall", 0.4f, 3f, 1.8f)
        val r = sensor.classify(origin, north)
        assertEquals(TraversalMove.LEDGE, r.move)
        assertVec(Vector3f(0f, 1.8f, 0.4f), r.edge)
        assertEquals(0.4f, r.distance, 1e-3f)
        assertNull(r.landing)
    }

    @Test
    fun `a wall above every band is no move`() {
        obstacle("Tall Wall", 0.4f, 3f, 3f)
        val r = sensor.classify(origin, north)
        assertEquals(TraversalMove.NONE, r.move)
        assertNull(sensor.sense(origin, north))
    }

    // --- Out-of-band targets ----------------------------------------------------------------------------------------

    @Test
    fun `a vault too near or too far from the clip's contact is refused`() {
        obstacle("Near Box", 0.4f, 0.8f, 1f) // 0.4 m: under 0.8 - 30 %
        val near = sensor.classify(origin, north)
        assertEquals(TraversalMove.NONE, near.move)
        assertEquals(TraversalRefusal.DISTANCE, near.refusal)

        world.boxes.removeLast()
        obstacle("Ledge Far", 1.0f, 3f, 1.8f) // ledge contact 0.4 m ± 30 %
        assertEquals(TraversalRefusal.DISTANCE, sensor.classify(origin, north).refusal)
    }

    @Test
    fun `an obstacle approached too far off square is refused`() {
        sensor.bands = sensor.bands.copy(reach = 2f)
        obstacle("Box", 0.8f, 1.2f, 1f)
        val a = Math.toRadians(50.0)
        val r = sensor.classify(origin, Vector3f(sin(a).toFloat(), 0f, cos(a).toFloat()))
        assertEquals(TraversalMove.NONE, r.move)
        assertEquals(TraversalRefusal.YAW, r.refusal)

        val b = Math.toRadians(30.0)
        assertEquals(TraversalMove.VAULT, sensor.classify(origin, Vector3f(sin(b).toFloat(), 0f, cos(b).toFloat())).move, "30 degrees is inside the band")
    }

    @Test
    fun `a vault height platform too deep to clear is refused`() {
        obstacle("Platform", 0.8f, 5f, 1f)
        assertEquals(TraversalRefusal.DEPTH, sensor.classify(origin, north).refusal)
    }

    @Test
    fun `a vault with no ground behind it is refused`() {
        world.boxes.clear()
        world.box("Ground", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 1.2f))
        obstacle("Edge Wall", 0.8f, 1.2f, 1f)
        assertEquals(TraversalRefusal.NO_LANDING, sensor.classify(origin, north).refusal)
    }

    // --- Hold -------------------------------------------------------------------------------------------------------

    @Test
    fun `a short flicker keeps the last result, a longer loss clears it`() {
        val box = obstacle("Box", 0.8f, 1.2f, 1f)
        val found = sensor.sense(origin, north)!!
        assertEquals(TraversalMove.VAULT, found.move)

        world.boxes.removeIf { it.go === box }
        repeat(3) { assertSame(found, sensor.sense(origin, north), "held on missed frame ${it + 1}") }
        assertEquals(TraversalMove.NONE, sensor.lastReading.move)
        assertNull(sensor.sense(origin, north), "dropped after holdFrames")

        obstacle("Box", 0.8f, 1.2f, 1f)
        assertEquals(TraversalMove.VAULT, sensor.sense(origin, north)!!.move)
        sensor.reset()
        world.boxes.removeLast()
        assertNull(sensor.sense(origin, north), "reset forgets the held move")
    }

    @Test
    fun `a refused reading does not replace the held move`() {
        obstacle("Box", 0.8f, 1.2f, 1f)
        val found = sensor.sense(origin, north)!!
        val a = Math.toRadians(60.0)
        sensor.bands = sensor.bands.copy(reach = 2f)
        assertSame(found, sensor.sense(origin, Vector3f(sin(a).toFloat(), 0f, cos(a).toFloat())))
        assertEquals(TraversalRefusal.YAW, sensor.lastReading.refusal)
    }

    // --- Bands and debug --------------------------------------------------------------------------------------------

    @Test
    fun `bands must rise`() {
        assertThrows<IllegalArgumentException> { TraversalBands(stepMaxHeight = 1.5f, vaultMaxHeight = 1.2f) }
        assertThrows<IllegalArgumentException> { TraversalBands(vaultMaxHeight = 2.5f, ledgeMaxHeight = 2.2f) }
    }

    @Test
    fun `debug draw shows the move, its landing, and refusals in grey`() {
        obstacle("Box", 0.8f, 1.2f, 1f)
        val lines = ArrayList<Pair<Vector3f, Vector3f>>()
        TraversalDebugDraw.collect(sensor.classify(origin, north), origin) { _, to, color -> lines += to to color }
        assertTrue(lines.any { it.second == TraversalDebugDraw.VAULT })
        assertTrue(lines.any { it.second == TraversalDebugDraw.LANDING })

        lines.clear()
        TraversalDebugDraw.collect(TraversalResult.NOTHING, origin) { _, to, color -> lines += to to color }
        assertTrue(lines.isEmpty(), "nothing ahead draws nothing")
        val refused = TraversalResult.NOTHING.copy(refusal = TraversalRefusal.YAW)
        TraversalDebugDraw.collect(refused, origin) { _, to, color -> lines += to to color }
        assertTrue(lines.isNotEmpty() && lines.all { it.second == TraversalDebugDraw.REFUSED })
    }
}

package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** PHY-35 (ANI-28 §6 slice g): IK world probes over a fake physics world of boxes and planes. */
class IkProbesTest {

    /** A static scene of axis-aligned boxes and infinite planes answering rays, sphere sweeps and box overlaps. */
    private class FakeWorld : ScenePhysicsQueries {
        class Box(val go: GameObject, val min: Vector3f, val max: Vector3f)
        class Plane(val go: GameObject, val point: Vector3f, val normal: Vector3f)

        val boxes = ArrayList<Box>()
        val planes = ArrayList<Plane>()
        var raycasts = 0
        val sweptShapes = ArrayList<ColliderShape>()

        fun box(name: String, min: Vector3f, max: Vector3f) = GameObject(name).also { boxes += Box(it, min, max) }

        fun plane(name: String, point: Vector3f, normal: Vector3f) = GameObject(name).also { planes += Plane(it, point, Vector3f(normal).normalize()) }

        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
            raycasts++
            return cast(from, to, 0f)
        }

        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): List<PhysicsHit> =
            listOfNotNull(raycast(from, to, layerMask, excludeBody))

        /** Spheres only (zero-length capsules): a ray against the boxes grown by the radius. */
        override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
            sweptShapes += shape
            return cast(from, to, (shape as ColliderShape.Capsule).radius)
        }

        override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> {
            val h = (shape as ColliderShape.Box).halfExtents
            // World AABB of the rotated box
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

        private fun cast(from: Vector3f, to: Vector3f, grow: Float): PhysicsHit? {
            val d = Vector3f(to).sub(from)
            var best: PhysicsHit? = null
            for (b in boxes) {
                val hit = slab(from, d, Vector3f(b.min).sub(grow, grow, grow), Vector3f(b.max).add(grow, grow, grow), b.go) ?: continue
                if (best == null || hit.fraction < best.fraction) best = hit
            }
            for (p in planes) {
                val denom = d.dot(p.normal)
                if (denom >= 0f) continue
                val t = Vector3f(p.point).sub(from).dot(p.normal) / denom
                if (t < 0f || t > 1f) continue
                if (best == null || t < best.fraction) best = PhysicsHit(p.go, Vector3f(from).fma(t, d), Vector3f(p.normal), t)
            }
            return best
        }

        private fun slab(o: Vector3f, d: Vector3f, min: Vector3f, max: Vector3f, go: GameObject): PhysicsHit? {
            var tMin = 0f
            var tMax = 1f
            var axisHit = -1
            var sign = 0f
            for (axis in 0..2) {
                val oa = o.get(axis); val da = d.get(axis); val lo = min.get(axis); val hi = max.get(axis)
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
            return PhysicsHit(go, Vector3f(o).fma(tMin, d), normal, tMin)
        }
    }

    private val world = FakeWorld()
    private val probes = IkProbes(world)

    private fun assertVec(expected: Vector3f, actual: Vector3f, message: String = "") =
        assertTrue(expected.distance(actual) < 1e-3f, "$message expected $expected, got $actual")

    // Ground normal

    @Test
    fun groundNormal_OnFlatGround_GivesTheHitAndUp_AndHowFarBelowThePointItIs() {
        val floor = world.box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f))
        val hit = checkNotNull(probes.groundNormal(Vector3f(1f, 0.2f, 1f)))
        assertVec(Vector3f(1f, 0f, 1f), hit.point)
        assertVec(Vector3f(0f, 1f, 0f), hit.normal)
        assertEquals(0.2f, hit.depth, 1e-4f)
        assertSame(floor, hit.gameObject)

        assertEquals(-0.3f, probes.groundNormal(Vector3f(1f, -0.3f, 1f))!!.depth, 1e-4f, "a foot sunk in the ground")
    }

    @Test
    fun groundNormal_OnASlope_IsTheSlopesNormal_AndTooSteepOrNothingIsNull() {
        val a = Math.toRadians(30.0)
        val n = Vector3f(-sin(a).toFloat(), cos(a).toFloat(), 0f)
        world.plane("Ramp", Vector3f(), n)

        assertVec(n, probes.groundNormal(Vector3f(0f, 0.1f, 0f))!!.normal)
        assertNull(probes.groundNormal(Vector3f(0f, 0.1f, 0f), maxSlopeDegrees = 20f), "30 degrees is steeper than 20")
        assertNull(probes.groundNormal(Vector3f(0f, 5f, 0f)), "ground out of the ray's reach")
    }

    // Edge finder

    /** A 4 m wide wall, 1.2 m high, whose face is 0.95 m in front of the origin (+Z), on a floor. */
    private fun wall(height: Float = 1.2f): GameObject {
        world.box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f))
        return world.box("Wall", Vector3f(-2f, 0f, 0.95f), Vector3f(2f, height, 2f))
    }

    @Test
    fun findLedge_FindsTheWallTopEdge_ItsNormalsAndDirection() {
        val w = wall()
        val edge = checkNotNull(probes.findLedge(Vector3f(), Vector3f(0f, 0f, 1f)))
        assertVec(Vector3f(0f, 1.2f, 0.95f), edge.point, "edge")
        assertVec(Vector3f(0f, 0f, -1f), edge.wallNormal, "wall normal")
        assertVec(Vector3f(0f, 1f, 0f), edge.topNormal, "top normal")
        assertVec(Vector3f(-1f, 0f, 0f), edge.along, "along")
        assertEquals(1.2f, edge.height, 1e-3f)
        assertSame(w, edge.gameObject)
    }

    @Test
    fun findLedge_FollowsTheForwardDirection_AndIgnoresItsTilt() {
        wall()
        val edge = probes.findLedge(Vector3f(0.5f, 0f, 0f), Vector3f(0f, -0.5f, 1f))
        assertVec(Vector3f(0.5f, 1.2f, 0.95f), checkNotNull(edge).point)
        assertNull(probes.findLedge(Vector3f(), Vector3f(0f, 1f, 0f)), "straight up has no forward")
        assertNull(probes.findLedge(Vector3f(), Vector3f(0f, 0f, -1f)), "the wall is behind")
    }

    @Test
    fun findLedge_WithNothingInFront_StopsAtTheOverlap_WithoutARay() {
        world.box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f))
        assertNull(probes.findLedge(Vector3f(), Vector3f(0f, 0f, 1f)))
        assertEquals(0, world.raycasts)
    }

    @Test
    fun findLedge_IgnoresStepsBelowTheSearch_AndWallsTallerThanIt() {
        wall(height = 0.3f)
        assertNull(probes.findLedge(Vector3f(), Vector3f(0f, 0f, 1f)), "0.3 m is a step, under minHeight")
        world.boxes.clear()
        wall(height = 3f)
        assertNull(probes.findLedge(Vector3f(), Vector3f(0f, 0f, 1f)), "3 m is out of reach")
        assertNotNull(probes.findLedge(Vector3f(), Vector3f(0f, 0f, 1f), search = LedgeSearch(maxHeight = 3.5f)), "unless the search goes higher")
    }

    @Test
    fun findLedge_WithNoRoomForAHandAboveTheEdge_IsNull() {
        wall()
        world.box("Overhang", Vector3f(-2f, 1.3f, 1.05f), Vector3f(2f, 2.5f, 3f))
        assertNull(probes.findLedge(Vector3f(), Vector3f(0f, 0f, 1f)))
        assertNotNull(probes.findLedge(Vector3f(), Vector3f(0f, 0f, 1f), search = LedgeSearch(clearance = 0f)), "the check can be turned off")
    }

    // Hand plant

    @Test
    fun handPlant_OnAWall_IsTheContactPoint_WithThePalmOneRadiusOff() {
        val w = wall()
        val plant = checkNotNull(probes.handPlant(Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 2f), reach = 1f))
        assertVec(Vector3f(0f, 1f, 0.95f), plant.point, "contact")
        assertVec(Vector3f(0f, 1f, 0.95f - IkProbes.DEFAULT_HAND_RADIUS), plant.palm, "palm")
        assertVec(Vector3f(0f, 0f, -1f), plant.normal)
        assertEquals(0.95f - IkProbes.DEFAULT_HAND_RADIUS, plant.distance, 1e-3f)
        assertSame(w, plant.gameObject)
        assertEquals(IkProbes.sphere(IkProbes.DEFAULT_HAND_RADIUS), world.sweptShapes.single(), "a sphere sweep, not a ray")
    }

    @Test
    fun handPlant_OnTheGround_AndOutOfReach() {
        world.box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f))
        val plant = checkNotNull(probes.handPlant(Vector3f(0f, 1f, 0f), Vector3f(0f, -1f, 0f), reach = 2f, radius = 0.1f))
        assertVec(Vector3f(0f, 0f, 0f), plant.point)
        assertVec(Vector3f(0f, 0.1f, 0f), plant.palm)
        assertNull(probes.handPlant(Vector3f(0f, 1f, 0f), Vector3f(0f, -1f, 0f), reach = 0.5f), "the ground is 1 m away")
        assertNull(probes.handPlant(Vector3f(0f, 1f, 0f), Vector3f(), reach = 2f), "no direction")
    }

    // Hold

    @Test
    fun probeHold_KeepsTheLastGoodResult_ForItsFrames_ThenLetsGo() {
        val hold = ProbeHold<String>(frames = 2)
        assertEquals("a", hold.update("a"))
        assertEquals("a", hold.update(null))
        assertEquals("a", hold.update(null))
        assertNull(hold.update(null))
        assertEquals("b", hold.update("b"))
        hold.reset()
        assertNull(hold.update(null))
    }
}

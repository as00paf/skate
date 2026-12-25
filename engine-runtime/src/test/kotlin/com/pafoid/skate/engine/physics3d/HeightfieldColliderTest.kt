package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.testing.orFail
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.atan

class HeightfieldColliderTest {
    companion object {
        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE
    }

    private lateinit var physics: IPhysics3D
    private val dt = 1f / 60f

    private fun use(backend: PhysicsBackend) {
        physics = PhysicsBackends.create(backend)
    }

    @AfterEach
    fun tearDown() {
        if (::physics.isInitialized) physics.destroy()
    }

    private fun field(n: Int, spacing: Float, height: (Float, Float) -> Float) = ColliderShape.Heightfield(
        n, spacing, FloatArray(n * n) { i -> height((i % n) * spacing, (i / n) * spacing) },
    )

    /** One static terrain chunk with its corner sample at [corner]. */
    private fun terrain(shape: ColliderShape.Heightfield, corner: Vector3f): IRigidBodyHandle =
        physics.createRigidBody(shape, 0f).also { it.setLocation(corner) }

    private fun hitY(x: Float, z: Float): Float? =
        physics.raycast(Vector3f(x, 50f, z), Vector3f(x, -50f, z))?.point?.y

    @Test
    fun heightfield_RejectsWrongSampleCounts_AndComparesByContent() {
        assertThrows(IllegalArgumentException::class.java) { ColliderShape.Heightfield(3, 1f, FloatArray(8)) }
        assertThrows(IllegalArgumentException::class.java) { ColliderShape.Heightfield(1, 1f, FloatArray(1)) }
        assertThrows(IllegalArgumentException::class.java) { ColliderShape.Heightfield(2, 0f, FloatArray(4)) }
        assertThrows(IllegalArgumentException::class.java) { ColliderShape.Heightfield(2, 1f, floatArrayOf(0f, 0f, Float.NaN, 0f)) }

        val a = ColliderShape.Heightfield(2, 1f, floatArrayOf(0f, 1f, 2f, -3f))
        assertEquals(a, ColliderShape.Heightfield(2, 1f, floatArrayOf(0f, 1f, 2f, -3f)))
        assertEquals(a.hashCode(), ColliderShape.Heightfield(2, 1f, floatArrayOf(0f, 1f, 2f, -3f)).hashCode())
        assertNotEquals(a, ColliderShape.Heightfield(2, 1f, floatArrayOf(0f, 1f, 2f, 3f)))
        assertEquals(-3f, a.minY)
        assertEquals(2f, a.maxY)
        assertEquals(2f, a.height(0, 1))
    }

    @Test
    fun heightfieldWireframe_DrawsTheGridLinesWithoutDiagonals() {
        val edges = ShapeWireframe.heightfieldEdges(field(3, 2f) { x, z -> x + z })
        assertEquals(2 * 3 * 2 * 6, edges.size)
        assertEquals(listOf(0f, 0f, 0f, 2f, 2f, 0f), edges.take(6))
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun raycast_HitsTheSurfaceBetweenSamples_RelativeToTheCornerSample(backend: PhysicsBackend) {
        use(backend)
        val corner = Vector3f(10f, 2f, -5f)
        terrain(field(9, 2f) { x, z -> 0.25f * x + 0.1f * z }, corner)
        physics.step(dt)

        val hit = physics.raycast(Vector3f(15.3f, 50f, 2.1f), Vector3f(15.3f, -50f, 2.1f))
        assertNotNull(hit, "$backend: ray should hit the terrain")
        assertEquals(2f + 0.25f * 5.3f + 0.1f * 7.1f, hit.orFail().point.y, 0.02f, "$backend: height")
        val expected = Vector3f(-0.25f, 1f, -0.1f).normalize()
        assertTrue(hit.normal.angle(expected) < 0.02f, "$backend: normal ${hit.normal} vs $expected")

        assertNull(hitY(9f, 0f), "$backend: west of the terrain")
        assertNull(hitY(27f, 0f), "$backend: east of the terrain (size 16 m)")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun quads_SplitAlongTheSameDiagonal_OnEveryBackend(backend: PhysicsBackend) {
        use(backend)
        terrain(ColliderShape.Heightfield(3, 1f, FloatArray(9).also { it[1] = 1f }), Vector3f())
        physics.step(dt)

        assertEquals(0f, hitY(0.2f, 0.6f).orFail(), 0.01f, "$backend: flat triangle")
        assertEquals(0.6f, hitY(0.8f, 0.2f).orFail(), 0.01f, "$backend: raised triangle (x - z)")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun terrainChunk_With65SamplesPerSide_CollidesUpToItsFarEdge(backend: PhysicsBackend) {
        use(backend)
        terrain(field(65, 1f) { _, _ -> 3f }, Vector3f(-32f, 0f, -32f))
        physics.step(dt)

        assertEquals(3f, hitY(-31.5f, -31.5f).orFail(), 0.01f, "$backend: near corner")
        assertEquals(3f, hitY(31.5f, 31.5f).orFail(), 0.01f, "$backend: far corner (Jolt pads 65 to its block size)")
        assertNull(hitY(32.5f, 0f), "$backend: no collision in the padding")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun removedTerrain_NoLongerHit(backend: PhysicsBackend) {
        use(backend)
        val chunk = terrain(field(5, 1f) { _, _ -> 0f }, Vector3f())
        physics.step(dt)
        assertNotNull(hitY(2f, 2f))

        physics.removeRigidBody(chunk)
        physics.step(dt)
        assertNull(hitY(2f, 2f), "$backend: removed chunk")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun shapeCast_StopsACapsuleOnTheTerrain(backend: PhysicsBackend) {
        use(backend)
        terrain(field(9, 1f) { _, _ -> 2f }, Vector3f())
        physics.step(dt)

        val capsule = ColliderShape.Capsule(0.3f, 1f, 1)
        val hit = physics.shapeCast(capsule, Vector3f(4f, 10f, 4f), Vector3f(4f, -10f, 4f))
        assertNotNull(hit, "$backend: cast should hit the terrain")
        assertEquals(2f + 0.8f, hit.orFail().point.y, 0.06f, "$backend: capsule centre at impact")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun dynamicHeightfield_IsSimulatedAsStatic(backend: PhysicsBackend) {
        use(backend)
        val chunk = physics.createRigidBody(field(3, 1f) { _, _ -> 0f }, 50f)
        repeat(30) { physics.step(dt) }
        assertEquals(0f, chunk.getLocation(Vector3f()).y, 1e-4f, "$backend: terrain must not fall")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun characterCapsule_LandsAndRestsOnTheTerrain(backend: PhysicsBackend) {
        use(backend)
        terrain(field(17, 1f) { x, z -> if (x in 6f..10f && z in 6f..10f) 1f else 1f + 0.3f * ((x + z) % 3f) }, Vector3f())
        val character = physics.createRigidBody(ColliderShape.Capsule(0.3f, 1f, 1), 70f).apply {
            setLocation(Vector3f(8f, 4f, 8f))
            setAngularFactor(Vector3f())
        }

        repeat(120) { physics.step(dt) }

        val at = character.getLocation(Vector3f())
        assertEquals(1f + 0.8f, at.y, 0.05f, "$backend: capsule rests on the ground")
        assertTrue(character.linearVelocity.length() < 0.1f, "$backend: at rest, v=${character.linearVelocity}")
        assertNotNull(physics.raycast(Vector3f(at), Vector3f(at).sub(0f, 2f, 0f), excludeBody = null), "$backend: ground ray")
    }

    private fun slopedTerrain(slope: Float) =
        terrain(field(65, 1f) { x, _ -> slope * (x - 32f) }, Vector3f(-32f, 0f, -32f))

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun sphereBoxAndSweep_MeetASlopeAtItsSurface(backend: PhysicsBackend) {
        use(backend)
        val slope = 0.36f
        slopedTerrain(slope).friction = 1f
        val normal = Vector3f(-slope, 1f, 0f).normalize()
        val along = Quaternionf().rotationZ(atan(slope))
        val half = 0.25f
        fun drop(shape: ColliderShape, z: Float) = physics.createRigidBody(shape, 1f).apply {
            setLocation(Vector3f(normal).mul(half + 0.1f).add(0.4f, 0.4f * slope, z))
            setRotation(along)
            friction = 1f
            setDamping(0f, 1f)
        }
        val sphere = drop(ColliderShape.Capsule(half, 1e-3f, 1), 0.3f)
        val box = drop(ColliderShape.Box(Vector3f(half)), 3.3f)
        repeat(120) { physics.step(dt) }

        fun gap(body: IRigidBodyHandle) = body.getLocation(Vector3f()).dot(normal) - half
        assertEquals(0f, gap(sphere), 0.01f, "$backend: sphere")
        assertEquals(0f, gap(box), 0.01f, "$backend: box")
        val probe = ColliderShape.Capsule(half, 1e-3f, 1)
        val sweep = physics.shapeCast(probe, Vector3f(8f, 9f, 8.3f), Vector3f(8f, -1f, 8.3f)).orFail()
        assertEquals(half, sweep.point.dot(normal), 0.01f, "$backend: sweep")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun ballHittingTerrainAtAnAngle_KeepsItsBounce(backend: PhysicsBackend) {
        use(backend)
        slopedTerrain(0f).restitution = 0.9f
        val ball = physics.createRigidBody(ColliderShape.Capsule(0.25f, 1e-3f, 1), 1f).apply {
            setLocation(Vector3f(0.3f, 1f, 0.3f))
            restitution = 0.9f
            linearVelocity = Vector3f(5f, -4f, 0f)
        }
        val fastestUp = (1..60).maxOf {
            physics.step(dt)
            ball.linearVelocity.y
        }
        assertTrue(fastestUp > 3f, "$backend: bounced at $fastestUp m/s")
    }

    /** The counts before bodies rested on the surface: closer to it, more of them could have fallen through. */
    @Test
    fun fastSmallBalls_FallThroughBulletTerrainNoMoreThanWithTheGap() {
        use(PhysicsBackend.BULLET)
        slopedTerrain(0.36f)
        val balls = List(144) { i ->
            val x = -12f + (i % 12) * 2.13f
            physics.createRigidBody(ColliderShape.Capsule(0.05f, 1e-3f, 1), 1f).apply {
                setLocation(Vector3f(x, 0.36f * x + 1.05f + i * 0.0137f, -12f + (i / 12) * 2.17f))
                linearVelocity = Vector3f(0f, -5f, 0f)
            }
        }
        repeat(180) { physics.step(dt) }
        val lost = balls.count { ball -> ball.getLocation(Vector3f()).let { it.y < 0.36f * it.x - 0.05f } }
        assertTrue(lost <= 40, "$lost of 144 fell through")
    }

    /** Neighbouring chunks share edge samples, so a body crosses the seam without a bump. */
    @ParameterizedTest
    @MethodSource("backends")
    fun rollingAcrossAChunkSeam_HasNoBump(backend: PhysicsBackend) {
        use(backend)
        val slope = 0.2f
        val height = { worldX: Float -> -slope * worldX }
        terrain(field(5, 2f) { x, _ -> height(x) }, Vector3f(0f, 0f, 0f))
        terrain(field(5, 2f) { x, _ -> height(8f + x) }, Vector3f(8f, 0f, 0f))
        val radius = 0.25f
        val log = physics.createRigidBody(ColliderShape.Capsule(radius, 1f, 2), 1f).apply {
            setLocation(Vector3f(4f, height(4f) + radius + 0.02f, 4f))
            setRotation(Quaternionf())
        }

        val at = Vector3f()
        var maxUp = Float.NEGATIVE_INFINITY
        var lowest = Float.POSITIVE_INFINITY
        var steps = 0
        while (steps < 600 && log.getLocation(at).x < 11f) {
            physics.step(dt)
            steps++
            if (steps < 30) continue // settling after the drop
            log.getLocation(at)
            if (at.x in 6f..10f) maxUp = maxOf(maxUp, log.linearVelocity.y)
            lowest = minOf(lowest, at.y - height(at.x))
        }

        assertTrue(at.x >= 11f, "$backend: should roll past the seam at x=8, stopped at $at")
        assertTrue(maxUp < 0.05f, "$backend: upward kick of $maxUp m/s near the seam")
        assertTrue(lowest > radius - 0.05f, "$backend: sank into the terrain (clearance $lowest)")
    }
}

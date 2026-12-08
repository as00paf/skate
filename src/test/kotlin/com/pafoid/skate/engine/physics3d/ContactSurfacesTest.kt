package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** PHY-46 (REN-44 Q6): per-contact friction and rolling resistance on surface bodies, on every backend. */
class ContactSurfacesTest {
    companion object {
        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE

        private const val DT = 1f / 60f
        private const val BALL_RADIUS = 0.3f
    }

    private lateinit var physics: IPhysics3D
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() {
        worlds.forEach { it.destroy() }
    }

    /** A flat 64 m surface body centred on the origin whose surface at each point is [surfaceAt] (x, z). */
    private fun world(backend: PhysicsBackend, surfaceAt: (Float, Float) -> SurfaceType) {
        physics = PhysicsBackends.create(backend).also { worlds += it }
        physics.createRigidBody(ColliderShape.Heightfield(65, 1f, FloatArray(65 * 65)), 0f).apply {
            setLocation(Vector3f(-32f, 0f, -32f))
            friction = TERRAIN_FRICTION
            usesContactSurfaces = true
        }
        physics.contactSurfaces = ContactSurfaces { x, _, z, out ->
            val s = surfaceAt(x, z)
            out.friction = s.friction
            out.rollingResistance = s.rollingResistance
            true
        }
    }

    private fun body(shape: ColliderShape, at: Vector3f): IRigidBodyHandle =
        physics.createRigidBody(shape, 1f).apply {
            friction = 0.5f
            setLocation(at)
        }

    private fun box(x: Float) = body(ColliderShape.Box(Vector3f(0.5f)), Vector3f(x, 1f, 0f))

    private fun ball(x: Float) = body(ColliderShape.Capsule(BALL_RADIUS, 1e-3f, 1), Vector3f(x, BALL_RADIUS + 0.4f, 0f))

    private fun steps(seconds: Float) = repeat((seconds / DT).toInt()) { physics.step(DT) }

    /** How far [bodies] travel along +Z in [seconds] after landing and being pushed at [speed] (balls rolling). */
    private fun travel(bodies: List<IRigidBodyHandle>, speed: Float, seconds: Float, rolling: Boolean = false): List<Float> {
        steps(0.5f)
        val start = bodies.map { it.getLocation(Vector3f()).z }
        for (b in bodies) {
            b.linearVelocity = Vector3f(0f, 0f, speed)
            if (rolling) b.angularVelocity = Vector3f(speed / BALL_RADIUS, 0f, 0f)
        }
        steps(seconds)
        return bodies.mapIndexed { i, b -> b.getLocation(Vector3f()).z - start[i] }
    }

    private fun slide(backend: PhysicsBackend, surface: SurfaceType): Float {
        world(backend) { _, _ -> surface }
        return travel(listOf(box(0f)), speed = 5f, seconds = 3f).single()
    }

    private fun roll(backend: PhysicsBackend, surface: SurfaceType): Float {
        world(backend) { _, _ -> surface }
        return travel(listOf(ball(0f)), speed = 6f, seconds = 4f, rolling = true).single()
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aBox_SlidesFartherOnIceThanOnSand(backend: PhysicsBackend) {
        val ice = slide(backend, SurfaceTypes.ICE)
        val sand = slide(backend, SurfaceTypes.SAND)
        assertTrue(sand > 0.1f, "$backend: the box moved on sand ($sand m)")
        assertTrue(ice > 2f * sand, "$backend: ice $ice m vs sand $sand m")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aBall_StopsSoonerOnSand_ThanOnParkConcrete(backend: PhysicsBackend) {
        val concrete = roll(backend, SurfaceTypes.PARK_CONCRETE)
        val sand = roll(backend, SurfaceTypes.SAND)
        assertTrue(sand > 0.5f, "$backend: the ball rolled on sand ($sand m)")
        assertTrue(sand < 0.9f * concrete, "$backend: sand $sand m vs park concrete $concrete m")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun friction_FollowsTheSurfaceUnderEachContact_AtABorder(backend: PhysicsBackend) {
        // One body, two surfaces: ice where x >= 0, rock where x < 0
        world(backend) { x, _ -> if (x >= 0f) SurfaceTypes.ICE else SurfaceTypes.ROCK }
        val (onRock, onIce) = travel(listOf(box(-4f), box(4f)), speed = 5f, seconds = 3f)
        assertTrue(onIce > 2f * onRock, "$backend: ice side $onIce m vs rock side $onRock m")
    }

    /** Simple has no friction outside surface contacts, so only the backends with a friction model are checked. */
    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun withoutALookup_TheSurfaceBodyKeepsItsOwnFriction(backend: PhysicsBackend) {
        world(backend) { _, _ -> SurfaceTypes.ICE }
        physics.contactSurfaces = null
        val plain = travel(listOf(box(0f)), speed = 5f, seconds = 3f).single()
        val ice = slide(backend, SurfaceTypes.ICE)
        assertTrue(ice > 2f * plain, "$backend: ice $ice m vs the body's own friction $plain m")
    }
}

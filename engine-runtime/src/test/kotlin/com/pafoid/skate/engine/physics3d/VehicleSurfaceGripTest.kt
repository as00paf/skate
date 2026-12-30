package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs
import kotlin.math.hypot

/** The car preset on a mesh whose material names a surface, driven by `PhysicsSystem` as a game is. */
class VehicleSurfaceGripTest {

    private class Rig(
        backend: PhysicsBackend,
        surface: SurfaceType,
        surfaceGrip: Boolean = true,
        private val groundFriction: Float = 1f,
    ) : AutoCloseable {
        val vehicle = VehiclePresets.create(VehiclePreset.CAR).also { it.surfaceGrip = surfaceGrip }
        val body = RigidBody3D(VehiclePresets.spec(VehiclePreset.CAR).mass)
        private val world = PhysicsBackends.create(backend)
        private val system = PhysicsSystem(mockk(relaxed = true), null, world)

        init {
            val half = VehiclePresets.spec(VehiclePreset.CAR).chassisHalfExtents
            val low = VehiclePresets.centerOfMass(VehiclePreset.CAR, Vector3f(half).negate(), Vector3f(half))
            body.centerOfMass.set(low)
            val scene = Scene()
            for (x in -2..2) for (z in 0..5) scene.addChild(ground("Ground $x $z", x, z, surface))
            scene.addChild(
                GameObject("Car").apply {
                    addComponent(Transform().apply { translation.set(0f, 1f, 0f) })
                    addComponent(body)
                    addComponent(BoxCollider3D(Vector3f(half)))
                    addComponent(vehicle)
                },
            )
            SystemManager().apply {
                addSystem(system)
                loadScene(scene)
                start()
            }
            scene.start()
            step(1.5f)
        }

        private fun ground(name: String, x: Int, z: Int, surface: SurfaceType) = GameObject(name).apply {
            addComponent(Transform().apply { translation.set(2 * TILE * x, -0.5f, 2 * TILE * z) })
            addComponent(RigidBody3D(0f, BodyType.Static).apply { friction = groundFriction })
            addComponent(BoxCollider3D(Vector3f(TILE, 0.5f, TILE)))
            addComponent(RenderComponent(material = Material().also { it.surface = surface.id }))
        }

        val speed: Float get() = body.linearVelocity.let { hypot(it.x, it.z) }

        fun step(seconds: Float, sample: () -> Unit = {}) = repeat((seconds / DT).toInt()) {
            system.fixedUpdate(DT)
            sample()
        }

        override fun close() = world.destroy()
    }

    /** Metres from 80 km/h, off throttle, until the car crawls at [CRAWL] m/s. */
    private fun coastingDistance(rig: Rig): Float = rig.use {
        rig.body.linearVelocity = Vector3f(0f, 0f, KMH_80)
        val start = rig.body.getWorldPosition().z
        var steps = 0
        while (rig.speed > CRAWL && steps++ < 120 * 60) rig.step(DT)
        assertTrue(rig.speed <= CRAWL, "still at ${rig.speed} m/s")
        rig.body.getWorldPosition().z - start
    }

    /** The largest lateral g held for half a second while the steering slowly closes at about 80 km/h. */
    private fun corneringG(rig: Rig): Float = rig.use {
        rig.body.linearVelocity = Vector3f(0f, 0f, KMH_80)
        val lateral = ArrayList<Float>()
        rig.step(6f) {
            rig.vehicle.steering = (rig.vehicle.steering + DT * 0.08f).coerceAtMost(1f)
            rig.vehicle.throttle = ((KMH_80 - rig.speed) * 0.5f).coerceIn(0f, 0.4f)
            lateral += abs(rig.body.angularVelocity.y) * rig.speed / GRAVITY
        }
        lateral.windowed(30) { it.average() }.max().toFloat()
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun offThrottle_GravelStopsTheCarInUnderHalfTheAsphaltDistance(backend: PhysicsBackend) {
        val asphalt = coastingDistance(Rig(backend, SurfaceTypes.ASPHALT))
        val gravel = coastingDistance(Rig(backend, SurfaceTypes.GRAVEL))

        assertTrue(gravel < 0.5f * asphalt, "$backend: gravel $gravel m, asphalt $asphalt m")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun grass_CornersAt50To70PercentOfAsphalt(backend: PhysicsBackend) {
        val asphalt = corneringG(Rig(backend, SurfaceTypes.ASPHALT))
        val grass = corneringG(Rig(backend, SurfaceTypes.GRASS))

        assertTrue(asphalt > 0.8f, "$backend: asphalt $asphalt g")
        assertTrue(grass / asphalt in 0.49f..0.7f, "$backend: grass $grass g, asphalt $asphalt g")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun withoutSurfaceGrip_TheSurfaceChangesNothing(backend: PhysicsBackend) {
        assertEquals(
            corneringG(Rig(backend, SurfaceTypes.CONCRETE, surfaceGrip = false)),
            corneringG(Rig(backend, SurfaceTypes.GRASS, surfaceGrip = false)),
            1e-3f,
            "$backend",
        )
    }

    /**
     * Mean slip of the driven wheels from 3 to 12 m/s at full throttle, on ground slippery enough to spin them. The
     * spin swings from step to step, so a slip read one step late does not match it.
     */
    private fun launchSlip(backend: PhysicsBackend): Double = Rig(
        backend,
        SurfaceTypes.ASPHALT,
        groundFriction = 0.7f,
    ).use { rig ->
        val slips = ArrayList<Float>()
        rig.vehicle.throttle = 1f
        val radius = rig.vehicle.wheels[2].radius
        rig.step(6f) {
            val speed = rig.speed
            val driven = if (speed in 3f..12f) rig.vehicle.wheelStates.drop(2) else emptyList()
            for (wheel in driven) {
                val spin = wheel.angularVelocity * radius
                slips += wheel.longitudinalSlip
                val expected = abs(spin - speed) / speed
                assertEquals(expected, wheel.longitudinalSlip, 0.05f, "$backend: slip at $speed m/s, tyre $spin m/s")
            }
        }
        assertTrue(slips.isNotEmpty(), "$backend: reaches 3 m/s")
        slips.average()
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun spinningWheels_ReportTheirSlip_AsJoltDoes(backend: PhysicsBackend) {
        val slip = launchSlip(backend)
        val reference = launchSlip(PhysicsBackend.JOLT)

        assertTrue(reference > 0.1, "the wheels spin (mean slip $reference)")
        assertEquals(reference, slip, reference * 0.25, "$backend: mean slip")
    }

    private companion object {
        const val DT = 1f / 60f
        const val TILE = 100f
        const val KMH_80 = 80f / 3.6f
        const val CRAWL = 1.5f
        const val GRAVITY = 9.81f
    }
}

package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Gravity along the slope speeds a rolling board up and slows it down, on both physics backends. */
class SkateSlopeTest {

    private val rigs = ArrayList<RidingRig>()

    @AfterEach
    fun tearDown() = rigs.forEach { it.world.destroy() }

    /** Flat ground up to z 0, then a slope that rises toward +Z. */
    private inner class Hill(backend: PhysicsBackend, degrees: Float) {
        private val angle = Math.toRadians(degrees.toDouble()).toFloat()
        private val rig = RidingRig(backend, ground(degrees), Vector3f(0f, 0.15f, -2f)).also { rigs += it }
        val skate get() = rig.skate
        val move get() = rig.move
        val feet: Vector3f get() = rig.feet
        val speed: Float get() = rig.speed

        private fun ground(degrees: Float): List<GameObject> {
            val down = Vector3f(0f, cos(angle), -sin(angle)).mul(-0.5f)
            val middle = Vector3f(0f, sin(angle), cos(angle)).mul(50f).add(down)
            return listOf(box("Flat", Vector3f(0f, -0.5f, -50f), 0f), box("Hill", middle, -degrees))
        }

        private fun box(name: String, at: Vector3f, pitch: Float) =
            RidingRig.solid(name, at, pitch).addComponent(BoxCollider3D(Vector3f(50f, 0.5f, 50f)))

        fun place(z: Float, yaw: Float, speed: Float = 0f) {
            val rise = if (z > 0f) tan(angle) else 0f
            rig.place(Vector3f(0f, 0.1f + maxOf(z, 0f) * rise, z), yaw, Vector3f(0f, 0f, speed))
        }

        fun frame() = rig.frame()
        fun seconds(s: Float) = repeat((s / DT).toInt()) { frame() }

        fun until(done: (Hill) -> Boolean) {
            repeat(900) { if (done(this)) return else frame() }
            fail<Unit>("not within 15 s, at z ${feet.z}")
        }
    }

    private val downhill = 180f
    private val uphill = 0f

    /** Of a board from rest that [degrees] pull along, slowed only by its wheels and the air. */
    private fun expected(degrees: Float, seconds: Float): Float {
        val gained = 9.81f * sin(Math.toRadians(degrees.toDouble())).toFloat() * DT
        val ride = SkateControllerConfig().ride
        return (1..(seconds / DT).toInt()).fold(0f) { speed, _ -> ride.rolled(speed + gained, DT) }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun fromRest_ASlopeGivesWhatGravityDoes_AlongTheBoard(backend: PhysicsBackend) {
        for (degrees in listOf(10f, 20f)) {
            val down = Hill(backend, degrees).also { it.place(30f, downhill); it.seconds(2f) }
            val ideal = expected(degrees, 2f)
            assertEquals(ideal, down.speed, 0.05f * ideal, "$degrees degrees down")
            assertFalse(down.skate.fakie)

            val back = Hill(backend, degrees).also { it.place(30f, uphill); it.seconds(2f) }
            assertEquals(ideal, back.speed, 0.05f * ideal, "$degrees degrees, tail first")
            assertTrue(back.skate.fakie)
            assertTrue(back.feet.z < 30f)

            val carving = Hill(backend, degrees).also { it.place(30f, 135f); it.seconds(2f) }
            assertTrue(carving.speed in 0.6f * ideal..0.75f * ideal, "$degrees degrees, half across: ${carving.speed}")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun upARampAndBack_HeIsALittleSlower(backend: PhysicsBackend) {
        for (degrees in listOf(10f, 20f, 40f)) for (start in listOf(-1f, -1.08f)) {
            val hill = Hill(backend, degrees)
            hill.place(start, uphill, 5f)
            hill.until { it.feet.z > 0.3f }
            hill.until { it.feet.z < -0.5f }
            assertTrue(hill.speed in 4f..4.98f, "$degrees degrees from $start: back at ${hill.speed} m/s")
            assertTrue(hill.skate.fakie)
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun heDoesNotCreep_AcrossTheSlope_OnTheBrake_OrOnNearlyFlatGround(backend: PhysicsBackend) {
        fun crept(degrees: Float, yaw: Float, lean: Float): Float {
            val hill = Hill(backend, degrees)
            hill.place(15f, yaw)
            hill.move.set(0f, lean)
            hill.seconds(0.5f)
            val from = hill.feet
            hill.seconds(3f)
            return hill.feet.distance(from)
        }
        for (degrees in listOf(10f, 40f)) {
            assertEquals(0f, crept(degrees, yaw = 90f, lean = 0f), 0.01f, "$degrees degrees, across")
            assertEquals(0f, crept(degrees, downhill, lean = -1f), 0.01f, "$degrees degrees, braking")
        }
        assertEquals(0f, crept(1f, downhill, lean = 0f), 0.01f, "the wheels hold on 1 degree")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun pushingUphill_HeClimbsAHill_ButRollsBackDownARamp(backend: PhysicsBackend) {
        fun pushed(degrees: Float): Float {
            val hill = Hill(backend, degrees)
            hill.place(5f, uphill)
            hill.move.set(0f, 1f)
            hill.seconds(6f)
            return hill.feet.z
        }
        assertTrue(pushed(10f) > 8f)
        assertTrue(pushed(20f) < 5f)
    }

    private companion object {
        const val DT = RidingRig.DT
    }
}

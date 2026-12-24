package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TyreEffectsComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.render.marks.MarkKind
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos

/** Cars whose wheels are set by hand, moving along +Z at 20 m/s. */
class TyreEffectsSystemTest {
    private class Car(scene: Scene, val x: Float) {
        val effects = TyreEffectsComponent()
        val vehicle = VehicleComponent()
        val go = GameObject("Car").addComponent(Transform()).addComponent(vehicle).addComponent(effects)
            .addComponent(RigidBody3D().apply { linearVelocity = Vector3f(0f, 0f, SPEED) }).also(scene::addChild)
        var z = 0f

        init {
            roll("asphalt")
        }

        /** Every wheel rolls, and the rear ones slide [degrees] sideways. */
        fun roll(surface: String, degrees: Float = 0f) {
            val angle = Math.toRadians(degrees.toDouble()).toFloat()
            vehicle.ensureWheelStates().forEachIndexed { i, wheel ->
                wheel.grounded = true
                wheel.contactSurface = surface
                wheel.contactNormal.set(0f, 1f, 0f)
                wheel.lateralSlip = if (i < 2) 0f else angle
                wheel.angularVelocity = SPEED * cos(wheel.lateralSlip) / vehicle.wheels[i].radius
            }
        }

        fun move() {
            z += SPEED * DT
            vehicle.wheelStates.forEachIndexed { i, wheel -> wheel.contactPoint.set(x + i, 0f, z) }
        }
    }

    private val scene = Scene()
    private val car = Car(scene, 0f)
    private val cars = arrayListOf(car)
    private val manager = SystemManager().apply {
        listOf(TyreEffectsSystem(maxLive = 4), TransformSystem(), ParticleSystem()).forEach(::addSystem)
        loadScene(scene)
        start()
    }

    init {
        scene.start()
    }

    private fun run(seconds: Float, eachStep: (Int) -> Unit = {}) = repeat((seconds / DT).toInt()) { step ->
        cars.forEach { it.move() }
        eachStep(step)
        manager.update(DT)
    }

    private fun smoke() = scene.children.filter { it.name.startsWith(TyreEffectsSystem.SMOKE_NAME) }

    private fun emitterOn(surface: String): ParticleEmitter =
        smoke().first { it.name.endsWith(surface) }.requireComponent()

    private fun marks() = scene.surfaceMarks.segmentCount(MarkKind.SKID)

    @Test
    fun ASlideUnderTheLimit_LeavesNothing_AndOverItMarksAndSmokeUntilItEnds() {
        car.roll("asphalt", 7.5f)
        run(1f)
        assertEquals(0, marks())
        assertEquals(0, smoke().size)

        car.roll("asphalt", 15f)
        run(1f)
        assertEquals(2, smoke().size, "one emitter for each rear wheel")
        val laid = marks()
        assertTrue(laid in 50..70, "two strips of 20 m: $laid segments")
        assertTrue(emitterOn("asphalt").runtime.pool.count > 10)

        car.roll("asphalt")
        run(TyreEffects.ROAD.particles?.lifetimeMax?.plus(1f) ?: 0f)
        assertEquals(laid, marks())
        assertEquals(0, smoke().size)
    }

    @Test
    fun ANewSurface_TakesItsOwnColour_AndTheSmokeInTheAirKeepsIts() {
        car.roll("asphalt", 25f)
        run(0.5f)
        car.roll("gravel", 25f)
        run(0.3f)
        assertEquals(4, smoke().size)
        assertEquals(TyreEffects.ROAD.particles?.startColor, emitterOn("asphalt").startColor)
        assertEquals(TyreEffects.DIRT.particles?.startColor, emitterOn("gravel").startColor)
        assertTrue(emitterOn("asphalt").runtime.pool.count > 0)
    }

    @Test
    fun ACarThatWasAway_DoesNotTakeBackTheEmittersAnotherUses() {
        car.roll("asphalt", 25f)
        run(0.5f)
        car.go.isEnabled = false
        run(3f)
        val other = Car(scene, 50f).also { it.roll("asphalt", 25f) }
        cars += other
        run(0.5f)
        car.go.isEnabled = true
        run(0.2f)
        assertEquals(4, smoke().size)
        assertEquals(2, smoke().count { it.requireComponent<Transform>().translation.x > 40f })
    }

    @Test
    fun AWheelThatLocksEveryOtherStep_LaysOneMark_AndOneThatSpinsForAStepNone() {
        val wheel = car.vehicle.wheelStates[2]
        val rolling = wheel.angularVelocity
        run(1f) { step -> wheel.angularVelocity = if (step % 20 == 0) 1.8f * rolling else rolling }
        assertEquals(0, marks())
        assertEquals(0, smoke().size)
        run(1f) { step -> wheel.angularVelocity = if (step % 2 == 0) 0f else rolling }
        assertTrue(marks() in 18..32, "one strip of nearly 20 m: ${marks()} segments")
        assertEquals(1, smoke().size)
    }

    @Test
    fun SlipLevel_CountsLockedWheelsAndWheelspin_ButNotAtRest() {
        val wheel = car.vehicle.wheelStates[2]
        fun level(wheelSpeed: Float, groundSpeed: Float): Float {
            wheel.angularVelocity = wheelSpeed / RADIUS
            val slip = TyreSlip()
            val velocity = Vector3f(0f, -5f, groundSpeed)
            return (1..60).map { slip.level(wheel, RADIUS, velocity, car.effects, DT) }.last()
        }
        assertEquals(0f, level(wheelSpeed = 18f, groundSpeed = 20f))
        assertEquals(1f, level(wheelSpeed = 0f, groundSpeed = 20f))
        assertEquals(0f, level(wheelSpeed = 0f, groundSpeed = 0.5f))
        assertEquals(0f, level(wheelSpeed = 8f, groundSpeed = 0f))
        assertEquals(1f, level(wheelSpeed = 30f, groundSpeed = 0f))
        wheel.grounded = false
        assertEquals(0f, level(wheelSpeed = 30f, groundSpeed = 0f))
    }

    private companion object {
        const val DT = 1f / 60f
        const val SPEED = 20f
        const val RADIUS = 0.35f
    }
}

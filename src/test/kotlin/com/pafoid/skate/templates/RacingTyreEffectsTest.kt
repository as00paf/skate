package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.TyreEffectsComponent
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs
import kotlin.math.cos

class RacingTyreEffectsTest {

    private fun RacingDrive.overTheLimit(wheel: WheelState): Boolean {
        val limits = requireNotNull(vehicle.gameObject?.getComponent<TyreEffectsComponent>())
        val rolling = speed * cos(wheel.lateralSlip)
        val surface = abs(wheel.angularVelocity) * vehicle.wheels[0].radius
        val slides = Math.toDegrees(wheel.lateralSlip.toDouble()) > limits.slipAngle
        val locks = surface < (1f - limits.lockSlip) * rolling
        return wheel.grounded && (slides || locks || surface > rolling + limits.spinSpeed)
    }

    private val lastOver = IntArray(4) { NEVER }
    private var steps = 0

    private fun RacingDrive.expectCauses(seconds: Float, drive: () -> Unit = {}) {
        repeat((seconds / RacingDrive.DT).toInt()) {
            drive()
            val before = skidMarks
            val smokeBefore = smokingWheels
            step()
            steps++
            vehicle.wheelStates.forEachIndexed { i, wheel -> if (overTheLimit(wheel)) lastOver[i] = steps }
            val over = lastOver.map { steps - it <= STEPS_AVERAGED_OVER }
            if (skidMarks > before) assertTrue(over.any { it }, "marks without a slipping wheel")
            if (smokingWheels > smokeBefore) assertTrue(over.drop(2).any { it }, "smoke without a slipping rear wheel")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `a launch and two racing laps leave no marks and no smoke`(backend: PhysicsBackend) =
        RacingDrive(backend).use { car ->
            val autopilot = RacingAutopilot(car)
            car.expectCauses(36f) {
                autopilot.drive()
                assertEquals(0, car.smokingWheels, "$backend: smoke at ${car.position}, ${car.speed} m/s")
            }
            assertEquals(0, car.skidMarks, "$backend: marks")
        }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `a drift marks the road and smokes until the car is straight again`(backend: PhysicsBackend) =
        RacingDrive(backend, Vector3f(RacingTemplate.CENTER_HALF_X, RacingTemplate.START_HEIGHT, -40f)).use { car ->
            car.vehicle.throttle = 1f
            car.expectCauses(2.2f)
            assertEquals(0, car.skidMarks, "$backend: marks on the straight")
            car.vehicle.steering = 1f
            car.vehicle.handBrake = 1f
            car.expectCauses(0.5f)
            assertTrue(car.skidMarks > 5, "$backend: ${car.skidMarks} segments under the hand brake")
            car.vehicle.handBrake = 0f
            car.expectCauses(1f)
            assertTrue(car.skidMarks > 20, "$backend: ${car.skidMarks} segments")
            assertTrue(car.smokingWheels >= 2, "$backend: ${car.smokingWheels} emitters")
        }

    private companion object {
        const val NEVER = -1000

        const val STEPS_AVERAGED_OVER = 15
    }
}

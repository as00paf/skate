package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.TransmissionMode
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The drivetrain pieces of Jolt's wheeled-vehicle model (PHY-19c), shared by [RaycastVehicleSolver] and its tests.
 * Each function reproduces the Jolt code named in its comment (Jolt Physics, MIT licence, `Jolt/Physics/Vehicle/`), so
 * the engine solver and Jolt's native `VehicleConstraint` behave alike.
 */
internal object VehicleDrivetrainModel {
    /** Converts rad/s to revolutions per minute (`VehicleEngine::cAngularVelocityToRPM`). */
    const val ANGULAR_VELOCITY_TO_RPM = (60.0 / (2.0 * PI)).toFloat()

    /** Engine torque at [rpm] for an accelerator at [acceleration] (0 to 1), in N·m (`VehicleEngine::GetTorque`). */
    fun engineTorque(engine: VehicleEngine, rpm: Float, acceleration: Float): Float =
        acceleration * engine.maxTorque * LinearCurves.value(engine.torqueCurve, rpm / engine.maxRpm)

    fun clampRpm(engine: VehicleEngine, rpm: Float): Float = rpm.coerceIn(engine.minRpm, max(engine.minRpm, engine.maxRpm))

    /** Engine RPM after [dt] of its angular damping (`VehicleEngine::ApplyDamping`). */
    fun dampedRpm(engine: VehicleEngine, rpm: Float, dt: Float): Float =
        clampRpm(engine, rpm * max(0f, 1f - engine.angularDamping * dt))

    /**
     * Left and right torque fractions of differential [d] for wheels turning at [left] and [right] rad/s
     * (`VehicleDifferentialSettings::CalculateTorqueRatio`): [VehicleDifferential.leftRightSplit], shifted toward the
     * slower wheel as the speed ratio approaches [VehicleDifferential.limitedSlipRatio].
     */
    fun torqueRatio(d: VehicleDifferential, left: Float, right: Float, out: FloatArray = FloatArray(2)): FloatArray {
        var l = 1f - d.leftRightSplit
        var r = d.leftRightSplit
        if (d.limitedSlipRatio < Float.MAX_VALUE && d.limitedSlipRatio > 1f) {
            val omegaL = max(1e-3f, abs(left))
            val omegaR = max(1e-3f, abs(right))
            val omegaMin = min(omegaL, omegaR)
            val omegaMax = max(omegaL, omegaR)
            val alpha = min((omegaMax / omegaMin - 1f) / (d.limitedSlipRatio - 1f), 1f)
            val keep = 1f - alpha
            if (omegaL < omegaR) {
                l = l * keep + alpha
                r *= keep
            } else {
                l *= keep
                r = r * keep + alpha
            }
        }
        out[0] = l
        out[1] = r
        return out
    }

    /**
     * Solves `a · x = b` in place by Gaussian elimination with partial pivoting; [b] receives `x`. Returns false for a
     * singular matrix (`GaussianElimination`).
     */
    fun solveLinear(a: Array<FloatArray>, b: FloatArray): Boolean {
        val n = b.size
        for (col in 0 until n) {
            var pivot = col
            for (row in col + 1 until n) if (abs(a[row][col]) > abs(a[pivot][col])) pivot = row
            if (abs(a[pivot][col]) < 1e-12f) return false
            if (pivot != col) {
                val t = a[pivot]; a[pivot] = a[col]; a[col] = t
                val tb = b[pivot]; b[pivot] = b[col]; b[col] = tb
            }
            for (row in col + 1 until n) {
                val f = a[row][col] / a[col][col]
                if (f == 0f) continue
                for (k in col until n) a[row][k] -= f * a[col][k]
                b[row] -= f * b[col]
            }
        }
        for (row in n - 1 downTo 0) {
            var sum = b[row]
            for (k in row + 1 until n) sum -= a[row][k] * b[k]
            b[row] = sum / a[row][row]
        }
        return true
    }
}

/**
 * Gear and clutch state of a [VehicleTransmission] (`VehicleTransmission`): the gear (negative reverse, 0 neutral, 1
 * first) and the clutch friction (0 open to 1 engaged), with the automatic mode's shift timers.
 */
internal class TransmissionState {
    var gear = 0
    var clutchFriction = 1f
    private var switchTimeLeft = 0f
    private var clutchReleaseTimeLeft = 0f
    private var latencyTimeLeft = 0f

    /** The current gear's ratio, 0 in neutral (`VehicleTransmission::GetCurrentRatio`). */
    fun ratio(t: VehicleTransmission): Float = when {
        gear < 0 -> t.reverseGearRatios.getOrElse(-gear - 1) { 0f }
        gear == 0 -> 0f
        else -> t.gearRatios.getOrElse(gear - 1) { 0f }
    }

    /** Manual mode: one gear up or down within the gearbox's range, with the clutch engaged (`VehicleTransmission::Set`). */
    fun shift(t: VehicleTransmission, up: Boolean) {
        gear = if (up) min(gear + 1, t.gearRatios.size) else max(gear - 1, -t.reverseGearRatios.size)
        clutchFriction = 1f
    }

    /** Automatic shifting and clutch release over [dt] (`VehicleTransmission::Update`); manual mode keeps its gear. */
    fun update(t: VehicleTransmission, dt: Float, rpm: Float, forwardInput: Float, canShiftUp: Boolean) {
        if (t.mode != TransmissionMode.AUTO) return
        val oldGear = gear
        if (gear == 0 || forwardInput * gear < 0f) {
            gear = if (forwardInput > 0f) 1 else if (forwardInput < 0f) -1 else 0
        } else if (latencyTimeLeft == 0f) {
            if (canShiftUp && rpm > t.shiftUpRpm) {
                if (gear < 0) {
                    if (gear > -t.reverseGearRatios.size) gear--
                } else if (gear < t.gearRatios.size) {
                    gear++
                }
            } else if (rpm < t.shiftDownRpm) {
                if (gear < 0) {
                    val maxGear = if (forwardInput != 0f) -1 else 0
                    if (gear < maxGear) gear++
                } else {
                    val minGear = if (forwardInput != 0f) 1 else 0
                    if (gear > minGear) gear--
                }
            }
        }
        if (oldGear != gear) {
            switchTimeLeft = if (oldGear != 0) t.switchTime else 0f
            clutchReleaseTimeLeft = t.clutchReleaseTime
            latencyTimeLeft = t.switchLatency
            clutchFriction = 0f
        } else if (switchTimeLeft > 0f) {
            switchTimeLeft = max(0f, switchTimeLeft - dt)
            clutchFriction = 0f
        } else if (clutchReleaseTimeLeft > 0f) {
            clutchReleaseTimeLeft = max(0f, clutchReleaseTimeLeft - dt)
            clutchFriction = if (t.clutchReleaseTime > 0f) 1f - clutchReleaseTimeLeft / t.clutchReleaseTime else 1f
        } else {
            clutchFriction = 1f
            latencyTimeLeft = max(0f, latencyTimeLeft - dt)
        }
    }
}

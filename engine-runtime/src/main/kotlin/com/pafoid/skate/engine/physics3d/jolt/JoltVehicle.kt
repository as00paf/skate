package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.LinearCurve
import com.github.stephengold.joltjni.RVec3
import com.github.stephengold.joltjni.Vec3
import com.github.stephengold.joltjni.VehicleCollisionTesterRay
import com.github.stephengold.joltjni.VehicleConstraint
import com.github.stephengold.joltjni.VehicleConstraintRef
import com.github.stephengold.joltjni.VehicleConstraintSettings
import com.github.stephengold.joltjni.VehicleEngine
import com.github.stephengold.joltjni.VehicleStepListener
import com.github.stephengold.joltjni.VehicleTransmission
import com.github.stephengold.joltjni.Wheel
import com.github.stephengold.joltjni.WheelSettingsWv
import com.github.stephengold.joltjni.WheeledVehicleController
import com.github.stephengold.joltjni.WheeledVehicleControllerSettings
import com.github.stephengold.joltjni.enumerate.ESpringMode
import com.github.stephengold.joltjni.enumerate.ETransmissionMode
import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.TransmissionMode
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.physics3d.ContactSurface
import com.pafoid.skate.engine.physics3d.ContactSurfaces
import com.pafoid.skate.engine.physics3d.wheelSurface
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max

/** [settings] is the snapshot it was built from: the owner rebuilds it when the component changes. */
internal class JoltVehicle private constructor(
    val chassis: JoltRigidBodyHandle,
    val settings: VehicleComponent,
    val constraint: VehicleConstraint,
    val ref: VehicleConstraintRef,
    val tester: VehicleCollisionTesterRay,
    val listener: VehicleStepListener,
) {
    private val controller = constraint.controller as WheeledVehicleController
    private val engine: VehicleEngine = controller.engine
    private val transmission: VehicleTransmission = controller.transmission

    /** Fetched once: each `getWheel` call makes a new counted reference to the constraint. */
    private val wheels: List<Wheel> = (0 until constraint.countWheels()).map { constraint.getWheel(it) }
    private val tempR = RVec3()
    private val tempV = Vec3()
    private val scratchSurface = ContactSurface()

    var added = false

    /** Native objects this vehicle owns (freed by [close]). */
    val ownedNativeObjects get() = listOf(constraint, ref, tester)

    fun drive(vehicle: VehicleComponent) {
        if (vehicle.transmission.mode == TransmissionMode.MANUAL && (vehicle.shiftUp || vehicle.shiftDown)) {
            var gear = transmission.currentGear
            if (vehicle.shiftUp) gear = minOf(gear + 1, vehicle.transmission.gearRatios.size)
            if (vehicle.shiftDown) gear = maxOf(gear - 1, -vehicle.transmission.reverseGearRatios.size)
            transmission.set(gear, 1f)
        }
        vehicle.shiftUp = false
        vehicle.shiftDown = false
        controller.setForwardInput(vehicle.throttle.coerceIn(-1f, 1f))
        controller.setRightInput(vehicle.steering.coerceIn(-1f, 1f))
        controller.setBrakeInput(vehicle.brake.coerceIn(0f, 1f))
        controller.setHandBrakeInput(vehicle.handBrake.coerceIn(0f, 1f))
    }

    /** [surfaces] and [handleOf] (a body id's handle) give each grounded wheel its `contactSurface`. */
    fun read(
        vehicle: VehicleComponent,
        dt: Float,
        surfaces: ContactSurfaces?,
        handleOf: (Int) -> JoltRigidBodyHandle?,
    ) {
        val states = vehicle.ensureWheelStates()
        val linear = chassis.linearVelocity
        val angular = chassis.angularVelocity
        val center = chassis.getLocation(Vector3f())
        for (i in states.indices) {
            val w = wheels.getOrNull(i) ?: continue
            val out = states[i]
            val config = settings.wheels[i]
            out.grounded = w.hasContact()
            out.compression = if (out.grounded) config.suspensionMaxLength - w.suspensionLength else 0f
            // Jolt's steer angle is positive to the left; the read-back's is positive to the right
            out.steerAngle = -w.steerAngle
            out.load = if (out.grounded) w.suspensionLambda / dt else 0f
            out.angularVelocity = w.angularVelocity
            out.rotationAngle = w.rotationAngle
            if (out.grounded) {
                // Slip as WheelWV::Update computes it (Jolt does not expose its value)
                w.getContactPosition(tempR)
                val contact = out.contactPoint.set(tempR.xx().toFloat(), tempR.yy().toFloat(), tempR.zz().toFloat())
                // An unknown body (removed this step) has no surface; terrain (no GameObject) reads the lookup
                val ground = handleOf(w.contactBodyId)
                out.contactSurface = ground?.let { surfaces.wheelSurface(it.gameObject, contact, scratchSurface) }
                val relative = Vector3f(angular).cross(Vector3f(contact).sub(center)).add(linear)
                w.getContactPointVelocity(tempV)
                relative.sub(tempV.x, tempV.y, tempV.z)
                w.getContactNormal(tempV)
                val normal = Vector3f(tempV.x, tempV.y, tempV.z)
                relative.fma(-normal.dot(relative), normal)
                w.getContactLongitudinal(tempV)
                val longitudinalSpeed = relative.dot(tempV.x, tempV.y, tempV.z)
                val denominator = (if (longitudinalSpeed < 0f) -1f else 1f) * max(1e-3f, abs(longitudinalSpeed))
                out.longitudinalSlip = abs((w.angularVelocity * config.radius - longitudinalSpeed) / denominator)
                val speed = relative.length()
                out.lateralSlip = if (speed < 1e-3f) 0f else acos((abs(longitudinalSpeed) / speed).coerceAtMost(1f))
            } else {
                out.contactPoint.zero()
                out.contactSurface = null
                out.longitudinalSlip = 0f
                out.lateralSlip = 0f
            }
        }
        vehicle.engineRpm = engine.currentRpm
        vehicle.currentGear = transmission.currentGear
    }

    /** Releases this vehicle's references; the caller has removed it from the system first. */
    fun close() {
        tester.close()
        ref.close()
        constraint.close()
    }

    companion object {
        /** Builds the vehicle for [vehicle] on [chassis], colliding its wheel rays like the chassis ([objectLayer]). */
        fun create(chassis: JoltRigidBodyHandle, vehicle: VehicleComponent, objectLayer: Int): JoltVehicle {
            val settings = settingsFor(vehicle)
            try {
                val constraint = VehicleConstraint(chassis.body, settings)
                val tester = VehicleCollisionTesterRay(objectLayer, Vec3(0f, 1f, 0f))
                constraint.setVehicleCollisionTester(tester)
                return JoltVehicle(chassis, vehicle.settingsSnapshot(), constraint, constraint.toRef(), tester, constraint.stepListener)
            } finally {
                settings.close()
            }
        }

        /** Chassis frame +Y up, +Z forward. */
        fun settingsFor(vehicle: VehicleComponent): VehicleConstraintSettings {
            val settings = VehicleConstraintSettings()
            settings.setUp(Vec3(0f, 1f, 0f))
            settings.setForward(Vec3(0f, 0f, 1f))
            settings.setMaxPitchRollAngle(vehicle.maxPitchRollAngle)
            val wheels = vehicle.wheels.map { w ->
                WheelSettingsWv().apply {
                    setPosition(w.offset.x, w.offset.y, w.offset.z)
                    setRadius(w.radius)
                    setWidth(w.width)
                    setSuspensionMinLength(w.suspensionMinLength)
                    setSuspensionMaxLength(w.suspensionMaxLength)
                    suspensionSpring.setMode(ESpringMode.FrequencyAndDamping)
                        .setFrequency(w.suspensionFrequency)
                        .setDamping(w.suspensionDampingRatio)
                    setInertia(w.inertia)
                    setAngularDamping(w.angularDamping)
                    setMaxSteerAngle(if (w.steerable) vehicle.maxSteerAngle else 0f)
                    setMaxBrakeTorque(w.maxBrakeTorque)
                    setMaxHandBrakeTorque(w.maxHandBrakeTorque)
                    curve(w.longitudinalFriction).use { setLongitudinalFriction(it) }
                    curve(w.lateralFriction).use { setLateralFriction(it) }
                }
            }
            settings.addWheels(*wheels.toTypedArray())
            wheels.forEach { it.close() }

            val bars = vehicle.antiRollBars.filter { it.leftWheel in vehicle.wheels.indices && it.rightWheel in vehicle.wheels.indices }
            settings.setNumAntiRollBars(bars.size)
            bars.forEachIndexed { i, b -> settings.getAntiRollBar(i).setLeftWheel(b.leftWheel).setRightWheel(b.rightWheel).setStiffness(b.stiffness) }

            val controller = WheeledVehicleControllerSettings()
            controller.engine.apply {
                setMaxTorque(vehicle.engine.maxTorque)
                setMinRpm(vehicle.engine.minRpm)
                setMaxRpm(vehicle.engine.maxRpm)
                curve(vehicle.engine.torqueCurve).use { setNormalizedTorque(it) }
                setInertia(vehicle.engine.inertia)
                setAngularDamping(vehicle.engine.angularDamping)
            }
            controller.transmission.apply {
                setMode(if (vehicle.transmission.mode == TransmissionMode.AUTO) ETransmissionMode.Auto else ETransmissionMode.Manual)
                setGearRatios(*vehicle.transmission.gearRatios.toFloatArray())
                setReverseGearRatios(*vehicle.transmission.reverseGearRatios.toFloatArray())
                setSwitchTime(vehicle.transmission.switchTime)
                setClutchReleaseTime(vehicle.transmission.clutchReleaseTime)
                setSwitchLatency(vehicle.transmission.switchLatency)
                setShiftUpRpm(vehicle.transmission.shiftUpRpm)
                setShiftDownRpm(vehicle.transmission.shiftDownRpm)
                setClutchStrength(vehicle.transmission.clutchStrength)
            }
            val differentials = vehicle.effectiveDifferentials().filter {
                it.leftWheel in vehicle.wheels.indices || it.rightWheel in vehicle.wheels.indices
            }
            controller.setNumDifferentials(differentials.size)
            differentials.forEachIndexed { i, d ->
                controller.getDifferential(i).apply {
                    setLeftWheel(d.leftWheel.takeIf { it in vehicle.wheels.indices } ?: -1)
                    setRightWheel(d.rightWheel.takeIf { it in vehicle.wheels.indices } ?: -1)
                    setDifferentialRatio(d.differentialRatio)
                    setLeftRightSplit(d.leftRightSplit)
                    setLimitedSlipRatio(d.limitedSlipRatio)
                    setEngineTorqueRatio(d.engineTorqueRatio)
                }
            }
            controller.setDifferentialLimitedSlipRatio(vehicle.differentialLimitedSlipRatio)
            settings.setController(controller)
            controller.close()
            return settings
        }

        private fun curve(points: List<CurvePoint>) = LinearCurve().apply { points.forEach { addPoint(it.x, it.y) } }
    }
}

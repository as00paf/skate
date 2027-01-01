package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.CustomTireMaxImpulseCallback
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
import com.pafoid.skate.engine.physics3d.VehicleRollingDrag
import com.pafoid.skate.engine.physics3d.WheelSlip
import com.pafoid.skate.engine.physics3d.getCenterOfMassLocation
import com.pafoid.skate.engine.physics3d.peakSideGrip
import com.pafoid.skate.engine.physics3d.wheelSurface
import com.pafoid.skate.engine.physics3d.wheelSurfaceType
import org.joml.Vector3f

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

    /** Jolt reads the brake torque from here every step, so a changed one applies at once. */
    private val brakes: List<WheelSettingsWv> = wheels.map { it.settings as WheelSettingsWv }
    private val brakeShares = FloatArray(wheels.size) { 1f }
    private val tempR = RVec3()
    private val tempV = Vec3()
    private val scratchSurface = ContactSurface()
    private val rollingDrag = VehicleRollingDrag()

    /**
     * Set with `surfaceGrip` or once the rear tyres lose grip: Jolt's own tyre limit otherwise, without a call back
     * from its workers.
     */
    private var tyres: ScaledTyres? = null

    init {
        if (settings.surfaceGrip) scaledTyres()
    }

    var added = false

    /** Native objects this vehicle owns (freed by [close]). */
    val ownedNativeObjects get() = listOfNotNull(constraint, ref, tester, tyres)

    fun drive(vehicle: VehicleComponent) {
        if (vehicle.transmission.mode == TransmissionMode.MANUAL && (vehicle.shiftUp || vehicle.shiftDown)) {
            var gear = transmission.currentGear
            if (vehicle.shiftUp) gear = minOf(gear + 1, vehicle.transmission.gearRatios.size)
            if (vehicle.shiftDown) gear = maxOf(gear - 1, -vehicle.transmission.reverseGearRatios.size)
            transmission.set(gear, 1f)
        }
        vehicle.shiftUp = false
        vehicle.shiftDown = false
        val controls = vehicle.controls
        controller.setForwardInput(controls.throttle)
        controller.setRightInput(controls.steering)
        controller.setBrakeInput(controls.brake)
        controller.setHandBrakeInput(controls.handBrake)
        for (i in brakeShares.indices) {
            val share = controls.brakeShare(i)
            if (share == brakeShares[i]) continue
            brakeShares[i] = share
            brakes[i].setMaxBrakeTorque(share * settings.wheels[i].maxBrakeTorque)
        }
        if (tyres != null || controls.rearGrip < 1f) {
            val sideGrip = scaledTyres().sideGrip
            for (i in sideGrip.indices) sideGrip[i] = if (settings.wheels[i].steerable) 1f else controls.rearGrip
        }
    }

    private fun scaledTyres(): ScaledTyres =
        tyres ?: ScaledTyres(wheels.size).also {
            tyres = it
            controller.setTireMaxImpulseCallback(it)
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
        val center = chassis.getCenterOfMassLocation(Vector3f())
        rollingDrag.reset()
        for (i in states.indices) {
            val w = wheels.getOrNull(i) ?: continue
            val out = states[i]
            val config = settings.wheels[i]
            out.grounded = w.hasContact()
            out.compression = if (out.grounded) config.suspensionMaxLength - w.suspensionLength else 0f
            out.steerAngle = -w.steerAngle
            out.load = if (out.grounded) w.suspensionLambda / dt else 0f
            out.angularVelocity = w.angularVelocity
            out.rotationAngle = w.rotationAngle
            if (out.grounded) {
                w.getContactPosition(tempR)
                val contact = out.contactPoint.set(tempR.xx().toFloat(), tempR.yy().toFloat(), tempR.zz().toFloat())
                val ground = handleOf(w.contactBodyId)
                out.contactSurface = ground?.let { surfaces.wheelSurface(it.gameObject, contact, scratchSurface) }
                w.getContactPointVelocity(tempV)
                val groundVelocity = Vector3f(tempV.x, tempV.y, tempV.z)
                w.getContactNormal(tempV)
                val normal = out.contactNormal.set(tempV.x, tempV.y, tempV.z)
                followSurface(i, out.contactSurface, normal, groundVelocity)
                out.sideGrip = config.peakSideGrip(ground?.friction ?: 1f) * (tyres?.grip?.get(i) ?: 1f)
                val relative = Vector3f(angular).cross(Vector3f(contact).sub(center)).add(linear).sub(groundVelocity)
                relative.fma(-normal.dot(relative), normal)
                w.getContactLongitudinal(tempV)
                val longitudinalSpeed = relative.dot(tempV.x, tempV.y, tempV.z)
                out.longitudinalSlip = WheelSlip.longitudinal(w.angularVelocity * config.radius, longitudinalSpeed)
                out.lateralSlip = WheelSlip.lateral(relative, longitudinalSpeed)
            } else {
                out.contactPoint.zero()
                out.contactNormal.zero()
                out.contactSurface = null
                out.sideGrip = 0f
                out.longitudinalSlip = 0f
                out.lateralSlip = 0f
            }
        }
        vehicle.engineRpm = engine.currentRpm
        vehicle.currentGear = transmission.currentGear
    }

    /** Takes the surface [read] found under wheel [index] for the next step. */
    private fun followSurface(index: Int, surface: String?, normal: Vector3f, groundVelocity: Vector3f) {
        val tyres = tyres?.takeIf { settings.surfaceGrip } ?: return
        val type = wheelSurfaceType(surface)
        tyres.grip[index] = type?.skateGrip ?: 1f
        rollingDrag.addWheel(normal, groundVelocity, type?.rollingResistance ?: 0f)
    }

    /** Velocity the ground's rolling resistance gives the chassis in [dt]; zero without `surfaceGrip`. */
    fun rollingDrag(dt: Float, out: Vector3f): Vector3f =
        rollingDrag.velocityChange(chassis.linearVelocity, wheels.size, dt, out)

    /** Releases this vehicle's references; the caller has removed it from the system first. */
    fun close() {
        tester.close()
        ref.close()
        constraint.close()
        tyres?.close()
    }

    /**
     * Jolt's tyre limits times each wheel's surface [grip], and its [sideGrip] sideways. Called on Jolt's workers,
     * never while these change.
     */
    private class ScaledTyres(wheelCount: Int) : CustomTireMaxImpulseCallback() {
        val grip = FloatArray(wheelCount) { 1f }
        val sideGrip = FloatArray(wheelCount) { 1f }

        override fun maxLongitudinalImpulse(
            wheel: Int,
            suspensionImpulse: Float,
            longitudinalFriction: Float,
            lateralFriction: Float,
            longitudinalSlip: Float,
            lateralSlip: Float,
            dt: Float,
        ): Float = suspensionImpulse * longitudinalFriction * grip[wheel]

        override fun maxLateralImpulse(
            wheel: Int,
            suspensionImpulse: Float,
            longitudinalFriction: Float,
            lateralFriction: Float,
            longitudinalSlip: Float,
            lateralSlip: Float,
            dt: Float,
        ): Float = suspensionImpulse * lateralFriction * grip[wheel] * sideGrip[wheel]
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

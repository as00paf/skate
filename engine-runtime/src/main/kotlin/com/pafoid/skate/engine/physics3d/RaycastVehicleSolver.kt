package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TransmissionMode
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleControls
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Jolt's wheeled-vehicle model (`VehicleConstraint` + `WheeledVehicleController`, Jolt Physics, MIT licence) for
 * backends without native vehicles, once per fixed step before the backend steps. The solve runs on a local copy of the
 * chassis velocity and applies the net impulse once, so the backend integrates it with gravity as Jolt does. Not
 * modelled: reaction impulses on dynamic ground, and Jolt's position-level bump stop. The pitch/roll limit
 * ([VehicleComponent.maxPitchRollAngle]) corrects its drift with a Baumgarte velocity bias instead of Jolt's position
 * step.
 *
 * Ground friction: a wheel on terrain (a hit without a GameObject, as `SurfaceQueries.surfaceOf` reads it) takes the
 * friction and rolling resistance of the surface under the contact from [IPhysics3D.contactSurfaces] (the splat, snow,
 * water); on a body it takes that body's [RigidBody3D.friction] and no rolling resistance. Tyres combine the ground
 * friction with their curves as Jolt does (geometric mean) and slow the chassis by the rolling resistance; runners
 * ([WheelConfig.runner]) combine it as bodies do (product), never roll and have no rolling resistance. With
 * [VehicleComponent.surfaceGrip] the surface under the wheel scales the tyre and gives the rolling resistance on any
 * ground.
 */
class RaycastVehicleSolver(private val physics: IPhysics3D) {
    private val states = IdentityHashMap<VehicleComponent, VehicleSimState>()
    private val seen = HashSet<VehicleSimState>()

    private val pos = Vector3f()

    /** World centre of mass: [pos] unless the body has a [RigidBody3D.centerOfMass]. Lever arms start here. */
    private val center = Vector3f()
    private val air = Vector3f()
    private val rot = Quaternionf()
    private val up = Vector3f()
    private val linear = Vector3f()
    private val angular = Vector3f()
    private val invInertia = Matrix3f()
    private val gravity = Vector3f()
    private val origin = Vector3f()
    private val end = Vector3f()
    private val tmp = Vector3f()
    private val tmp2 = Vector3f()
    private val pointVel = Vector3f()
    private val totalLinear = Vector3f()
    private val totalAngular = Vector3f()
    private val torqueSplit = FloatArray(2)
    private val pitchRollAxis = Vector3f()
    private var pitchRollActive = false
    private var pitchRollMass = 0f
    private var pitchRollBias = 0f
    private var pitchRollLambda = 0f
    private val surface = ContactSurface()
    private val rollingDrag = VehicleRollingDrag()
    private var controls = VehicleControls()

    /** Advances [vehicle] on its chassis [body] by [dt], then fills its read-back (wheel states, RPM, gear). */
    fun step(vehicle: VehicleComponent, body: RigidBody3D, dt: Float) {
        val handle = body.rawBody ?: return
        if (dt <= 0f || vehicle.wheels.isEmpty()) return
        val state = states[vehicle]?.takeIf { it.wheels.size == vehicle.wheels.size }
            ?: VehicleSimState(vehicle).also { states[vehicle] = it }
        seen += state
        val invMass = if (handle.mass > 0f && !handle.isKinematic) 1f / handle.mass else 0f

        handle.getLocation(pos)
        handle.getRotation(rot)
        linear.set(handle.linearVelocity)
        angular.set(handle.angularVelocity)
        handle.getInverseInertiaWorld(invInertia)
        rot.transform(up.set(0f, 1f, 0f))
        rot.transform(center.set(handle.centerOfMass)).add(pos)

        applyManualShifts(vehicle, state)
        controls = vehicle.controls
        for (i in vehicle.wheels.indices) {
            val wheel = vehicle.wheels[i]
            state.wheels[i].steerAngle = if (wheel.steerable) -controls.steering * vehicle.maxSteerAngle else 0f
            findContact(vehicle.wheels[i], state.wheels[i], body, handle)
            if (vehicle.surfaceGrip) followSurface(vehicle.wheels[i], state.wheels[i])
        }
        antiRollBars(vehicle, state, dt)
        postCollide(vehicle, state, dt)
        if (invMass > 0f) solveVelocities(vehicle, state, handle, invMass, dt)
        else state.wheels.forEach { it.resetLambdas() }
        readBack(vehicle, state, dt)
    }

    fun endStep() {
        if (states.size != seen.size) states.values.retainAll(seen)
        seen.clear()
    }

    private fun findContact(wheel: WheelConfig, w: WheelSim, body: RigidBody3D, handle: IRigidBodyHandle) {
        origin.set(wheel.offset).rotate(rot).add(pos)
        val rayLength = wheel.suspensionMaxLength + wheel.radius
        end.set(origin).fma(-rayLength, up)
        val hit = physics.raycastAll(origin, end, handle.collisionMask, body)
            .firstOrNull { it.normal.y > COS_MAX_SLOPE }
        val hadContact = w.contact
        w.contact = hit != null
        w.suspensionLength = wheel.suspensionMaxLength
        if (hit == null) {
            if (hadContact) w.resetLambdas()
            w.ground = null
            return
        }
        w.contactPos.set(hit.point)
        w.contactNormal.set(hit.normal).normalize()
        w.suspensionLength = max(0f, rayLength * hit.fraction - wheel.radius)
        w.ground = hit.gameObject?.takeIf { hit.part == null }?.getComponent<RigidBody3D>()
        groundSurface(hit, w)
        groundVelocity(w)

        val c = cos(w.steerAngle)
        val s = sin(w.steerAngle)
        val forward = tmp.set(s, 0f, c).rotate(rot)
        val right = tmp2.set(forward).cross(up).normalize()
        forward.set(up).cross(right).normalize()
        w.longitudinal.set(w.contactNormal).cross(right)
        if (w.longitudinal.dot(forward) < 0f) w.longitudinal.negate()
        if (w.longitudinal.lengthSquared() < 1e-12f) perpendicular(w.contactNormal, w.longitudinal) else w.longitudinal.normalize()
        w.lateral.set(w.longitudinal).cross(w.contactNormal).normalize()
    }

    /** Friction, rolling resistance and surface id of the ground under the wheel (see the class comment). */
    private fun groundSurface(hit: PhysicsHit, w: WheelSim) {
        w.rollingResistance = 0f
        w.surfaceGrip = 1f
        w.onTerrain = hit.gameObject == null
        w.groundFriction = w.ground?.friction ?: DEFAULT_GROUND_FRICTION
        w.surface = null
        val surfaces = physics.contactSurfaces ?: return
        val p = hit.point
        val go = hit.gameObject
        if (go != null) {
            w.surface = surfaces.surfaceOf(go, p.x, p.y, p.z)
            return
        }
        surface.surface = null
        if (surfaces.lookup(p.x, p.y, p.z, surface)) {
            w.groundFriction = surface.friction
            w.rollingResistance = surface.rollingResistance
            w.surface = surface.surface
        }
    }

    /** [VehicleComponent.surfaceGrip]: terrain counts as a body of [TERRAIN_FRICTION], as it is for Jolt's vehicle. */
    private fun followSurface(config: WheelConfig, w: WheelSim) {
        val type = wheelSurfaceType(w.surface.takeIf { w.contact }) ?: return
        if (config.runner) {
            w.groundFriction = type.friction
            return
        }
        if (w.onTerrain) w.groundFriction = TERRAIN_FRICTION
        w.surfaceGrip = type.skateGrip
        w.rollingResistance = type.rollingResistance
    }

    /** Velocity of the ground under the wheel (moving platforms); static ground has none. */
    private fun groundVelocity(w: WheelSim) {
        val ground = w.ground?.rawBody
        if (ground == null || ground.mass <= 0f && !ground.isKinematic) {
            w.contactPointVelocity.zero()
            return
        }
        val groundCenter = ground.getCenterOfMassLocation(Vector3f())
        val arm = tmp2.set(w.contactPos).sub(groundCenter)
        w.contactPointVelocity.set(ground.angularVelocity).cross(arm).add(ground.linearVelocity)
    }

    private fun perpendicular(n: Vector3f, out: Vector3f) {
        if (abs(n.x) > abs(n.y)) out.set(n.z, 0f, -n.x) else out.set(0f, n.z, -n.y)
        out.normalize()
    }

    private fun antiRollBars(vehicle: VehicleComponent, state: VehicleSimState, dt: Float) {
        state.wheels.forEach { it.antiRollImpulse = 0f }
        for (bar in vehicle.antiRollBars) {
            val l = state.wheels.getOrNull(bar.leftWheel) ?: continue
            val r = state.wheels.getOrNull(bar.rightWheel) ?: continue
            if (l.contact && r.contact) {
                val impulse = (r.suspensionLength - l.suspensionLength) * bar.stiffness * dt
                l.antiRollImpulse = -impulse
                r.antiRollImpulse = impulse
            }
        }
    }

    private fun applyManualShifts(vehicle: VehicleComponent, state: VehicleSimState) {
        if (vehicle.transmission.mode == TransmissionMode.MANUAL) {
            if (vehicle.shiftUp) state.transmission.shift(vehicle.transmission, up = true)
            if (vehicle.shiftDown) state.transmission.shift(vehicle.transmission, up = false)
        }
        vehicle.shiftUp = false
        vehicle.shiftDown = false
    }

    private fun postCollide(vehicle: VehicleComponent, state: VehicleSimState, dt: Float) {
        val oldRpm = state.engineRpm
        for ((i, w) in state.wheels.withIndex()) {
            updateWheel(vehicle.wheels[i], w, dt)
            w.brakeTorque = controls.brakeTorque(i, vehicle.wheels[i])
        }

        val engine = vehicle.engine
        val transmission = vehicle.transmission
        val throttle = controls.throttle
        var forwardInput = abs(throttle)
        if (transmission.mode == TransmissionMode.AUTO) forwardInput *= state.transmission.clutchFriction
        state.engineRpm = VehicleDrivetrainModel.dampedRpm(engine, state.engineRpm, dt)
        val engineTorque = VehicleDrivetrainModel.engineTorque(engine, state.engineRpm, forwardInput)

        val differentials = vehicle.effectiveDifferentials().filter { d ->
            (d.leftWheel in vehicle.wheels.indices || d.rightWheel in vehicle.wheels.indices)
        }
        val diffOmega = FloatArray(differentials.size)
        val diffRatio = FloatArray(differentials.size)
        var omegaMin = Float.MAX_VALUE
        var omegaMax = 0f
        differentials.forEachIndexed { k, d ->
            var sum = 0f
            var count = 0
            for (idx in intArrayOf(d.leftWheel, d.rightWheel)) if (idx in vehicle.wheels.indices) {
                sum += state.wheels[idx].angularVelocity
                count++
            }
            diffOmega[k] = abs(sum * d.differentialRatio / count)
            diffRatio[k] = d.engineTorqueRatio
            omegaMin = min(omegaMin, diffOmega[k])
            omegaMax = max(omegaMax, diffOmega[k])
        }
        val slipRatio = vehicle.differentialLimitedSlipRatio
        if (slipRatio < Float.MAX_VALUE && slipRatio > 1f && omegaMax > omegaMin) {
            val factor = FloatArray(differentials.size) { (omegaMax - diffOmega[it]) / (omegaMax - omegaMin) }
            val sum = factor.sum()
            val alpha = min((max(1e-3f, omegaMax) / max(1e-3f, omegaMin) - 1f) / (slipRatio - 1f), 1f)
            for (k in diffRatio.indices) diffRatio[k] = (1f - alpha) * diffRatio[k] + alpha * factor[k] / sum
        }

        val ratio = state.transmission.ratio(transmission)
        val drivenWheels = ArrayList<WheelSim>()
        val drivenConfig = ArrayList<WheelConfig>()
        val clutchToWheel = ArrayList<Float>()
        val torqueShare = ArrayList<Float>()
        differentials.forEachIndexed { k, d ->
            val l = d.leftWheel.takeIf { it in vehicle.wheels.indices }
            val r = d.rightWheel.takeIf { it in vehicle.wheels.indices }
            val gear = ratio * d.differentialRatio
            fun add(i: Int, share: Float) {
                if (vehicle.wheels[i].runner) return
                drivenWheels += state.wheels[i]; drivenConfig += vehicle.wheels[i]; clutchToWheel += gear; torqueShare += share
            }
            if (l != null && r != null) {
                VehicleDrivetrainModel.torqueRatio(d, state.wheels[l].angularVelocity, state.wheels[r].angularVelocity, torqueSplit)
                add(l, diffRatio[k] * torqueSplit[0])
                add(r, diffRatio[k] * torqueSplit[1])
            } else if (l != null) add(l, diffRatio[k]) else if (r != null) add(r, diffRatio[k])
        }

        var solved = false
        if (drivenWheels.isNotEmpty()) solved = solveDrivetrain(vehicle, state, dt, engineTorque, ratio, drivenWheels, drivenConfig, clutchToWheel, torqueShare)
        if (!solved) {
            state.engineRpm = VehicleDrivetrainModel.clampRpm(
                engine, state.engineRpm + VehicleDrivetrainModel.ANGULAR_VELOCITY_TO_RPM * engineTorque * dt / engine.inertia,
            )
        }

        var slipping = false
        for (k in drivenWheels.indices) {
            val w = drivenWheels[k]
            slipping = slipping || torqueShare[k] > 0f && (!w.contact || w.longitudinalSlip > 0.1f)
        }
        val canShiftUp = !slipping && state.engineRpm >= oldRpm
        state.transmission.update(transmission, dt, state.engineRpm, throttle, canShiftUp)

        for (i in vehicle.wheels.indices) {
            val config = vehicle.wheels[i]
            val w = state.wheels[i]
            if (config.runner) {
                w.angularVelocity = 0f
                w.brakeImpulse = 0f
                continue
            }
            val brakeTorque = w.brakeTorque
            if (brakeTorque > 0f) {
                val toLock = abs(w.angularVelocity) * config.inertia / dt
                if (brakeTorque > toLock) {
                    w.angularVelocity = 0f
                    w.brakeImpulse = (brakeTorque - toLock) * dt / config.radius
                } else {
                    w.angularVelocity -= Math.signum(w.angularVelocity) * brakeTorque * dt / config.inertia
                    w.brakeImpulse = 0f
                }
            } else {
                w.brakeImpulse = 0f
            }
        }
        state.previousDt = dt
    }

    /** Wheel spin damping, slip and friction coefficients (`WheelWV::Update`). */
    private fun updateWheel(config: WheelConfig, w: WheelSim, dt: Float) {
        if (config.runner) w.angularVelocity = 0f
        w.angularVelocity *= max(0f, 1f - config.angularDamping * dt)
        w.angle = ((w.angle + w.angularVelocity * dt) % TWO_PI).let { if (it < 0f) it + TWO_PI else it }
        if (!w.contact) {
            w.longitudinalSlip = 0f
            w.lateralSlip = 0f
            w.longitudinalFriction = 0f
            w.lateralFriction = 0f
            return
        }
        updateSlip(config, w)
        val groundFriction = w.groundFriction
        val slipDegrees = Math.toDegrees(w.lateralSlip.toDouble()).toFloat()
        val lateralCurve = max(0f, LinearCurves.value(config.lateralFriction, slipDegrees))
        if (config.runner) {
            w.longitudinalFriction = groundFriction
            w.lateralFriction = lateralCurve * groundFriction
            return
        }
        val longitudinalCurve = max(0f, LinearCurves.value(config.longitudinalFriction, w.longitudinalSlip))
        w.longitudinalFriction = sqrt(longitudinalCurve * groundFriction) * w.surfaceGrip
        val sideGrip = if (config.steerable) 1f else controls.rearGrip
        w.lateralFriction = sqrt(lateralCurve * groundFriction) * w.surfaceGrip * sideGrip
    }

    /** Slip from the wheel's spin and the chassis velocity as they are now. */
    private fun updateSlip(config: WheelConfig, w: WheelSim) {
        val relative = relativeVelocity(w, tmp)
        relative.fma(-w.contactNormal.dot(relative), w.contactNormal)
        val groundSpeed = relative.dot(w.longitudinal)
        w.longitudinalSlip = WheelSlip.longitudinal(w.angularVelocity * config.radius, groundSpeed)
        w.lateralSlip = WheelSlip.lateral(relative, groundSpeed)
    }

    /** Solved implicitly as one linear system: the system is stiff, explicit steps would be unstable. */
    private fun solveDrivetrain(
        vehicle: VehicleComponent,
        state: VehicleSimState,
        dt: Float,
        engineTorque: Float,
        ratio: Float,
        wheels: List<WheelSim>,
        configs: List<WheelConfig>,
        clutchToWheel: List<Float>,
        torqueShare: List<Float>,
    ): Boolean {
        val n = wheels.size + 1
        val engineRow = n - 1
        val a = Array(n) { FloatArray(n) }
        val b = FloatArray(n)
        val count = wheels.size.toFloat()
        val wEngine = state.engineRpm / VehicleDrivetrainModel.ANGULAR_VELOCITY_TO_RPM
        val clutchStrength = if (ratio != 0f) state.transmission.clutchFriction * vehicle.transmission.clutchStrength else 0f
        val dtDivIe = dt / vehicle.engine.inertia
        val impulseScale = if (state.previousDt > 0f) dt / state.previousDt else 0f
        val estimated = FloatArray(wheels.size)
        for (i in wheels.indices) {
            val w = wheels[i]
            val config = configs[i]
            val sR = clutchStrength * clutchToWheel[i]
            val dtSRFDivIw = dt * sR * torqueShare[i] / config.inertia
            for (j in wheels.indices) a[i][j] = dtSRFDivIw * clutchToWheel[j] / count
            a[i][i] += 1f
            a[i][engineRow] = -dtSRFDivIw
            var dtTw = 0f
            if (w.brakeTorque > 0f) {
                val sign = if (w.angularVelocity != 0f) Math.signum(w.angularVelocity) else if (ratio < 0f) -1f else 1f
                dtTw = sign * dt * w.brakeTorque
            }
            if (w.contact) dtTw += impulseScale * w.longitudinalLambda * config.radius
            estimated[i] = dtTw
            b[i] = w.angularVelocity - dtTw / config.inertia
            a[engineRow][i] = -dtDivIe * sR / count
        }
        a[engineRow][engineRow] = 1f + dtDivIe * clutchStrength
        b[engineRow] = wEngine + dtDivIe * engineTorque
        if (!VehicleDrivetrainModel.solveLinear(a, b)) return false
        for (i in wheels.indices) wheels[i].angularVelocity = b[i] + estimated[i] / configs[i].inertia
        state.engineRpm = VehicleDrivetrainModel.clampRpm(vehicle.engine, b[engineRow] * VehicleDrivetrainModel.ANGULAR_VELOCITY_TO_RPM)
        return true
    }

    private fun solveVelocities(vehicle: VehicleComponent, state: VehicleSimState, handle: IRigidBodyHandle, invMass: Float, dt: Float) {
        physics.getGravity().let { gravity.set(it) }
        linear.fma(dt, gravity)
        totalLinear.zero()
        totalAngular.zero()
        VehicleAerodynamics.force(vehicle, linear, rot, dt * invMass, air)
        linear.fma(dt * invMass, air)
        totalLinear.fma(dt, air)
        val down = Vector3f(up).negate()

        for (i in vehicle.wheels.indices) {
            val config = vehicle.wheels[i]
            val w = state.wheels[i]
            if (!w.contact) {
                w.resetLambdas()
                continue
            }
            w.r.set(w.contactPos).sub(center)
            val axis = tmp.set(w.contactNormal).negate()
            if (config.suspensionMaxLength > config.suspensionMinLength) {
                val forcePoint = tmp2.set(config.offset).sub(handle.centerOfMass)
                    .fma(-0.5f * (config.suspensionMinLength + config.suspensionMaxLength), Y).rotate(rot)
                forcePoint.cross(down)
                val configMass = 1f / (invMass + forcePoint.dot(Vector3f(forcePoint).mul(invInertia)))
                val omega = 2f * PI_F * config.suspensionFrequency
                var stiffness = configMass * omega * omega
                var damping = 2f * configMass * config.suspensionDampingRatio * omega
                val cosAngle = max(0.1f, down.dot(axis))
                stiffness /= cosAngle
                damping /= cosAngle
                val c = w.suspensionLength - config.suspensionMaxLength
                val invEffective = inverseEffectiveMass(w.r, axis, invMass)
                if (stiffness > 0f || damping > 0f) {
                    w.softness = 1f / (dt * (damping + dt * stiffness))
                    w.bias = w.antiRollImpulse + dt * stiffness * w.softness * c
                    w.suspensionMass = 1f / (invEffective + w.softness)
                    w.suspensionActive = true
                } else {
                    w.suspensionActive = false
                }
            } else {
                w.suspensionActive = false
            }
            if (!w.suspensionActive) w.suspensionLambda = 0f
            w.bumpStopActive = w.suspensionLength < config.suspensionMinLength
            if (w.bumpStopActive) w.bumpStopMass = 1f / inverseEffectiveMass(w.r, axis, invMass) else w.bumpStopLambda = 0f
            w.longitudinalMass = 1f / inverseEffectiveMass(w.r, tmp.set(w.longitudinal).negate(), invMass)
            w.lateralMass = 1f / inverseEffectiveMass(w.r, tmp.set(w.lateral).negate(), invMass)

            val ratio = if (state.previousSolveDt > 0f) dt / state.previousSolveDt else 1f
            w.suspensionLambda *= ratio
            w.bumpStopLambda *= ratio
            w.lateralLambda *= ratio
            w.longitudinalLambda = 0f
            applyAxis(w.r, tmp.set(w.contactNormal).negate(), w.suspensionLambda + w.bumpStopLambda, invMass)
            applyAxis(w.r, tmp.set(w.lateral).negate(), w.lateralLambda, invMass)
        }
        state.previousSolveDt = dt
        setupPitchRoll(vehicle, dt)

        val iterations = physics.solverIterations.takeIf { it > 0 } ?: DEFAULT_VELOCITY_STEPS
        repeat(iterations) {
            for (i in vehicle.wheels.indices) {
                val w = state.wheels[i]
                if (!w.contact) continue
                val axis = tmp2.set(w.contactNormal).negate()
                if (w.suspensionActive) {
                    val jv = jacobianVelocity(w, axis)
                    val lambda = w.suspensionMass * (jv - (w.softness * w.suspensionLambda + w.bias))
                    val total = max(0f, w.suspensionLambda + lambda)
                    applyAxis(w.r, axis, total - w.suspensionLambda, invMass)
                    w.suspensionLambda = total
                }
                if (w.bumpStopActive) {
                    val lambda = w.bumpStopMass * jacobianVelocity(w, axis)
                    val total = max(0f, w.bumpStopLambda + lambda)
                    applyAxis(w.r, axis, total - w.bumpStopLambda, invMass)
                    w.bumpStopLambda = total
                }
            }
            solveFriction(vehicle, state, invMass)
            if (pitchRollActive) solvePitchRoll()
        }
        applyRollingDrag(vehicle, state, invMass, dt)

        handle.applyImpulse(totalLinear, Vector3f())
        if (totalAngular.lengthSquared() > 0f) handle.applyTorqueImpulse(totalAngular)
    }

    /**
     * The ground's rolling resistance as a speed drag ([RollingDrag], what bodies get on every backend): the chassis's
     * velocity along the ground loses each grounded tyre's share of it. Runners have none.
     */
    private fun applyRollingDrag(vehicle: VehicleComponent, state: VehicleSimState, invMass: Float, dt: Float) {
        rollingDrag.reset()
        for (i in vehicle.wheels.indices) {
            val w = state.wheels[i]
            val resistance = if (vehicle.wheels[i].runner) 0f else w.rollingResistance
            if (w.contact) rollingDrag.addWheel(w.contactNormal, w.contactPointVelocity, resistance)
        }
        val change = rollingDrag.velocityChange(linear, vehicle.wheels.size, dt, tmp)
        linear.add(change)
        totalLinear.fma(1f / invMass, change)
    }

    /**
     * Jolt's pitch/roll limit (`CalculatePitchRollConstraintProperties`): once the chassis's up axis leans more than
     * [VehicleComponent.maxPitchRollAngle] from world up, an angular constraint about `worldUp × chassisUp` stops it
     * leaning further, wheels on the ground or not. π (the default) is off.
     */
    private fun setupPitchRoll(vehicle: VehicleComponent, dt: Float) {
        pitchRollActive = false
        pitchRollLambda = 0f
        val maxAngle = vehicle.maxPitchRollAngle
        val cosAngle = up.y.coerceIn(-1f, 1f)
        if (maxAngle >= PI_F || cosAngle >= cos(maxAngle)) return
        pitchRollAxis.set(Y).cross(up)
        if (pitchRollAxis.lengthSquared() > 1e-12f) {
            pitchRollAxis.normalize()
        } else {
            rot.transform(pitchRollAxis.set(1f, 0f, 0f))
        }
        val invEffective = pitchRollAxis.dot(tmp.set(pitchRollAxis).mul(invInertia))
        if (invEffective > 0f) {
            pitchRollMass = 1f / invEffective
            pitchRollBias = PITCH_ROLL_BAUMGARTE * (acos(cosAngle) - maxAngle) / dt
            pitchRollActive = true
        }
    }

    /** One iteration of the pitch/roll limit: the chassis may only turn back towards world up (lambda >= 0). */
    private fun solvePitchRoll() {
        val lambda = pitchRollMass * (pitchRollAxis.dot(angular) + pitchRollBias)
        val total = max(0f, pitchRollLambda + lambda)
        val delta = total - pitchRollLambda
        pitchRollLambda = total
        if (delta == 0f) return
        val torque = tmp.set(pitchRollAxis).mul(-delta)
        totalAngular.add(torque)
        angular.add(torque.mul(invInertia))
    }

    /** Longitudinal (drive / brake) then lateral tyre impulses (`SolveLongitudinalAndLateralConstraints`). */
    private fun solveFriction(vehicle: VehicleComponent, state: VehicleSimState, invMass: Float) {
        for (i in vehicle.wheels.indices) {
            val w = state.wheels[i]
            if (!w.contact) continue
            val config = vehicle.wheels[i]
            val load = w.suspensionLambda + w.bumpStopLambda
            val maxLongitudinal = w.longitudinalFriction * load
            w.maxLateral = w.lateralFriction * load
            val speed = relativeVelocity(w, pointVel).dot(w.longitudinal)
            val axis = tmp2.set(w.longitudinal).negate()
            if (config.runner) {
                solveAxis(w, axis, w.longitudinalMass, -maxLongitudinal, maxLongitudinal, invMass, longitudinal = true)
            } else if (w.brakeImpulse != 0f) {
                val brake = min(w.brakeImpulse, maxLongitudinal)
                val (lo, hi) = if (speed >= 0f) -brake to 0f else 0f to brake
                solveAxis(w, axis, w.longitudinalMass, lo, hi, invMass, longitudinal = true)
            } else {
                val desired = speed / config.radius
                val linearImpulse = (w.angularVelocity - desired) * config.inertia / config.radius
                val previous = w.longitudinalLambda
                val target = (previous + linearImpulse).coerceIn(-maxLongitudinal, maxLongitudinal)
                solveAxis(w, axis, w.longitudinalMass, target, target, invMass, longitudinal = true)
                w.angularVelocity -= (w.longitudinalLambda - previous) * config.radius / config.inertia
            }
        }
        for (w in state.wheels) {
            if (!w.contact) continue
            solveAxis(w, tmp2.set(w.lateral).negate(), w.lateralMass, -w.maxLateral, w.maxLateral, invMass, longitudinal = false)
        }
    }

    private fun solveAxis(w: WheelSim, axis: Vector3f, mass: Float, lo: Float, hi: Float, invMass: Float, longitudinal: Boolean) {
        val current = if (longitudinal) w.longitudinalLambda else w.lateralLambda
        val lambda = mass * jacobianVelocity(w, axis)
        val total = (current + lambda).coerceIn(lo, hi)
        applyAxis(w.r, axis, total - current, invMass)
        if (longitudinal) w.longitudinalLambda = total else w.lateralLambda = total
    }

    /** `J·v` of an axis constraint at the contact: the chassis point velocity relative to the ground along [axis]. */
    private fun jacobianVelocity(w: WheelSim, axis: Vector3f): Float = relativeVelocity(w, pointVel).dot(axis)

    /** Chassis point velocity at the contact minus the ground's, from the local velocity copy. */
    private fun relativeVelocity(w: WheelSim, out: Vector3f): Vector3f {
        val r = Vector3f(w.contactPos).sub(center)
        return out.set(angular).cross(r).add(linear).sub(w.contactPointVelocity)
    }

    private fun inverseEffectiveMass(r: Vector3f, axis: Vector3f, invMass: Float): Float {
        val rxa = Vector3f(r).cross(axis)
        return invMass + rxa.dot(Vector3f(rxa).mul(invInertia))
    }

    /** Applies the constraint impulse [lambda] along [axis] at [r]: the chassis gets `-lambda · axis` (Jolt's body 1). */
    private fun applyAxis(r: Vector3f, axis: Vector3f, lambda: Float, invMass: Float) {
        if (lambda == 0f) return
        linear.fma(-lambda * invMass, axis)
        val torque = Vector3f(r).cross(axis).mul(-lambda)
        angular.add(Vector3f(torque).mul(invInertia))
        totalLinear.fma(-lambda, axis)
        totalAngular.add(torque)
    }

    private fun readBack(vehicle: VehicleComponent, state: VehicleSimState, dt: Float) {
        val states = vehicle.ensureWheelStates()
        for (i in states.indices) {
            val w = state.wheels[i]
            val out = states[i]
            if (w.contact) updateSlip(vehicle.wheels[i], w)
            out.grounded = w.contact
            if (w.contact) out.contactPoint.set(w.contactPos) else out.contactPoint.zero()
            if (w.contact) out.contactNormal.set(w.contactNormal) else out.contactNormal.zero()
            out.contactSurface = if (w.contact) w.surface else null
            out.sideGrip = if (w.contact) vehicle.wheels[i].peakSideGrip(w.groundFriction) * w.surfaceGrip else 0f
            out.compression = if (w.contact) vehicle.wheels[i].suspensionMaxLength - w.suspensionLength else 0f
            out.steerAngle = -w.steerAngle
            out.load = if (w.contact) (w.suspensionLambda + w.bumpStopLambda) / dt else 0f
            out.angularVelocity = w.angularVelocity
            out.rotationAngle = w.angle
            out.longitudinalSlip = w.longitudinalSlip
            out.lateralSlip = w.lateralSlip
        }
        vehicle.engineRpm = state.engineRpm
        vehicle.currentGear = state.transmission.gear
    }

    private companion object {
        val Y = Vector3f(0f, 1f, 0f)
        const val PI_F = PI.toFloat()
        const val TWO_PI = (2.0 * PI).toFloat()

        /** Jolt's `VehicleCollisionTesterRay` ignores ground steeper than 80°. */
        val COS_MAX_SLOPE = cos(Math.toRadians(80.0)).toFloat()

        /** Friction of ground without a rigid body (`RigidBody3D.friction`'s default). */
        const val DEFAULT_GROUND_FRICTION = 0.5f

        /** Jolt's default velocity steps, for worlds without an iterative solver. */
        const val DEFAULT_VELOCITY_STEPS = 10

        /** Fraction of the pitch/roll overshoot corrected per step (Jolt's default Baumgarte factor). */
        const val PITCH_ROLL_BAUMGARTE = 0.2f
    }
}

private class VehicleSimState(vehicle: VehicleComponent) {
    val wheels = Array(vehicle.wheels.size) { WheelSim() }
    var engineRpm = vehicle.engine.minRpm
    val transmission = TransmissionState()
    var previousDt = 0f
    var previousSolveDt = 0f
}

/** One wheel's simulation state (Jolt's `Wheel` / `WheelWV` and its constraint parts). */
private class WheelSim {
    var steerAngle = 0f
    var angularVelocity = 0f
    var angle = 0f
    var contact = false
    var ground: RigidBody3D? = null
    var groundFriction = 0f
    var rollingResistance = 0f
    var surface: String? = null
    var surfaceGrip = 1f
    var onTerrain = false
    val contactPos = Vector3f()
    val contactNormal = Vector3f()
    val contactPointVelocity = Vector3f()
    val longitudinal = Vector3f()
    val lateral = Vector3f()
    val r = Vector3f()
    var suspensionLength = 0f
    var antiRollImpulse = 0f
    var longitudinalSlip = 0f
    var lateralSlip = 0f
    var longitudinalFriction = 0f
    var lateralFriction = 0f
    var maxLateral = 0f
    var brakeTorque = 0f
    var brakeImpulse = 0f

    var suspensionActive = false
    var softness = 0f
    var bias = 0f
    var suspensionMass = 0f
    var bumpStopActive = false
    var bumpStopMass = 0f
    var longitudinalMass = 0f
    var lateralMass = 0f

    var suspensionLambda = 0f
    var bumpStopLambda = 0f
    var longitudinalLambda = 0f
    var lateralLambda = 0f

    fun resetLambdas() {
        suspensionLambda = 0f
        bumpStopLambda = 0f
        longitudinalLambda = 0f
        lateralLambda = 0f
    }
}

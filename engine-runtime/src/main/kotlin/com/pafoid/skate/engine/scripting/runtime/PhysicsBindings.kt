package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptPhysics
import com.pafoid.skate.engine.scripting.api.ScriptRaycastHit
import com.pafoid.skate.engine.scripting.api.ScriptVehicle
import com.pafoid.skate.engine.scripting.api.ScriptWheel
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * [ScriptPhysics] over the scene's physics queries. [gravity] is read live. Overlap shapes are clamped to a
 * small positive size so a zero or negative extent never reaches the backend. A NaN or infinite input returns no hit
 * (raycast) or no entities (overlapBox) without querying, so it never reaches the Bullet or Jolt query.
 */
class SceneScriptPhysics(
    private val queries: ScenePhysicsQueries,
    /** Given to the entities queries return, so their rigid bodies can teleport. */
    private val env: ScriptFacadeEnv = NoFacadeEnv,
    private val currentGravity: () -> Vector3f,
) : ScriptPhysics {
    override val gravity: Vector3f get() = Vector3f(currentGravity())

    override fun raycast(from: Vector3f, to: Vector3f): Float? =
        if (!from.isFinite() || !to.isFinite()) null
        else queries.raycast(Vector3f(from), Vector3f(to))?.let { it.fraction * from.distance(to) }

    override fun raycastHit(from: Vector3f, to: Vector3f): ScriptRaycastHit? {
        if (!from.isFinite() || !to.isFinite()) return null
        val hit = queries.raycast(Vector3f(from), Vector3f(to)) ?: return null
        return RaycastHitImpl(hit.gameObject?.let { ScriptEntityImpl(it, env) }, Vector3f(hit.point), Vector3f(hit.normal), hit.fraction * from.distance(to))
    }

    override fun overlapBox(center: Vector3f, halfExtents: Vector3f, yawDegrees: Float): List<ScriptEntity> {
        if (!center.isFinite() || !halfExtents.isFinite() || !yawDegrees.isFinite()) return emptyList()
        val half = Vector3f(halfExtents).absolute().max(Vector3f(MIN_EXTENT))
        val rotation = Quaternionf().rotationY(Math.toRadians(yawDegrees.toDouble()).toFloat())
        return queries.overlap(ColliderShape.Box(half), Vector3f(center), rotation).map { ScriptEntityImpl(it, env) }
    }
}

private const val MIN_EXTENT = 0.05f

private class RaycastHitImpl(
    override val entity: ScriptEntity?,
    private val hitPoint: Vector3f,
    private val hitNormal: Vector3f,
    override val distance: Float,
) : ScriptRaycastHit {
    override val point: Vector3f get() = Vector3f(hitPoint)
    override val normal: Vector3f get() = Vector3f(hitNormal)
}

/** [ScriptVehicle] over a [VehicleComponent]; [body] (when present) gives the live pose and velocity. */
internal class VehicleFacade(
    private val vehicle: VehicleComponent,
    private val body: RigidBody3D?,
    private val transform: Transform?,
) : ScriptVehicle {
    override var throttle: Float
        get() = vehicle.throttle
        set(value) { vehicle.throttle = clamp(value, -1f, 1f) }
    override var steering: Float
        get() = vehicle.steering
        set(value) { vehicle.steering = clamp(value, -1f, 1f) }
    override var brake: Float
        get() = vehicle.brake
        set(value) { vehicle.brake = clamp(value, 0f, 1f) }
    override var handBrake: Float
        get() = vehicle.handBrake
        set(value) { vehicle.handBrake = clamp(value, 0f, 1f) }

    override val forward: Vector3f
        get() {
            val rotation = if (body?.rawBody != null) body.getRotation()
            else transform?.rotation?.let {
                Quaternionf().rotationXYZ(Math.toRadians(it.x.toDouble()).toFloat(), Math.toRadians(it.y.toDouble()).toFloat(), Math.toRadians(it.z.toDouble()).toFloat())
            } ?: Quaternionf()
            return Vector3f(0f, 0f, 1f).rotate(rotation)
        }

    override val speed: Float get() = body?.linearVelocity?.dot(forward) ?: 0f

    override val groundedWheels: Int get() = vehicle.wheelStates.count { it.grounded }

    override val wheels: List<ScriptWheel>
        get() = vehicle.wheels.indices.map { i -> WheelSnapshot(vehicle.wheelStates.getOrNull(i)) }

    private fun clamp(v: Float, min: Float, max: Float) = if (v.isFinite()) v.coerceIn(min, max) else 0f
}

/** A copy of one [WheelState] (zero without one), so a script cannot see it change under it. */
private class WheelSnapshot(state: WheelState?) : ScriptWheel {
    override val grounded = state?.grounded ?: false
    override val compression = state?.compression ?: 0f
    override val steerAngle = state?.steerAngle ?: 0f
    override val angularVelocity = state?.angularVelocity ?: 0f
    override val rotationAngle = state?.rotationAngle ?: 0f
    override val load = state?.load ?: 0f
    override val longitudinalSlip = state?.longitudinalSlip ?: 0f
    override val lateralSlip = state?.lateralSlip ?: 0f
    override val contactPoint = state?.takeIf { it.grounded }?.contactPoint?.let(::Vector3f)
    override val contactSurface = state?.takeIf { it.grounded }?.contactSurface
}

internal fun vehicleFacadeOf(go: GameObject): VehicleFacade? =
    go.getComponent<VehicleComponent>()?.let { VehicleFacade(it, go.getComponent<RigidBody3D>(), go.getComponent<Transform>()) }

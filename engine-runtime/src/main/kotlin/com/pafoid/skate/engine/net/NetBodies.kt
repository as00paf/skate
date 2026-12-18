package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The physics side of replicated objects: a peer simulates the objects it has authority over with dynamic bodies,
 * and drives the others as kinematic proxies that follow their replicated Transform (other players still collide
 * with them).
 */
interface NetBodies {
    /** Dynamic body when [simulated], kinematic otherwise. Does nothing to objects without a dynamic body. */
    fun setSimulated(go: GameObject, simulated: Boolean)

    /** Moves the body to its Transform, for the next physics step: proxies every step, owners after a snap. */
    fun place(go: GameObject)

    fun velocity(go: GameObject, linear: Vector3f, angular: Vector3f)

    fun setVelocity(go: GameObject, linear: Vector3f, angular: Vector3f)

    /** No physics (headless tests, objects without bodies). */
    object None : NetBodies {
        override fun setSimulated(go: GameObject, simulated: Boolean) = Unit
        override fun place(go: GameObject) = Unit
        override fun velocity(go: GameObject, linear: Vector3f, angular: Vector3f) = Unit
        override fun setVelocity(go: GameObject, linear: Vector3f, angular: Vector3f) = Unit
    }
}

/**
 * [NetBodies] over [RigidBody3D]: switches the body's kinematic flag at runtime (the body may appear a step after its
 * object, so callers repeat [setSimulated] every step). Bodies declared static or kinematic are left as they are.
 */
object RigidBodyNetBodies : NetBodies {
    private val rotation = Quaternionf()
    private val position = Vector3f()

    override fun setSimulated(go: GameObject, simulated: Boolean) {
        val handle = dynamicBody(go)?.rawBody ?: return
        if (handle.isKinematic == simulated) handle.isKinematic = !simulated
    }

    override fun place(go: GameObject) {
        // The physics system writes a child's pose parent-relative: only top-level objects are placed
        val handle = dynamicBody(go)?.rawBody?.takeIf { !WorldPose.isChild(go) }
        val t = go.getComponent<Transform>()
        if (handle == null || t == null) return
        handle.setLocation(position.set(t.translation))
        val r = t.rotation
        handle.setRotation(rotation.rotationXYZ(r.x.toRadiansF(), r.y.toRadiansF(), r.z.toRadiansF()))
    }

    override fun velocity(go: GameObject, linear: Vector3f, angular: Vector3f) {
        val handle = dynamicBody(go)?.rawBody ?: return
        linear.set(handle.linearVelocity)
        angular.set(handle.angularVelocity)
    }

    override fun setVelocity(go: GameObject, linear: Vector3f, angular: Vector3f) {
        val handle = dynamicBody(go)?.rawBody ?: return
        handle.linearVelocity = Vector3f(linear)
        handle.angularVelocity = Vector3f(angular)
    }

    private fun dynamicBody(go: GameObject): RigidBody3D? =
        go.getComponent<RigidBody3D>()?.takeIf { it.bodyType == BodyType.Dynamic && it.mass > 0f }
}

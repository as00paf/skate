package com.pafoid.skate.engine.physics3d

import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Tells what a body does to a point fixed to it: whoever stands on, hangs from or holds a moving body asks it where
 * that point went. It compares poses, so it does not matter whether the body is simulated, placed or driven. A body
 * that left the world (its component's `rawBody` is null or another one) must not be asked: [follow] null first.
 */
class BodyFollower {
    private val seenLocation = Vector3f()
    private val seenRotation = Quaternionf()
    private val location = Vector3f()
    private val rotation = Quaternionf()

    var body: IRigidBodyHandle? = null
        private set

    /** How far the last [displacement] turned the body, in world space. */
    val turn = Quaternionf()

    /** Follows [body] from the pose it has now; null follows nothing. */
    fun follow(body: IRigidBodyHandle?) {
        this.body = body
        turn.identity()
        body?.getLocation(seenLocation)
        body?.getRotation(seenRotation)
    }

    /**
     * How far [point] (world space, where it was at the last call) went with the body since the last call, in metres.
     * [ahead] seconds adds what the body's velocity will do in a step of that length, and the next call then counts
     * from there, so a caller that moves before the step ends it in the same place as the body.
     */
    fun displacement(point: Vector3f, out: Vector3f, ahead: Float = 0f): Vector3f {
        val body = body ?: return out.zero().also { turn.identity() }
        body.getLocation(location)
        body.getRotation(rotation)
        if (ahead > 0f && body.movesByVelocity) body.advancePose(location, rotation, ahead)
        rotation.mul(seenRotation.conjugate(), turn).normalize()
        out.set(point).sub(seenLocation).rotate(turn).add(location).sub(point)
        seenLocation.set(location)
        seenRotation.set(rotation)
        return out
    }
}

/** Moves the pose [location], [rotation] by this body's velocities, about its centre of mass, for [dt] seconds. */
internal fun IRigidBodyHandle.advancePose(location: Vector3f, rotation: Quaternionf, dt: Float) {
    location.fma(dt, linearVelocity)
    val spin = angularVelocity
    val speed = spin.length()
    if (speed <= 0f) return
    location.add(Vector3f(centerOfMass).rotate(rotation))
    Quaternionf().rotationAxis(speed * dt, spin.div(speed)).mul(rotation, rotation).normalize()
    location.sub(Vector3f(centerOfMass).rotate(rotation))
}

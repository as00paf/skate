package com.pafoid.skate.engine.physics3d

import kotlin.math.max

/** A surface's response at one contact point (PHY-46): what [ContactSurfaces.lookup] fills. */
class ContactSurface {
    /** Coulomb friction of the surface; the contact's friction is this times the other body's friction. */
    var friction = 0f

    /** Fraction of speed a body touching the surface loses per second ([RollingDrag]). */
    var rollingResistance = 0f
}

/**
 * Per-contact surface lookup (PHY-46, REN-44 Q6). Contacts with a body whose handle has
 * [IRigidBodyHandle.usesContactSurfaces] (terrain chunks) ask it for the surface at the contact point: the contact's
 * friction becomes the other body's friction × the surface's, and the other body loses speed to the surface's rolling
 * resistance. Returning false keeps the surface body's own friction and no drag.
 *
 * Called while the world steps: on the stepping thread, or on Jolt's worker threads one call at a time.
 */
fun interface ContactSurfaces {
    fun lookup(x: Float, y: Float, z: Float, out: ContactSurface): Boolean
}

/** Rolling resistance as a speed drag, the same on every backend (Jolt has no rolling friction). */
object RollingDrag {
    /** What a body's linear and angular velocity are multiplied by after a step of [dt] on a surface of [resistance]. */
    fun factor(resistance: Float, dt: Float): Float = max(0f, 1f - resistance * dt)
}

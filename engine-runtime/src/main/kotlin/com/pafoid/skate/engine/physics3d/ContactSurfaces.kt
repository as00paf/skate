package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f
import kotlin.math.max

/** A surface's response at one contact point: what [ContactSurfaces.lookup] fills. */
class ContactSurface {
    /** Coulomb friction of the surface; the contact's friction is this times the other body's friction. */
    var friction = 0f

    /** Fraction of speed a body touching the surface loses per second ([RollingDrag]). */
    var rollingResistance = 0f

    /** Id of the surface (a `SurfaceType` id, for wheel read-backs and audio); null: unknown. */
    var surface: String? = null
}

/**
 * The contact's friction becomes the other body's friction × the surface's. Called on the stepping thread or on Jolt's
 * workers, one call at a time.
 */
fun interface ContactSurfaces {
    fun lookup(x: Float, y: Float, z: Float, out: ContactSurface): Boolean

    /** Surface id of [gameObject] at a contact on it (its mesh material's surface); null: unknown. */
    fun surfaceOf(gameObject: GameObject, x: Float, y: Float, z: Float): String? = null
}

/**
 * Surface id under a wheel touching [ground] at [point], the same on every backend: a body's from
 * [ContactSurfaces.surfaceOf], terrain's (no GameObject) from [ContactSurfaces.lookup], as its friction is.
 */
internal fun ContactSurfaces?.wheelSurface(ground: GameObject?, point: Vector3f, scratch: ContactSurface): String? {
    val surfaces = this ?: return null
    return when {
        ground != null -> surfaces.surfaceOf(ground, point.x, point.y, point.z)
        else -> {
            scratch.surface = null
            if (surfaces.lookup(point.x, point.y, point.z, scratch)) scratch.surface else null
        }
    }
}

/** Rolling resistance as a speed drag, the same on every backend (Jolt has no rolling friction). */
object RollingDrag {
    /** What a body's linear and angular velocity are multiplied by after a step of [dt] on a surface of [resistance]. */
    fun factor(resistance: Float, dt: Float): Float = max(0f, 1f - resistance * dt)
}

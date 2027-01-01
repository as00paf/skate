package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import kotlin.math.max
import kotlin.math.sqrt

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

/** The surface a wheel of a vehicle with `surfaceGrip` follows; null: unknown, the ground's own friction only. */
/** The most sideways grip this tyre's curve gives on ground of [groundFriction], combined as the solvers do. */
internal fun WheelConfig.peakSideGrip(groundFriction: Float): Float =
    sqrt((lateralFriction.maxOfOrNull { it.y } ?: 0f).coerceAtLeast(0f) * groundFriction)

internal fun wheelSurfaceType(id: String?): SurfaceType? = id?.let { SurfaceTypes.find(it) }

/** Rolling resistance as a speed drag, the same on every backend (Jolt has no rolling friction). */
object RollingDrag {
    /** What a body's linear and angular velocity are multiplied by after a step of [dt] on a surface of [resistance]. */
    fun factor(resistance: Float, dt: Float): Float = max(0f, 1f - resistance * dt)
}

/** The ground under a vehicle's wheels in one step, for the rolling resistance they give the chassis. */
internal class VehicleRollingDrag {
    private val normal = Vector3f()
    private val groundVelocity = Vector3f()
    private var resistance = 0f
    private var grounded = 0

    fun reset() {
        normal.zero()
        groundVelocity.zero()
        resistance = 0f
        grounded = 0
    }

    fun addWheel(contactNormal: Vector3f, contactVelocity: Vector3f, rollingResistance: Float) {
        grounded++
        normal.add(contactNormal)
        groundVelocity.add(contactVelocity)
        resistance += rollingResistance
    }

    /**
     * Velocity a chassis moving at [velocity] on [wheelCount] wheels gains in [dt]: its speed along the ground loses
     * each grounded wheel's share of the resistance ([RollingDrag]). Zero without any.
     */
    fun velocityChange(velocity: Vector3f, wheelCount: Int, dt: Float, out: Vector3f): Vector3f {
        out.zero()
        if (grounded == 0 || resistance <= 0f) return out
        val k = RollingDrag.factor(resistance / wheelCount, dt)
        normal.normalize()
        out.set(groundVelocity).mul(-1f / grounded).add(velocity)
        return out.fma(-out.dot(normal), normal).mul(k - 1f)
    }
}

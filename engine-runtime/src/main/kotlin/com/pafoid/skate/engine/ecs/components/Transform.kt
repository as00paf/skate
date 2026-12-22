package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.utils.EulerMath
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toDegreesF
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f
import org.joml.Vector3fc
import java.util.*
import kotlin.math.asin

@Serializable
data class Transform(
    /** Local position in metres. */
    @Contextual val translation: Vector3f = Vector3f(),
    @Contextual val scale: Vector3f = Vector3f(1f, 1f, 1f),
    /**
     * Local Euler XYZ rotation in degrees (X pitch, Y yaw, Z roll; R = Rx·Ry·Rz): the view of [orientation] that the
     * inspector shows and scenes save. Writing it in place still works: the next [orientation] read rebuilds the
     * quaternion from it. Engine code that has a quaternion uses [setOrientation] instead of writing Euler angles.
     */
    @Contextual val rotation: Vector3f = Vector3f()
): Component() {
    @Transient
    private val q = Quaternionf()

    @Transient
    private val syncedEuler = Vector3f(Float.NaN)

    /**
     * Local rotation as a quaternion: what the matrices, physics, animation and networking use. If [rotation] was
     * written in place since the last sync, it is rebuilt from it first (last write wins). Same thread contract as
     * [localMatrix]: the Transform belongs to its scene's thread.
     */
    val orientation: Quaternionfc
        get() {
            syncFromEuler()
            return q
        }

    @Transient
    private val initialTranslation = Vector3f(translation)
    @Transient
    private val initialScale = Vector3f(scale)
    @Transient
    private val initialRotation = Vector3f(rotation)

    @Transient
    val localMatrix: Matrix4f = Matrix4f()

    @Transient
    val worldMatrix: Matrix4f = Matrix4f()

    @Transient
    internal var cachedParentObject: GameObject? = null

    @Transient
    internal var cachedParentTransform: Transform? = null

    @Transient
    internal var cachedParentIndex: Int = -1

    @Transient
    internal var cachedParentVersion: Long = -1L

    /**
     * Sets [orientation] to [rotation] normalized, and [Transform.rotation] to its Euler degrees closest to the current
     * ones. With [eulerHint], restores a pose saved together instead: [Transform.rotation] = [eulerHint] exactly, with
     * no Euler conversion either way; [eulerHint] must be the value [Transform.rotation] had when [orientation] was
     * [rotation].
     */
    fun setOrientation(rotation: Quaternionfc, eulerHint: Vector3fc? = null): Transform {
        q.set(rotation).normalize()
        if (eulerHint == null) {
            EulerMath.closestEulerDegrees(q, this.rotation, this.rotation)
        } else {
            this.rotation.set(eulerHint)
        }
        syncedEuler.set(this.rotation)
        return this
    }

    /** Rotates by [rotation] around the local axes: orientation = orientation · rotation. */
    fun rotate(rotation: Quaternionfc): Transform {
        syncFromEuler()
        return setOrientation(q.mul(rotation))
    }

    /** Rotates by [rotation] around the parent's axes: orientation = rotation · orientation. */
    fun rotateWorld(rotation: Quaternionfc): Transform {
        syncFromEuler()
        return setOrientation(q.premul(rotation))
    }

    /** Sets the Euler XYZ degrees; the same as `rotation.set(x, y, z)`, with the quaternion rebuilt now. */
    fun setEulerDegrees(x: Float, y: Float, z: Float): Transform {
        rotation.set(x, y, z)
        syncFromEuler(force = true)
        return this
    }

    override fun reset() {
        super.reset()
        translation.set(initialTranslation)
        scale.set(initialScale)
        rotation.set(initialRotation)
        syncFromEuler(force = true)
    }

    /** Copies the pose of [from] exactly: its quaternion is copied, not rebuilt from its Euler angles. */
    fun copyFrom(from: Transform) {
        this.translation.set(from.translation)
        this.scale.set(from.scale)
        this.q.set(from.orientation)
        this.rotation.set(from.rotation)
        this.syncedEuler.set(from.syncedEuler)
    }

    /**
     * Aims a camera at [translation] at [target] with no roll, in the convention of the CameraManager view matrix:
     * [orientation] maps the view direction to −Z, and +pitch looks down. Looking straight along [up], the yaw is 0.
     * Does nothing when [target] is at [translation].
     */
    fun lookAt(target: Vector3fc, up: Vector3fc = WORLD_UP) {
        val dir = Vector3f(target).sub(translation)
        if (dir.lengthSquared() == 0f) return
        dir.normalize()
        if (Vector3f(dir).cross(up).lengthSquared() < PARALLEL_EPSILON) {
            setEulerDegrees(asin(-dir.y.coerceIn(-1f, 1f)).toDegreesF(), 0f, 0f)
            return
        }
        setOrientation(Quaternionf().lookAlong(dir, up))
    }

    private fun syncFromEuler(force: Boolean = false) {
        val edited = rotation.x != syncedEuler.x || rotation.y != syncedEuler.y || rotation.z != syncedEuler.z
        if (force || edited) {
            EulerMath.quatFromEulerDegrees(rotation, q)
            syncedEuler.set(rotation)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (other == null) return false
        if (other !is Transform) return false

        return other.translation == this.translation && other.scale == this.scale && other.rotation == this.rotation
    }

    override fun hashCode(): Int {
        return Objects.hash(translation, scale, rotation)
    }
}

private const val PARALLEL_EPSILON = 1e-10f
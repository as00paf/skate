package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.utils.toDegreesF
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.*
import kotlin.math.asin
import kotlin.math.atan2

@Serializable
data class Transform(
    /** Local position in metres. */
    @Contextual val translation: Vector3f = Vector3f(),
    /** Local scale factors (unitless). */
    @Contextual val scale: Vector3f = Vector3f(1f, 1f, 1f),
    /** Local Euler rotation in degrees (X pitch, Y yaw, Z roll). */
    @Contextual val rotation: Vector3f = Vector3f()
): Component() {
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

    /** The parent object [cachedParentTransform] was looked up on; see `TransformSystem.parentTransformOf`. */
    @Transient
    internal var cachedParentObject: GameObject? = null

    /** The parent's [Transform] from the last lookup, at [cachedParentIndex] in the parent's components. */
    @Transient
    internal var cachedParentTransform: Transform? = null

    @Transient
    internal var cachedParentIndex: Int = -1

    /** `EcsChanges.version` when the cache was filled. */
    @Transient
    internal var cachedParentVersion: Long = -1L

    override fun reset() {
        super.reset()
        translation.set(initialTranslation)
        scale.set(initialScale)
        rotation.set(initialRotation)
    }

    fun copyFrom(from: Transform) {
        this.translation.set(from.translation)
        this.scale.set(from.scale)
        this.rotation.set(from.rotation)
    }

    fun lookAt(target: Vector3f) {
        val dir = Vector3f(target).sub(translation).normalize()
        rotation.x = asin(-dir.y).toDegreesF()
        rotation.y = atan2(dir.x, -dir.z).toDegreesF()
        rotation.z = 0f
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
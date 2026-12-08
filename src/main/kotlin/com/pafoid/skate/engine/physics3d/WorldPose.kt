package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toDegreesF
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * An object's pose in world space (PHY-49): its [Transform] composed with every parent's, read straight from the
 * translation, Euler rotation (XYZ degrees) and scale fields, so it is right before `worldMatrix` is computed. For a
 * top-level object it equals the Transform. Scale composes per axis, which is exact unless a parent with a
 * non-uniform scale is also rotated (a shear no body can take).
 */
class WorldPose {
    val position = Vector3f()
    val rotation = Quaternionf()
    val scale = Vector3f(1f)

    fun set(other: WorldPose): WorldPose = apply {
        position.set(other.position); rotation.set(other.rotation); scale.set(other.scale)
    }

    /** This pose followed by [t]'s local one: what [t] is in world space when this is its parent's pose. */
    fun then(t: Transform): WorldPose = apply {
        position.add(Vector3f(t.translation).mul(scale).rotate(rotation))
        rotation.mul(localRotation(t)).normalize()
        scale.mul(t.scale)
    }

    fun matches(other: WorldPose, epsilon: Float = 1e-5f): Boolean =
        position.distance(other.position) <= epsilon && rotation.equals(other.rotation, epsilon) && scale.distance(other.scale) <= epsilon

    fun scaleMatches(other: WorldPose, epsilon: Float = 1e-5f): Boolean = scale.distance(other.scale) <= epsilon

    companion object {
        /** [go]'s pose in world space. */
        fun of(go: GameObject, out: WorldPose = WorldPose()): WorldPose {
            parentOf(go, out)
            go.getComponent<Transform>()?.let { out.then(it) }
            return out
        }

        /** The world pose [go]'s Transform is relative to: its parents' composed pose (identity for a top-level object). */
        fun parentOf(go: GameObject, out: WorldPose = WorldPose()): WorldPose {
            out.position.zero(); out.rotation.identity(); out.scale.set(1f)
            val chain = generateSequence(go.parent) { it.parent }.takeWhile { it !is Scene }.toList()
            for (parent in chain.asReversed()) parent.getComponent<Transform>()?.let { out.then(it) }
            return out
        }

        /** True when [go] has a parent object below the scene (so its Transform is not its world pose). */
        fun isChild(go: GameObject): Boolean = go.parent.let { it != null && it !is Scene }

        fun localRotation(t: Transform): Quaternionf =
            Quaternionf().rotationXYZ(t.rotation.x.toRadiansF(), t.rotation.y.toRadiansF(), t.rotation.z.toRadiansF())

        /** Writes the world [position] and [rotation] into [t] as values relative to [parent]. */
        fun writeLocal(t: Transform, parent: WorldPose, position: Vector3f, rotation: Quaternionf) {
            val inverse = Quaternionf(parent.rotation).conjugate()
            Vector3f(position).sub(parent.position).rotate(inverse).div(parent.scale).let { t.translation.set(it) }
            val euler = Quaternionf(inverse).mul(rotation).normalize().getEulerAnglesXYZ(Vector3f())
            t.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
        }
    }
}

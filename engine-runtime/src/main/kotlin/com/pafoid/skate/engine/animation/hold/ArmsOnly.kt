package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import org.joml.Vector3f

/** Behind the shoulders, metres: out of a view that looks from the eyes. */
private const val BEHIND = 0.3f

/** Draws only the arms of a body, whatever its mesh parts: the skin of every other bone shrinks to a point. */
object ArmsOnly {
    /** To call after each time the skin matrices are built; does nothing on a skeleton without humanoid arms. */
    fun hideRest(skeleton: SkeletonComponent) {
        val rig = ArmsRig.of(skeleton.pose.skeleton) ?: return
        val point = Vector3f(rig.restShoulders).sub(0f, 0f, BEHIND * rig.scale)
        skeleton.matrixPalette.forEachIndexed { bone, matrix ->
            if (bone !in rig.armBones) matrix.translation(point).scale(0f)
        }
        skeleton.markPaletteDirty()
    }
}

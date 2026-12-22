package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.utils.EulerMath
import com.pafoid.skate.engine.utils.SkeletonMath
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f

/** Character's local space; [rotation] goes to `Transform.setOrientation`. */
data class IkTargetPlacement(val translation: Vector3f, val rotation: Quaternionfc) {
    /** The Euler view of [rotation], as a Transform's X, Y, Z degrees. */
    val rotationDegrees: Vector3f get() = EulerMath.eulerDegrees(rotation)
}

/** Metres. */
const val LOOK_TARGET_DISTANCE = 1f

/**
 * A LIMB target sits on the chain's end bone with its rotation, so the limb does not move when the chain takes it; a
 * LOOK target sits [LOOK_TARGET_DISTANCE] along the bone's look axis. Null when the bones are not on the rig.
 */
fun placeIkTarget(def: IkChainDef, pose: SkeletonPose): IkTargetPlacement? {
    val bones = IkChains.resolve(def, pose.skeleton) as? ResolvedChain.Bones ?: return null
    val end = pose.skeleton.getBoneByName(bones.names.last()) ?: return null
    val globals = Array(pose.localTransforms.size) { Matrix4f() }
    SkeletonMath.computeGlobalTransforms(pose.skeleton.rootBone, pose.localTransforms, globals)
    val model = globals.getOrNull(end.index) ?: return null
    val rotation = model.getNormalizedRotation(Quaternionf())
    val position = model.getTranslation(Vector3f())
    if (def.kind == IkChainKind.LOOK) {
        val axis = IkChains.lookAxisOnBone(def, pose.skeleton, end.index).normalize()
        position.add(rotation.transform(axis).mul(LOOK_TARGET_DISTANCE))
    }
    return IkTargetPlacement(position, rotation)
}

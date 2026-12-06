package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.utils.SkeletonMath
import com.pafoid.skate.engine.utils.toDegreesF
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** Where a new target for a chain goes, in the character's local space: [rotationDegrees] as a Transform's X, Y, Z. */
data class IkTargetPlacement(val translation: Vector3f, val rotationDegrees: Vector3f)

/** How far in front of the turning bone a new LOOK target goes, in metres. */
const val LOOK_TARGET_DISTANCE = 1f

/**
 * "Create target here" (ANI-28 §5): a LIMB target sits on the chain's end bone with its rotation, so the limb does not
 * move when the chain takes it; a LOOK target sits [LOOK_TARGET_DISTANCE] along the bone's look axis. Null when the
 * chain's bones are not on [pose]'s rig. Reads the pose's local transforms; the pose is not changed.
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
        position.add(rotation.transform(Vector3f(def.axis).normalize()).mul(LOOK_TARGET_DISTANCE))
    }
    val euler = rotation.getEulerAnglesXYZ(Vector3f())
    return IkTargetPlacement(position, Vector3f(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF()))
}

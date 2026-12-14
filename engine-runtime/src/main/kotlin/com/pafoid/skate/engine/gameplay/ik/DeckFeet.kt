package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Feet stand on spots of the deck whatever the clip does (an ollie, a push, a landing). The board's long axis is Z with
 * the nose toward +Z and its top is +Y, as in `Skateboard`.
 */
object DeckFeet {
    /** When the mount has these sockets, each foot stands on its socket instead of the `FootIkComponent` deck fields. */
    const val FRONT_FOOT_SOCKET = "front foot"
    const val BACK_FOOT_SOCKET = "back foot"

    /** The trick [spin] (the board's own turn in its frame) is removed unless [followSpin]. */
    fun frame(board: Matrix4f, spin: Quaternionf?, followSpin: Boolean, out: Quaternionf = Quaternionf()): Quaternionf {
        board.getUnnormalizedRotation(out).normalize()
        if (!followSpin && spin != null) out.mul(Quaternionf(spin).invert())
        return out
    }

    /** [along] is meters from the deck's centre toward the nose; the bone sits [ankleHeight] above the deck top. */
    fun footGoal(board: Matrix4f, frame: Quaternionf, along: Float, deckHeight: Float, ankleHeight: Float, out: Vector3f = Vector3f()): Vector3f =
        frame.transform(Vector3f(0f, deckHeight + ankleHeight, along), out).add(board.getTranslation(Vector3f()))

    /**
     * The socket's offset in the board's own frame is placed in [frame], so a shuvit turns the board under the feet as
     * with [footGoal]. The bone sits [ankleHeight] above the socket along the deck's up axis.
     */
    fun socketGoal(board: Matrix4f, frame: Quaternionf, socket: Vector3f, ankleHeight: Float, out: Vector3f = Vector3f()): Vector3f {
        val origin = board.getTranslation(Vector3f())
        val boardRotation = board.getUnnormalizedRotation(Quaternionf()).normalize()
        val local = boardRotation.transformInverse(Vector3f(socket).sub(origin))
        local.y += ankleHeight
        return frame.transform(local, out).add(origin)
    }

    /** Bind pose; 0 when the rig has no such bone. */
    fun ankleHeight(skeleton: Skeleton, bone: String): Float {
        val index = skeleton.getBoneByName(bone)?.index ?: return 0f
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        skeleton.getAllBones().forEach { if (it.index in locals.indices) locals[it.index].set(it.bindLocalTransform) }
        val parents = IkPass.parentsOf(skeleton)
        return IkSolvers.globalOf(parents, locals, index).getTranslation(Vector3f()).y
    }
}

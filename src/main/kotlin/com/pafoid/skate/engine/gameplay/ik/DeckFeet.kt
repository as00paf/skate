package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The math of the deck lock (ANI-41): while a character rides a board, each foot is placed on a spot of the deck, so
 * the feet stay on it whatever the clip does (an ollie's jump clip, a push, a landing). Pure: board pose in, goals out.
 * The board's long axis is Z with the nose toward +Z and its top is +Y, as in `Skateboard`.
 */
object DeckFeet {
    /**
     * Names of the board's foot sockets (`IkTarget` children, GPL-39): when the mount has them, the deck lock stands
     * each foot on its socket instead of the `FootIkComponent` deck fields (ANI-44).
     */
    const val FRONT_FOOT_SOCKET = "front foot"
    const val BACK_FOOT_SOCKET = "back foot"

    /**
     * The board's frame as a world rotation: [board]'s rotation, without the trick [spin] (the board's own turn in
     * its frame, `MountRiderComponent.mountSpin`) unless [followSpin].
     */
    fun frame(board: Matrix4f, spin: Quaternionf?, followSpin: Boolean, out: Quaternionf = Quaternionf()): Quaternionf {
        board.getUnnormalizedRotation(out).normalize()
        if (!followSpin && spin != null) out.mul(Quaternionf(spin).invert())
        return out
    }

    /**
     * World position of a foot bone standing on the deck at [along] meters from its centre (+ toward the nose), with
     * the sole on the deck top ([deckHeight] above the board origin) and the bone [ankleHeight] above the sole.
     */
    fun footGoal(board: Matrix4f, frame: Quaternionf, along: Float, deckHeight: Float, ankleHeight: Float, out: Vector3f = Vector3f()): Vector3f =
        frame.transform(Vector3f(0f, deckHeight + ankleHeight, along), out).add(board.getTranslation(Vector3f()))

    /**
     * World position of a foot bone standing on the socket at world position [socket] (ANI-44): the socket's offset
     * in the board's own frame (with its trick spin) is placed in [frame] (spin removed unless the feet follow it), so
     * a shuvit turns the board under the feet as with [footGoal]. The bone sits [ankleHeight] above the socket along
     * the deck's up axis.
     */
    fun socketGoal(board: Matrix4f, frame: Quaternionf, socket: Vector3f, ankleHeight: Float, out: Vector3f = Vector3f()): Vector3f {
        val origin = board.getTranslation(Vector3f())
        val boardRotation = board.getUnnormalizedRotation(Quaternionf()).normalize()
        val local = boardRotation.transformInverse(Vector3f(socket).sub(origin))
        local.y += ankleHeight
        return frame.transform(local, out).add(origin)
    }

    /** Height of [bone] above the model origin in the bind pose (0 when the rig has no such bone). */
    fun ankleHeight(skeleton: Skeleton, bone: String): Float {
        val index = skeleton.getBoneByName(bone)?.index ?: return 0f
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        skeleton.getAllBones().forEach { if (it.index in locals.indices) locals[it.index].set(it.bindLocalTransform) }
        val parents = IkPass.parentsOf(skeleton)
        return IkSolvers.globalOf(parents, locals, index).getTranslation(Vector3f()).y
    }
}

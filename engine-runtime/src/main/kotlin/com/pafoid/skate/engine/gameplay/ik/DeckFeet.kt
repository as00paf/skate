package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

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

    /** Raises [goal] off the deck along its up axis by [lift] and moves it [side] meters along its right axis. */
    fun lift(frame: Quaternionf, lift: Float, side: Float, goal: Vector3f): Vector3f {
        if (lift == 0f && side == 0f) return goal
        return goal.add(frame.transform(Vector3f(side, lift, 0f)))
    }

    /**
     * +1 when the rider's toes point to the board's right (+X), -1 to its left. A rider facing along the board stands
     * as its stance would: with the left foot forward, facing the board's left.
     */
    fun toeSide(riderForward: Vector3f, boardRight: Vector3f, leftFootForward: Boolean): Float {
        val facing = riderForward.dot(boardRight)
        if (abs(facing) >= SIDEWAYS) return if (facing > 0f) 1f else -1f
        return if (leftFootForward) -1f else 1f
    }

    /** Bind pose; 0 when the rig has no such bone. */
    fun ankleHeight(skeleton: Skeleton, bone: String): Float =
        bindPose(skeleton, bone)?.getTranslation(Vector3f())?.y ?: 0f

    /** The way up from the sole in the foot [bone]'s own frame: in the bind pose the sole lies flat. */
    fun soleUp(skeleton: Skeleton, bone: String): Vector3f? =
        bindPose(skeleton, bone)?.getUnnormalizedRotation(Quaternionf())?.normalize()
            ?.transformInverse(Vector3f(WORLD_UP))

    internal fun bindPose(skeleton: Skeleton, bone: String): Matrix4f? {
        val index = skeleton.getBoneByName(bone)?.index ?: return null
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        skeleton.getAllBones().forEach { if (it.index in locals.indices) locals[it.index].set(it.bindLocalTransform) }
        val parents = IkPass.parentsOf(skeleton)
        return IkSolvers.globalOf(parents, locals, index)
    }
}

/** cos 72°: a rider turned this far from the board's long axis faces one of its sides. */
private const val SIDEWAYS = 0.3f

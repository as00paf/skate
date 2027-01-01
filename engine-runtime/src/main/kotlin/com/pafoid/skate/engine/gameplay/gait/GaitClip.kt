package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.ceil
import kotlin.math.exp

/** Poses of a looping clip in which its keys are evenly spread, without the jerks between the clip's own keys. */
internal class GaitClip(val clip: Animation, val skeleton: Skeleton) {
    val parents: IntArray = IkPass.parentsOf(skeleton)

    /** By key and bone. */
    val locals: List<Array<Matrix4f>>

    init {
        val bones = skeleton.getAllBones()
        val before = bones.map { Matrix4f(it.localTransform) }
        val sampled = List(KEYS) { key ->
            clip.update(clip.duration * key / KEYS, skeleton)
            Array(skeleton.boneCount) { Matrix4f(skeleton.bones[it]?.localTransform ?: Matrix4f()) }
        }
        bones.forEachIndexed { i, bone -> bone.localTransform.set(before[i]) }
        locals = smoothed(sampled)
    }

    fun isUnder(bone: Int, above: Int): Boolean =
        generateSequence(bone) { parents[it] }.takeWhile { it >= 0 }.any { it == above }

    private fun smoothed(sampled: List<Array<Matrix4f>>): List<Array<Matrix4f>> {
        val weights = bell(SMOOTH_SECONDS / clip.duration * KEYS)
        val moves = sampled.map { pose -> Array(pose.size) { pose[it].getTranslation(Vector3f()) } }
        val turns = sampled.map { pose -> Array(pose.size) { pose[it].getNormalizedRotation(Quaternionf()) } }
        val scale = Vector3f()
        return List(KEYS) { key ->
            Array(skeleton.boneCount) { bone ->
                val move = Vector3f()
                val turn = Quaternionf(0f, 0f, 0f, 0f)
                weights.forEachIndexed { i, weight ->
                    val near = Math.floorMod(key + i - weights.size / 2, KEYS)
                    move.fma(weight, moves[near][bone])
                    val other = turns[near][bone]
                    val sign = if (other.dot(turns[key][bone]) < 0f) -weight else weight
                    turn.set(
                        turn.x + other.x * sign, turn.y + other.y * sign, turn.z + other.z * sign,
                        turn.w + other.w * sign,
                    )
                }
                Matrix4f().translationRotateScale(move, turn.normalize(), sampled[key][bone].getScale(scale))
            }
        }
    }

    companion object {
        const val KEYS = 128

        /** Half a frame of a 30 fps clip. */
        private const val SMOOTH_SECONDS = 1f / 60f
    }
}

/** Gaussian weights with a sum of 1; [width] is in keys. */
internal fun bell(width: Float): FloatArray {
    val reach = ceil(width * BELL_REACH).toInt()
    val weights = FloatArray(2 * reach + 1) { i ->
        val off = if (width > 0f) (i - reach) / width else 0f
        exp(-off * off / 2f)
    }
    val sum = weights.sum()
    return FloatArray(weights.size) { weights[it] / sum }
}

/** The values go round: the last is beside the first. */
internal fun smoothedRound(values: FloatArray, width: Float): FloatArray {
    val weights = bell(width)
    return FloatArray(values.size) { at ->
        var sum = 0f
        for (i in weights.indices) sum += weights[i] * values[Math.floorMod(at + i - weights.size / 2, values.size)]
        sum
    }
}

private const val BELL_REACH = 3f

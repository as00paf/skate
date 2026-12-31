package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.BoneMirrorUtil
import org.joml.Matrix4f

/**
 * Swaps a pose left and right. Model X is the character's side axis. The mirror is computed in model space, so it does
 * not assume the two sides have mirrored local axes: `G'(b) = S·G(m)·S·C(b)`, where `S` reflects X and
 * `C(b) = (S·R(m)·S)⁻¹·R(b)` maps the rest pose of one side onto the other.
 */
internal class RigMirror(private val rig: ClipRig) {
    private val mirroredNames = Array(rig.boneCount) { BoneMirrorUtil.getMirroredBoneName(rig.names[it]) }

    /** Itself for a bone in the middle, or one without a twin. */
    val twin = IntArray(rig.boneCount) { i -> rig.names.indexOf(mirroredNames[i]).takeIf { it >= 0 } ?: i }

    /** A side bone without a twin keeps its own local motion, so it stays attached to its mirrored parent. */
    val unpaired = BooleanArray(rig.boneCount) { i -> mirroredNames[i] != rig.names[i] && twin[i] == i }

    private val flip = Matrix4f().scaling(-1f, 1f, 1f)
    private val correction = Array(rig.boneCount) { IkSolvers.globalOf(rig.parents, rig.bindLocals, it) }.let { rest ->
        Array(rig.boneCount) { b -> Matrix4f(flip).mul(rest[twin[b]]).mul(flip).invert().mul(rest[b]) }
    }
    private val parentsFirst = (0 until rig.boneCount).sortedBy { bone ->
        generateSequence(bone) { rig.parents[it] }.takeWhile { it >= 0 }.count()
    }
    private val globals = Array(rig.boneCount) { Matrix4f() }
    private val mirrored = Array(rig.boneCount) { Matrix4f() }

    /** [out] may not be [locals]. */
    fun apply(locals: Array<Matrix4f>, out: Array<Matrix4f>) {
        for (b in parentsFirst) {
            val p = rig.parents[b]
            if (p < 0) globals[b].set(locals[b]) else globals[p].mul(locals[b], globals[b])
        }
        for (b in parentsFirst) {
            val p = rig.parents[b]
            flip.mul(globals[twin[b]], mirrored[b]).mul(flip).mul(correction[b])
            when {
                unpaired[b] -> out[b].set(locals[b])
                p < 0 -> out[b].set(mirrored[b])
                else -> mirrored[p].invert(out[b]).mul(mirrored[b])
            }
        }
    }
}

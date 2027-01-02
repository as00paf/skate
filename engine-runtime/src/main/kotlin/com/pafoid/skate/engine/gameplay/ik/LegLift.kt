package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** One leg's [FootLift] on a pose. */
internal class LegLift(private val skeleton: Skeleton, leg: LegIk) {
    private val sole = Sole(skeleton, leg)
    private val bones = intArrayOf(sole.root, sole.mid, sole.end)
    private val clip = Array(bones.size) { Matrix4f() }
    private val lifted = Array(bones.size) { Matrix4f() }
    private var applied = false
    val lift = FootLift()

    /** Takes the last lift back when the animation left the pose as it was (paused, or updated less often). */
    fun undo(locals: Array<Matrix4f>) {
        if (applied && bones.indices.all { locals[bones[it]] == lifted[it] }) {
            bones.forEachIndexed { i, bone -> locals[bone].set(clip[i]) }
        }
        applied = false
    }

    /** True when it changed [locals]. Without a [setting] the last lift only fades out. */
    fun apply(
        locals: Array<Matrix4f>, world: Matrix4f, worldToModel: Matrix4f, setting: LiftSetting?, dt: Float,
    ): Boolean {
        val parents = IkPass.parentsOf(skeleton)
        val end = IkSolvers.globalOf(parents, locals, sole.end)
        val ankle = world.transformPosition(end.getTranslation(Vector3f()))
        if (setting == null) {
            lift.hold()
        } else {
            lift.step(ankle, sole.count, setting, dt) { sole.place(parents, locals, world, it) }
        }
        if (!lift.active) return false
        val share = shown(lift.strength)
        val target = worldToModel.transformPosition(Vector3f(ankle).add(0f, lift.height * share, 0f))
        val axis = worldToModel.transformDirection(Vector3f(lift.axis)).normalize()
        val rotation = Quaternionf().rotationAxis(lift.pitch * share, axis.x, axis.y, axis.z)
            .mul(end.getUnnormalizedRotation(Quaternionf()).normalize())
        bones.forEachIndexed { i, bone -> clip[i].set(locals[bone]) }
        applied = IkSolvers.solveTwoBone(
            parents, locals, sole.root, sole.mid, sole.end, target,
            pole = kneeAt(parents, locals, target),
            endRotation = rotation, softness = FootIkBinder.LEG_SOFTNESS,
        )
        bones.forEachIndexed { i, bone -> lifted[i].set(locals[bone]) }
        return applied
    }

    /**
     * Where the knee points when the foot goes to [target], in model space. It keeps the clip's bend, turned with the
     * leg, and leans forward with a raised foot, or up when the leg is stretched out in front: a nearly straight leg
     * has no bend to keep, and one that fades into another clip may even bend backward.
     */
    fun kneeAt(parents: IntArray, locals: Array<Matrix4f>, target: Vector3f): Vector3f {
        fun at(bone: Int) = IkSolvers.globalOf(parents, locals, bone).getTranslation(Vector3f())
        val hip = at(sole.root)
        val foot = at(sole.end)
        val raised = (target.y - foot.y).coerceAtLeast(0f)
        val leg = foot.sub(hip)
        val bend = at(sole.mid).sub(hip)
        bend.fma(-bend.dot(leg) / leg.lengthSquared().coerceAtLeast(SHORTEST), leg)
        val along = Vector3f(target).sub(hip)
        Quaternionf().rotationTo(leg, along).transform(bend)
        val ahead = Quaternionf().rotationTo(DOWN, along).transform(sole.forward(parents, locals))
        val backward = (-bend.dot(ahead)).coerceAtLeast(0f) * (raised / CLEARLY_RAISED).coerceAtMost(1f)
        return bend.fma(raised + backward, ahead).add(hip)
    }

    /** All of it from half way through the fade: the normal foot IK then no longer holds the foot by itself. */
    private fun shown(strength: Float): Float {
        val t = (strength * 2f).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private companion object {
        const val SHORTEST = 1e-6f

        /** Metres: a foot that stays where the clip has it keeps the clip's knee. */
        const val CLEARLY_RAISED = 0.02f
        val DOWN = Vector3f(0f, -1f, 0f)
    }
}

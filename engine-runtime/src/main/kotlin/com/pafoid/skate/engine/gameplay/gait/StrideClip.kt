package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.gameplay.gait.GaitClip.Companion.KEYS
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** Where the foot of [leg] is and how it is turned, by key; [stance] is when it is planted. */
internal class Steps(val leg: GaitLeg, val stance: Stance, val ankles: List<Vector3f>, val turns: List<Quaternionf>)

/** Writes the clip of [gait] whose legs take the [steps]. [longer]: how much more ground it covers in one round. */
internal class StrideClip(
    private val gait: GaitClip,
    private val way: Vector3f,
    private val timing: GaitTiming,
    private val steps: List<Steps>,
    /** How far the hips come down, by key. */
    private val drop: FloatArray,
    private val longer: Float,
) {
    private val legs = steps.map { it.leg }

    fun write(): Animation {
        val hips = gait.parents[legs[0].root]
        val poses = gait.locals.mapIndexed { key, shown -> posed(Array(shown.size) { Matrix4f(shown[it]) }, hips, key) }
        val turned = legs.flatMap { listOf(it.root, it.mid, it.end) }.map { it to AnimationPath.ROTATION }
        val own = gait.clip.channels.mapNotNull { channel ->
            gait.skeleton.getBoneByName(channel.targetNodeName)?.let { it.index to channel.path }
        }
        val times = FloatArray(KEYS + 1) { if (it == KEYS) timing.duration else timing.at(it) }
        val even = FloatArray(KEYS + 1) { timing.duration * it / KEYS }
        val lower = gait.parents.indices.filterTo(hashSetOf(hips)) { bone -> legs.any { gait.isUnder(bone, it.root) } }
        val channels = (own + turned + (hips to AnimationPath.TRANSLATION)).distinct()
            .mapNotNull { (bone, path) -> channelOf(bone, path, if (bone in lower) times else even, poses) }
        return retimed(channels, times)
    }

    private fun posed(locals: Array<Matrix4f>, hips: Int, key: Int): Array<Matrix4f> {
        val down = Vector3f(0f, -drop[key], 0f)
        val above = gait.parents[hips]
        if (above >= 0) IkSolvers.globalOf(gait.parents, locals, above).invert().transformDirection(down)
        val local = locals[hips]
        local.setTranslation(local.m30() + down.x, local.m31() + down.y, local.m32() + down.z)
        for (foot in steps) {
            val leg = foot.leg
            val hip = Vector3f(leg.hips[key]).add(0f, -drop[key], 0f)
            val toFoot = Vector3f(foot.ankles[key]).sub(hip)
            toFoot.mul(LegReach.reached(toFoot.length() / leg.length, foot.stance.away(key)))
            IkSolvers.solveTwoBone(
                gait.parents, locals, leg.root, leg.mid, leg.end, Vector3f(hip).add(toFoot),
                pole = Vector3f(hip).add(leg.bends[key]).fma(leg.length * KNEE_AHEAD, way),
                endRotation = foot.turns[key],
            )
        }
        return locals
    }

    private fun channelOf(
        index: Int, path: AnimationPath, times: FloatArray, poses: List<Array<Matrix4f>>,
    ): AnimationChannel? {
        val bone = gait.skeleton.bones[index] ?: return null
        val fromBind = Matrix4f(bone.bindLocalTransform).invert()
        val values = times.indices.flatMap { key -> valuesOf(Matrix4f(fromBind).mul(poses[key % KEYS][index]), path) }
        val sampler = AnimationSampler(times, values.toFloatArray(), InterpolationType.LINEAR, values.size / times.size)
        return AnimationChannel(sampler, bone.name, path)
    }

    private fun valuesOf(pose: Matrix4f, path: AnimationPath): List<Float> = when (path) {
        AnimationPath.TRANSLATION -> pose.getTranslation(Vector3f()).let { listOf(it.x, it.y, it.z) }
        AnimationPath.ROTATION -> pose.getNormalizedRotation(Quaternionf()).let { listOf(it.x, it.y, it.z, it.w) }
        AnimationPath.SCALE -> pose.getScale(Vector3f()).let { listOf(it.x, it.y, it.z) }
    }

    /** Everything else the clip has, at its new time. */
    private fun retimed(channels: List<AnimationChannel>, times: FloatArray): Animation {
        val clip = gait.clip
        fun moved(seconds: Float) = timing.atShare(seconds / clip.duration)
        fun shareOf(key: Int) = clip.duration * key / KEYS
        return Animation(
            clip.name, channels, timing.duration, clip.path,
            ikWeights = clip.ikWeights.keys.associateWith { chain ->
                val weights = FloatArray(times.size) { clip.ikWeight(chain, shareOf(it % KEYS)) ?: 1f }
                AnimationSampler(times, weights, InterpolationType.LINEAR, 1)
            },
            rootOffsets = clip.rootOffsets?.let { offsets ->
                val at = Vector3f()
                val values = times.indices.flatMap { key ->
                    offsets.sampleVector3f(shareOf(key), at)
                    listOf(at.x * longer, at.y, at.z * longer)
                }
                AnimationSampler(times, values.toFloatArray(), InterpolationType.LINEAR, values.size / times.size)
            },
            rootOffsetsBone = clip.rootOffsetsBone,
            warpWindows = clip.warpWindows.map { it.copy(start = moved(it.start), end = moved(it.end)) },
            marks = clip.marks.map { it.copy(time = moved(it.time)) },
        )
    }

    private companion object {
        /** Share of the leg. */
        const val KNEE_AHEAD = 0.05f
    }
}

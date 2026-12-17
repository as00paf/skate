package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.BlendTree1D
import com.pafoid.skate.engine.animation.graph.BlendTree2D
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType.LINEAR
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType.STEP
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Clip sampling without per-bone allocations gives the same pose as the straightforward evaluation. */
class ClipEvaluationCostTest {

    private fun bind(x: Float, deg: Float) =
        Matrix4f().translation(x, 1f, 0f).rotateY(Math.toRadians(deg.toDouble()).toFloat())

    private fun skeleton(): Skeleton {
        val root = Bone(0, "root", bind(0f, 10f))
        val spine = Bone(1, "spine", bind(0.5f, -20f))
        val arm = Bone(2, "arm", bind(0.2f, 35f))
        val still = Bone(3, "still", bind(0.1f, 5f))
        root.addChild(spine); spine.addChild(arm); arm.addChild(still)
        return Skeleton(root, 4)
    }

    private fun quats(vararg degrees: Float) = degrees.flatMap { d ->
        val q = Quaternionf().rotateXYZ(Math.toRadians(d.toDouble()).toFloat(), Math.toRadians(d * 0.5).toFloat(), 0.1f)
        listOf(q.x, q.y, q.z, q.w)
    }.toFloatArray()

    private val keys = floatArrayOf(0f, 0.4f, 1f)

    private fun channel(
        bone: String,
        path: AnimationPath,
        values: FloatArray,
        type: InterpolationType = InterpolationType.LINEAR,
    ) =
        AnimationChannel(AnimationSampler(keys, values, type, if (path == AnimationPath.ROTATION) 4 else 3), bone, path)

    /** root: T and R; spine: R only; arm: S only (STEP); still: nothing, plus a rotation sampler without keys. */
    private fun clip() = Animation(
        "clip",
        listOf(
            channel("root", AnimationPath.TRANSLATION, floatArrayOf(0f, 0f, 0f, 1f, 2f, 0f, 3f, 0f, 1f)),
            channel("root", AnimationPath.ROTATION, quats(0f, 60f, 170f)),
            channel("spine", AnimationPath.ROTATION, quats(-30f, 45f, 90f)),
            channel("arm", AnimationPath.SCALE, floatArrayOf(1f, 1f, 1f, 2f, 2f, 2f, 0.5f, 1f, 1f), STEP),
            AnimationChannel(
                AnimationSampler(FloatArray(0), FloatArray(0), LINEAR, 4), "still", AnimationPath.ROTATION,
            ),
        ),
        1f,
        "clip.anim",
    )

    /** The straightforward evaluation: decompose every component, sample with fresh objects, `bindLocal * TRS`. */
    private fun reference(animation: Animation, time: Float, skeleton: Skeleton) {
        val loopTime = time % animation.duration
        for ((name, channels) in animation.channels.groupBy { it.targetNodeName }) {
            val bone = skeleton.getBoneByName(name) ?: continue
            val pos = bone.localTransform.getTranslation(Vector3f())
            val rot = bone.localTransform.getUnnormalizedRotation(Quaternionf())
            val scale = bone.localTransform.getScale(Vector3f())
            for (channel in channels) {
                when (channel.path) {
                    AnimationPath.TRANSLATION -> channel.sampler.sampleVector3f(loopTime, pos)
                    AnimationPath.ROTATION -> channel.sampler.sampleQuaternionf(loopTime, rot)
                    AnimationPath.SCALE -> channel.sampler.sampleVector3f(loopTime, scale)
                }
            }
            bone.localTransform.set(bone.bindLocalTransform).mul(Matrix4f().translationRotateScale(pos, rot, scale))
        }
    }

    private fun locals(skeleton: Skeleton) = skeleton.bones.map { Matrix4f(it!!.localTransform) }

    @Test
    fun update_givesTheSamePoseAsTheReferenceEvaluation_frameAfterFrame() {
        val animation = clip()
        val actual = skeleton()
        val expected = skeleton()
        // Components without a channel are read back from the bone: start away from the bind pose.
        for (s in listOf(actual, expected)) s.bones[2]!!.localTransform.translate(0f, 0.3f, 0f)

        for (frame in 0 until 40) {
            val t = frame * 0.037f
            animation.update(t, actual)
            reference(animation, t, expected)
            val a = locals(actual)
            val e = locals(expected)
            for (i in a.indices) assertTrue(a[i].equals(e[i], 0f), "bone $i at frame $frame: ${a[i]} vs ${e[i]}")
        }
    }

    @Test
    fun update_keepsTheComponentsAClipDoesNotAnimate() {
        val skeleton = skeleton()
        val spine = skeleton.bones[1]!!
        spine.localTransform.setTranslation(4f, 5f, 6f)

        clip().update(0.5f, skeleton)

        // spine has a rotation channel only: its translation (with the bind pose on top) comes from the bone itself
        val expected = Matrix4f(spine.bindLocalTransform).transformPosition(Vector3f(4f, 5f, 6f))
        val actual = spine.localTransform.getTranslation(Vector3f())
        assertEquals(expected.x, actual.x, 1e-5f)
        assertEquals(expected.y, actual.y, 1e-5f)
        assertEquals(expected.z, actual.z, 1e-5f)
    }

    @Test
    fun update_findsAReplacedBoneAgain() {
        val animation = clip()
        val skeleton = skeleton()
        animation.update(0.2f, skeleton)
        val replaced = Bone(1, "spine", Matrix4f())
        skeleton.bones[1] = replaced

        animation.update(0.2f, skeleton)

        assertTrue(!replaced.localTransform.equals(Matrix4f(), 1e-6f), "the new spine bone is animated")
    }

    @Test
    fun sampleQuaternionf_withScratch_matchesWithout() {
        val sampler = AnimationSampler(keys, quats(-30f, 45f, 170f), InterpolationType.LINEAR, 4)
        val scratch = Quaternionf()
        for (t in listOf(-1f, 0f, 0.1f, 0.4f, 0.75f, 1f, 2f)) {
            val a = Quaternionf()
            val b = Quaternionf()
            sampler.sampleQuaternionf(t, a)
            sampler.sampleQuaternionf(t, b, scratch)
            assertEquals(a, b, "t=$t")
        }
    }

    @Test
    fun setBones_matchesSetBonePerBone_forTheAnimatedAndTheBindPose() {
        val skeleton = skeleton()
        clip().update(0.6f, skeleton)
        for (bind in listOf(false, true)) {
            val expected = Pose(3)
            for (bone in skeleton.getAllBones()) {
                val local = if (bind) bone.bindLocalTransform else bone.localTransform
                if (bone.index < 3) expected.setBone(bone.index, local)
            }
            // Fewer pose bones than skeleton bones: the extra bone is skipped.
            val actual = Pose(3).apply { setBones(skeleton, bind) }
            assertArrayEquals(expected.translations, actual.translations)
            assertArrayEquals(expected.rotations, actual.rotations)
            assertArrayEquals(expected.scales, actual.scales)
        }
    }

    private fun constant(boneCount: Int, x: Float) = ClipMotion("c$x", 1f) { _, out ->
        for (i in 0 until boneCount) out.translations[i * 3] = x
    }

    @Test
    fun blendTrees_reuseTheirSecondPose_andStillBlendEveryEvaluation() {
        val params = AnimParameters()
        params.setFloat("speed", 0.25f)
        val oneD = BlendTree1D("speed", listOf(0f to constant(4, 0f), 1f to constant(4, 8f)))
        val twoD = BlendTree2D(
            "speed", "turn", listOf(Triple(0f, 0f, constant(4, 0f)), Triple(1f, 0f, constant(4, 8f))),
        )
        for (tree in listOf(oneD, twoD)) {
            val first = Pose(4).also { tree.evaluate(params, 0f, it) }.translations[0]
            val again = Pose(4).also { tree.evaluate(params, 0f, it) }.translations[0]
            assertEquals(first, again, "$tree")
            assertTrue(first > 0f && first < 8f, "$tree blends ($first)")
        }
        // Another bone count gets a pose of its size.
        val small = BlendTree1D("speed", listOf(0f to constant(2, 0f), 1f to constant(2, 8f)))
        small.evaluate(params, 0f, Pose(4))
        assertEquals(2f, Pose(2).also { small.evaluate(params, 0f, it) }.translations[0], 1e-6f)
    }
}

package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AnimationUpdateTest {

    @Test
    fun `test animation update accumulates multiple channels on same bone`() {
        val boneIndex = 0
        val boneName = "TestBone"
        val initialTransform = Matrix4f().identity()
        val bone = Bone(boneIndex, boneName, initialTransform)
        
        val skeleton = Skeleton(bone, 1)

        val translationTimes = floatArrayOf(0f, 1f)
        val translationValues = floatArrayOf(
            10f, 0f, 0f, // t=0
            10f, 0f, 0f  // t=1
        )
        val translationSampler = AnimationSampler(translationTimes, translationValues, InterpolationType.STEP, 3)
        val translationChannel = AnimationChannel(translationSampler, boneName, AnimationPath.TRANSLATION)

        val rotationTimes = floatArrayOf(0f, 1f)
        val q0 = Quaternionf().rotateY(Math.toRadians(90.0).toFloat())
        val rotationValues = floatArrayOf(
            q0.x, q0.y, q0.z, q0.w, // t=0
            q0.x, q0.y, q0.z, q0.w  // t=1
        )
        val rotationSampler = AnimationSampler(rotationTimes, rotationValues, InterpolationType.STEP, 4)
        val rotationChannel = AnimationChannel(rotationSampler, boneName, AnimationPath.ROTATION)

        val scaleTimes = floatArrayOf(0f, 1f)
        val scaleValues = floatArrayOf(
            2f, 2f, 2f, // t=0
            2f, 2f, 2f  // t=1
        )
        val scaleSampler = AnimationSampler(scaleTimes, scaleValues, InterpolationType.STEP, 3)
        val scaleChannel = AnimationChannel(scaleSampler, boneName, AnimationPath.SCALE)

        val animation = Animation("TestAnim", listOf(translationChannel, rotationChannel, scaleChannel), 1.0f, "path/to/anim")

        animation.update(0f, skeleton)

        val resultPos = Vector3f()
        val resultRot = Quaternionf()
        val resultScale = Vector3f()
        bone.localTransform.getTranslation(resultPos)
        bone.localTransform.getUnnormalizedRotation(resultRot)
        bone.localTransform.getScale(resultScale)

        assertEquals(10f, resultPos.x, 1e-5f, "Translation X should be 10")
        assertEquals(0f, resultPos.y, 1e-5f, "Translation Y should be 0")
        assertEquals(0f, resultPos.z, 1e-5f, "Translation Z should be 0")

        val expectedRot = Quaternionf().rotateY(Math.toRadians(90.0).toFloat())
        assertEquals(expectedRot.x, resultRot.x, 1e-5f, "Rotation X mismatch")
        assertEquals(expectedRot.y, resultRot.y, 1e-5f, "Rotation Y mismatch")
        assertEquals(expectedRot.z, resultRot.z, 1e-5f, "Rotation Z mismatch")
        assertEquals(expectedRot.w, resultRot.w, 1e-5f, "Rotation W mismatch")

        assertEquals(2f, resultScale.x, 1e-5f, "Scale X should be 2")
        assertEquals(2f, resultScale.y, 1e-5f, "Scale Y should be 2")
        assertEquals(2f, resultScale.z, 1e-5f, "Scale Z should be 2")
    }

    private fun hipClip(): Animation {
        val sampler = AnimationSampler(floatArrayOf(0f, 1f), floatArrayOf(10f, 0f, 0f, 10f, 0f, 0f), InterpolationType.STEP, 3)
        return Animation("Hip", listOf(AnimationChannel(sampler, "Hip", AnimationPath.TRANSLATION)), 1f, "path/to/anim")
    }

    private fun translationX(bone: Bone) = bone.localTransform.getTranslation(Vector3f()).x

    @Test
    fun `one clip drives the same bone name at different indices in two skeletons`() {
        val hipA = Bone(0, "Hip")
        val skeletonA = Skeleton(hipA, 1)
        val rootB = Bone(0, "Root")
        val hipB = Bone(1, "Hip")
        rootB.addChild(hipB)
        val skeletonB = Skeleton(rootB, 2)
        val clip = hipClip()

        clip.update(0f, skeletonA)
        clip.update(0f, skeletonB)
        // Again, now from the per-skeleton binding
        clip.update(0f, skeletonA)
        clip.update(0f, skeletonB)

        assertEquals(10f, translationX(hipA), 1e-5f)
        assertEquals(10f, translationX(hipB), 1e-5f)
        assertEquals(0f, translationX(rootB), 1e-5f, "B's root has no channel and keeps its bind pose")
    }

    @Test
    fun `a replaced bone is bound again`() {
        val root = Bone(0, "Root")
        val oldHip = Bone(1, "Hip")
        root.addChild(oldHip)
        val skeleton = Skeleton(root, 2)
        val clip = hipClip()
        clip.update(0f, skeleton)
        assertEquals(10f, translationX(oldHip), 1e-5f)

        val newHip = Bone(1, "Hip")
        skeleton.bones[1] = newHip
        oldHip.localTransform.identity()
        clip.update(0f, skeleton)

        assertEquals(10f, translationX(newHip), 1e-5f)
        assertEquals(0f, translationX(oldHip), 1e-5f, "the old bone is no longer driven")
    }
}

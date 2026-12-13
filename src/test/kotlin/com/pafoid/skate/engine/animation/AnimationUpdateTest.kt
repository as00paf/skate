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
}

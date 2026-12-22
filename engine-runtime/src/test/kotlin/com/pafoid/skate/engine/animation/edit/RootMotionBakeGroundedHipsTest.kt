package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType.LINEAR
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RootMotionBakeGroundedHipsTest {
    @Test
    fun GroundedHipsTrack_AddsTheDropToTheClipsOwnHipsHeight() {
        val leg = Bone(1, "LeftFoot", Matrix4f().translation(0f, -0.9f, 0f))
        val hips = Bone(0, "Hips", Matrix4f().translation(0f, 1f, 0f)).also { it.children.add(leg) }
        val skeleton = Skeleton(hips, 2)
        val foot = AnimationChannel(
            AnimationSampler(floatArrayOf(0f, 1f), floatArrayOf(0f, 0.4f, 0f, 0f, 0.4f, 0f), LINEAR, 3),
            "LeftFoot", AnimationPath.TRANSLATION,
        )
        val bob = AnimationChannel(
            AnimationSampler(floatArrayOf(0f, 0.5f, 1f), BOB, LINEAR, 3),
            "Hips", AnimationPath.TRANSLATION,
        )
        val clip = Animation("crouch", listOf(foot, bob), 1f, "crouch.skanim")
        val track = requireNotNull(RootMotionBake.groundedHipsTrack(clip, skeleton, listOf("LeftFoot")))
        assertEquals(listOf(0f, 0.5f, 1f), track.keys.map { it.time })
        assertEquals(listOf(-0.4f, -0.5f, -0.4f), track.keys.map { Math.round(it.value[1] * 1e4f) / 1e4f })
    }

    private companion object {
        val BOB = floatArrayOf(0f, -0.05f, 0f, 0f, -0.15f, 0f, 0f, -0.05f, 0f)
    }
}

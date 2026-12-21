package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnimationLoaderHipsHeightTest {
    private val james: Skeleton =
        requireNotNull(AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel(JAMES).skeleton) {
            "james.glb has a skeleton"
        }

    private fun load(file: String): Animation = AnimationLoader().loadAnimations("assets/Animations/$file").first()

    private fun hipsTranslation(clip: Animation): AnimationSampler =
        clip.channels.single { it.targetNodeName == "Hips" && it.path == AnimationPath.TRANSLATION }.sampler

    private fun ys(sampler: AnimationSampler) = sampler.times.indices.map { sampler.values[it * 3 + 1] }

    @Test
    fun Jump_HipsRiseAndDipInMetres_NeverSideways() {
        val hips = hipsTranslation(load("jump.fbx"))
        assertEquals(0.2736f, ys(hips).max(), 2e-3f, "the jump's apex over the rest height")
        assertEquals(-0.2153f, ys(hips).min(), 2e-3f, "the crouch before the take-off")
        for (k in hips.times.indices) {
            assertEquals(0f, hips.values[k * 3], "no sideways x")
            assertEquals(0f, hips.values[k * 3 + 2], "no sideways z")
        }
    }

    @Test
    fun Running_HipsSitLowerThanStandingAndBob() {
        val y = ys(hipsTranslation(load("running.fbx")))
        assertTrue(y.all { it < -0.03f }, "a run is lower than standing: $y")
        assertEquals(0.0624f, y.max() - y.min(), 2e-3f, "the bob of the stride")
    }

    @Test
    fun James_PlaysTheJumpWithItsHipsInTheAir() {
        val clip = load("jump.fbx")
        val hips = requireNotNull(james.getBoneByName("Hips"))
        val bindY = hips.bindLocalTransform.getTranslation(Vector3f()).y
        val apex = hipsTranslation(clip).let { s -> s.times[ys(s).indexOf(ys(s).max())] }
        clip.update(apex, james)
        val y = hips.localTransform.getTranslation(Vector3f()).y
        assertEquals(bindY + 0.2736f, y, 3e-3f, "hips above standing height")
    }

    @Test
    fun RootMotion_CountsTheClimbOnce() {
        val clip = load("jump.fbx")
        val offsets = requireNotNull(clip.rootOffsets)
        val root = requireNotNull(RootBone.resolve(james))
        val track = requireNotNull(RootTrack.of(clip, root.name))
        val at = offsets.times[ys(offsets).indexOf(ys(offsets).max())]
        val settings = RootMotionSettings(enabled = true, vertical = true, yaw = false)
        val delta = RootMotion.extract(track, root, settings, 0f, at, false, RootDelta())
        val rise = ys(offsets).max() - ys(offsets).first()
        assertEquals(rise, delta.translation.y, 1e-3f, "the offsets' rise, not twice it")
    }

    private companion object {
        const val JAMES = "assets/Models/james.glb"
    }
}

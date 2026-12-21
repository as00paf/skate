package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.hypot

/**
 * The templates' characters play the engine's Mixamo clips on James without root motion, so a clip must stay
 * over the character's origin. The FBX import strips the hips' movement from the pose and keeps it aside as
 * `rootOffsets`.
 */
class AnimationLoaderInPlaceTest {
    private val skeleton: Skeleton =
        requireNotNull(AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel(JAMES).skeleton) {
            "james.glb has a skeleton"
        }

    private fun load(reference: String): Animation =
        AnimationLoader().loadAnimations(reference.replace("engine:", "assets/")).first()

    private fun hips(clip: Animation, fraction: Float): Vector3f {
        val pose = Pose(skeleton.boneCount)
        ClipMotion.of(clip, skeleton).evaluate(AnimParameters(), fraction, pose)
        var found = Vector3f()
        fun walk(b: Bone, parent: Matrix4f) {
            val animated = b.index in 0 until pose.boneCount
            val local = if (animated) pose.toMatrix(b.index, Matrix4f()) else Matrix4f(b.bindLocalTransform)
            val model = Matrix4f(parent).mul(local)
            if (b.name == "Hips") found = model.getTranslation(Vector3f())
            b.children.forEach { walk(it, model) }
        }
        walk(skeleton.rootBone, Matrix4f())
        assertTrue(found.y > 0.5f, "James's hips at standing height")
        return found
    }

    @Test
    fun `EngineClips_HipsStayOverTheOriginAllClipLong`() {
        for (reference in EngineDefaults.Animations.ALL) {
            val clip = load(reference)
            val start = hips(clip, 0f)
            for (i in 1..SAMPLES) {
                val h = hips(clip, i.toFloat() / SAMPLES)
                val moved = hypot(h.x - start.x, h.z - start.z)
                assertEquals(0f, moved, 1e-3f, "$reference hips moved sideways at ${i * 100 / SAMPLES} %")
            }
        }
    }

    @Test
    fun `Jump_IsTheInPlaceExport`() {
        val offsets = requireNotNull(load(EngineDefaults.Animations.JUMP).rootOffsets) {
            "the jump keeps its hips offsets"
        }
        val v = offsets.values
        val last = offsets.times.size - 1
        val widest = (0..last).maxOf { hypot(v[it * 3], v[it * 3 + 2]) }
        assertTrue(widest < 0.2f, "the jump's hips stray $widest m from the start")
        assertEquals(0f, hypot(v[last * 3], v[last * 3 + 2]), 0.05f, "the jump ends where it starts")
    }

    private companion object {
        const val JAMES = "assets/Models/james.glb"
        const val SAMPLES = 24
    }
}

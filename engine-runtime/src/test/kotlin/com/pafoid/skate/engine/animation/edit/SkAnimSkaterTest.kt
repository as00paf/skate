package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.math.abs

/** The real walking clip, saved as `.skanim` and loaded back, plays the same on the skater rig. */
class SkAnimSkaterTest {
    private fun skeleton() = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel(JAMES).skeleton.orFail()

    private fun poses(clip: Animation): List<Pose> {
        val skeleton = skeleton()
        val motion = ClipMotion.of(clip, skeleton)
        return listOf(0f, 0.1f, 0.33f, 0.5f, 0.77f, 0.99f).map { t -> Pose(skeleton.boneCount).also { motion.evaluate(AnimParameters(), t, it) } }
    }

    @Test
    fun `SkAnim_WalkingClipRoundTripsAndPlaysOnTheSkater`(@TempDir dir: File) {
        val original = AnimationLoader().loadAnimations(WALKING)[0]
        val file = File(dir, "walking.skanim")
        file.writeText(SkAnimFormat.encode(SkAnimFormat.fromAnimation(original)))
        val loaded = AnimationLoader().loadAnimations(file.path).single()

        assertEquals(original.name, loaded.name)
        assertEquals(original.duration, loaded.duration, 1e-6f)
        assertEquals(original.channels.size, loaded.channels.size)
        val expected = poses(original)
        val actual = poses(loaded)
        for (i in expected.indices) {
            val e = expected[i]; val a = actual[i]
            val worstT = e.translations.indices.maxOf { abs(e.translations[it] - a.translations[it]) }
            val worstR = e.rotations.indices.maxOf { abs(abs(e.rotations[it]) - abs(a.rotations[it])) }
            assertTrue(worstT < 1e-4f && worstR < 1e-4f, "sample $i: translation $worstT, rotation $worstR")
        }

        val stubs = listOf("idle_0", "running", "jump", "falling idle")
            .map { Animation(it, emptyList(), 1f, "$it.fbx") }
        val animator = Animator(animations = (stubs + loaded).toMutableList()).apply { controllerPath = Skater.CONTROLLER_PATH }
        assertTrue(animator.resolveController(LoggerService(), skeleton()))
        val walk = animator.stateMachine.orFail().motionOf("walking")
        assertTrue(walk is ClipMotion, "walking plays $walk")
        assertEquals("walking", (walk as ClipMotion).name)
    }

    private companion object {
        const val JAMES = "assets/Models/james.glb"
        const val WALKING = "assets/Animations/walking.fbx"
    }
}

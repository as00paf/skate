package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.Knee
import com.pafoid.skate.engine.animation.PoseFade
import com.pafoid.skate.engine.animation.graph.PoseMirror
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.testing.orFail
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LeadingFootTest {
    private val skeleton = GaitRigs.rig(EngineDefaults.Models.JIMBO)
    private val run = GaitRigs.clip(EngineDefaults.Animations.RUNNING)
    private val slide = GaitRigs.clip("engine:Animations/Parkour/Mixamo/parkour_run_slide.skanim")

    private fun poseNow() = Array(skeleton.boneCount) { Matrix4f(skeleton.bones[it].orFail().localTransform) }

    @Test
    fun Clip_IsMirrored_WhenTheOtherFootIsNearer() {
        val time = 0.2f * run.duration
        run.update(time, skeleton)
        val same = poseNow()
        PoseMirror(skeleton).applyToBones()
        val other = poseNow()
        assertEquals(false, LeadingFoot.mirrored(run, time, same, skeleton))
        assertEquals(true, LeadingFoot.mirrored(run, time, other, skeleton))
    }

    /** Degrees: the most a knee bends backward when the run fades into the slide. */
    private fun bentBack(kept: Boolean): Float {
        val knees = Knee.of(skeleton)
        return (0 until 16).maxOf { part ->
            val fade = PoseFade(skeleton.boneCount)
            if (kept) fade.knees = knees
            (0..13).maxOf { frame ->
                if (frame < 2) {
                    run.update((part / 16f * run.duration + frame * FRAME) % run.duration, skeleton)
                } else {
                    slide.update((frame - 1) * FRAME, skeleton)
                }
                if (frame == 2) fade.start()
                val pose = poseNow()
                val clip = if (frame < 2) run else slide
                fade.show(pose, clip, FRAME, if (frame < 2) 0f else maxOf(BLEND - (frame - 1) * FRAME, 1e-4f))
                knees.maxOf { -Math.toDegrees(it.bend(pose).toDouble()).toFloat() }
            }
        }
    }

    @Test
    fun RunIntoSlide_NoKneeBendsBackward() {
        val free = bentBack(kept = false)
        val kept = bentBack(kept = true)
        assertTrue(free > 15f, "the plain fade bends one by $free degrees")
        assertTrue(kept < 5f, "$kept degrees")
    }

    private companion object {
        const val FRAME = 1f / 60f
        const val BLEND = 0.2f
    }
}

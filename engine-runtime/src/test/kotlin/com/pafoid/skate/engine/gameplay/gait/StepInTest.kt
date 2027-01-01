package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.PoseFade
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.testing.orFail
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class StepInTest {
    private val skeleton = GaitRigs.rig(EngineDefaults.Models.JIMBO)
    private val run = GaitRigs.clip(EngineDefaults.Animations.RUNNING)
    private val walk = GaitRigs.clip(EngineDefaults.Animations.WALKING)
    private val stepIn = StepIn.of(run, skeleton).orFail()
    private val ankles = LegIk.humanoid()
        .map { skeleton.getBoneByName(FootIkLegs.resolve(it, skeleton).orFail().endBone).orFail().index }

    private fun poseNow() = Array(skeleton.boneCount) { Matrix4f(skeleton.bones[it].orFail().localTransform) }

    private fun walking(time: Float) = walk.update(time, skeleton).let { poseNow() }

    /** Metres an ankle's step changes by from one frame to the next, at most, when the walk fades into [start]. */
    private fun worstJerk(time: Float, start: Float): Float {
        val fade = PoseFade(skeleton.boneCount)
        val frames = listOf(walking(time - FRAME), walking(time)).onEach { fade.show(it, walk, FRAME, 0f) } +
            (1..FRAMES).map { frame ->
                if (frame == 1) fade.start()
                run.update((start + frame * FRAME) % run.duration, skeleton)
                poseNow().also { fade.show(it, run, FRAME, maxOf(BLEND - frame * FRAME, 1e-4f)) }
            }
        val parents = IkPass.parentsOf(skeleton)
        return ankles.maxOf { ankle ->
            frames.map { IkSolvers.globalOf(parents, it, ankle).getTranslation(Vector3f()) }.windowed(3)
                .maxOf { (a, b, c) -> c.sub(b, Vector3f()).distance(b.sub(a, Vector3f())) }
        }
    }

    @ParameterizedTest
    @ValueSource(floats = [0.15f, 0.4f, 0.65f, 0.9f])
    fun WalkIntoRun_StartsWhereTheFeetAreJerkedLeast(part: Float) {
        val time = part * walk.duration
        val chosen = stepIn.timeFor(PoseFade.Movement(walking(time), walking(time - FRAME), FRAME), 1f, BLEND)
        val jerks = (0 until 8).map { worstJerk(time, run.duration * it / 8f) }
        val seen = worstJerk(time, chosen)
        assertTrue(seen < jerks.average(), "$seen m from $chosen s; an eighth of the clip each: $jerks")
    }

    @Test
    fun LegsThatStandStill_StartTheClipAtItsBeginning() {
        val still = walking(0.4f)
        assertEquals(0f, stepIn.timeFor(PoseFade.Movement(still, still, FRAME), 1f, BLEND))
    }

    private companion object {
        const val FRAME = 1f / 60f
        const val BLEND = 0.2f
        const val FRAMES = 14
    }
}

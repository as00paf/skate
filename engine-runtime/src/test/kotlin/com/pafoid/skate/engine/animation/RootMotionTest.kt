package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.testing.orFail
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class RootMotionTest {
    companion object {
        /** "Armature" (index 0) with "Hips" (index 1) one metre up. */
        fun skeleton(): Skeleton {
            val armature = Bone(0, "Armature", Matrix4f())
            armature.addChild(Bone(1, "Hips", Matrix4f().translation(0f, 1f, 0f)))
            return Skeleton(armature, 2)
        }

        fun vec3(vararg keys: Float) = AnimationSampler(floatArrayOf(0f, 1f), keys, InterpolationType.LINEAR, 3)
        fun quat(a: Quaternionf, b: Quaternionf) =
            AnimationSampler(floatArrayOf(0f, 1f), floatArrayOf(a.x, a.y, a.z, a.w, b.x, b.y, b.z, b.w), InterpolationType.LINEAR, 4)

        /** 1 s: the hips go 2 m forward (+Z) and 0.2 m up. */
        fun walk() = Animation("walk", listOf(AnimationChannel(vec3(0f, 0f, 0f, 0f, 0.2f, 2f), "Hips", AnimationPath.TRANSLATION)), 1f, "walk")

        /** 1 s quarter turn to the left about +Y, on the spot. */
        fun turn() = Animation("turn", listOf(AnimationChannel(quat(Quaternionf(), Quaternionf().rotateY((PI / 2).toFloat())), "Hips", AnimationPath.ROTATION)), 1f, "turn")
    }

    private val sk = skeleton()
    private val hips = RootBone.resolve(sk).orFail()
    private val on = RootMotionSettings(enabled = true)

    private fun track(clip: Animation) = RootTrack.of(clip, "Hips").orFail()
    private fun extract(clip: Animation, from: Float, to: Float, settings: RootMotionSettings = on, loop: Boolean = true) =
        RootMotion.extract(track(clip), hips, settings, from, to, loop, RootDelta())

    @Test
    fun RootBone_IsTheHipsByDefault_ANameOverridesIt() {
        assertEquals(1, hips.index)
        assertEquals(
            0,
            RootBone.resolve(sk, "armature").orFail().index,
            "case is ignored when no bone has the exact name",
        )
        assertNull(RootBone.resolve(sk, "Tail"))
    }

    @Test
    fun Extract_MovementBetweenTwoTimes_OnTheChosenAxes() {
        val d = extract(walk(), 0f, 0.5f)
        assertEquals(1f, d.translation.z, 1e-4f)
        assertEquals(0f, d.translation.y, 1e-6f, "vertical is off by default")
        assertEquals(0.1f, extract(walk(), 0f, 0.5f, on.copy(vertical = true)).translation.y, 1e-4f)
        assertEquals(0f, extract(walk(), 0f, 0.5f, on.copy(horizontal = false)).translation.z, 1e-6f)
        assertTrue(extract(walk(), 0.5f, 0.5f).isZero)
    }

    @Test
    fun Extract_AcrossTheLoop_KeepsGoingForward() {
        assertEquals(1.5f, extract(walk(), 0.5f, 1.25f).translation.z, 1e-4f, "0.5 m to the end, then 0.5 m into the next cycle")
        assertEquals(4f, extract(walk(), 0f, 2f).translation.z, 1e-4f)
        assertEquals(1f, extract(walk(), 0.5f, 1.25f, loop = false).translation.z, 1e-4f, "a one-shot stops at its end")
    }

    @Test
    fun Extract_TurnIsYaw_AndMovementIsInTheFacingFrame() {
        assertEquals((PI / 2).toFloat(), extract(turn(), 0f, 1f).yaw, 1e-3f)
        assertEquals(0f, extract(turn(), 0f, 1f, on.copy(yaw = false)).yaw)
        val q = Quaternionf().rotateY((PI / 2).toFloat())
        val sideways = Animation("side", listOf(
            AnimationChannel(quat(q, q), "Hips", AnimationPath.ROTATION),
            AnimationChannel(vec3(0f, 0f, 0f, 2f, 0f, 0f), "Hips", AnimationPath.TRANSLATION),
        ), 1f, "side")
        val d = extract(sideways, 0f, 1f)
        assertEquals(0f, d.translation.x, 1e-4f)
        assertEquals(2f, d.translation.z, 1e-4f)
        assertEquals(2f, extract(sideways, 0f, 1f, on.copy(yaw = false)).translation.x, 1e-4f, "without yaw: model axes")
    }

    @Test
    fun Append_TurnsTheNextSpanByTheYawSoFar() {
        val a = RootDelta().apply { translation.set(0f, 0f, 1f); yaw = (PI / 2).toFloat() }
        val b = RootDelta().apply { translation.set(0f, 0f, 1f) }
        a.append(b)
        assertEquals(1f, a.translation.x, 1e-5f)
        assertEquals(1f, a.translation.z, 1e-5f)
    }

    @Test
    fun Pin_PlaysInPlace_KeepsTheBobAndTheLean() {
        val local = track(walk()).local(hips, 0.5f, Matrix4f())
        RootMotion.pin(local, hips, on)
        val p = local.getTranslation(Vector3f())
        assertEquals(0f, p.z, 1e-5f)
        assertEquals(1.1f, p.y, 1e-4f, "rest height plus the bob")
        val lean = Quaternionf().rotateX((PI / 6).toFloat())
        val m = Matrix4f().translation(0f, 1f, 0f).rotate(Quaternionf().rotateY((PI / 2).toFloat()).mul(lean))
        RootMotion.pin(m, hips, on)
        val r = m.getNormalizedRotation(Quaternionf())
        assertTrue(r.equals(lean, 1e-4f) || r.equals(Quaternionf(lean).scale(-1f), 1e-4f), "got $r")
        assertEquals(0f, RootMotion.heading(hips, m, Vector3f()), 1e-4f)
    }

    @Test
    fun Pin_AtAPlaceInTheWorld_PutsTheHipsOverIt_WhereverTheBodyIs() {
        val world = Matrix4f().translation(3f, 1f, -2f).rotateY(PI.toFloat())
        val axes = RootAxes(up = true, forward = true, place = Vector3f(3f, 1.4f, -2.5f)).drawnAt(world)
        val local = RootMotion.pin(track(walk()).local(hips, 0.5f, Matrix4f()), hips, axes)
        val seen = world.transformPosition(local.getTranslation(Vector3f()))
        assertEquals(1.4f + hips.restModel.m31(), seen.y, 1e-4f)
        assertEquals(-2.5f, seen.z, 1e-4f)
    }

    private fun machine(): AnimationStateMachine {
        val asset = AnimationControllerAsset("c", "walk", listOf(StateDef("walk", "walk")))
        return AnimationStateMachine(asset, mapOf("walk" to ClipMotion.of(walk(), sk)), sk.boneCount)
    }

    @Test
    fun StateMachine_GivesTheMovementOfEachUpdate_OnlyWhenAsked() {
        val m = machine()
        m.update(0.25f)
        assertTrue(m.rootDelta.isZero, "off: nothing extracted")
        m.rootMotion = hips to on
        m.update(0.25f)
        assertEquals(0.5f, m.rootDelta.translation.z, 1e-4f)
        m.update(0.75f) // 0.5 -> 1.25, across the loop
        assertEquals(1.5f, m.rootDelta.translation.z, 1e-4f)
    }
}

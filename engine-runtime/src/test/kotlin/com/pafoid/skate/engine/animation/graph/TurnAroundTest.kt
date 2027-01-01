package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs

/** A skater who goes the other way without turning round. */
class TurnAroundTest {
    private val skeleton = TestHumanoid.skeleton()

    private fun machine(): AnimationStateMachine {
        val names = listOf("ride", "push", "walk")
        val asset = AnimationControllerAsset(
            "skater", "ride", names.map { StateDef(it, "") },
            names.map { TransitionDef(null, it, listOf(TransitionCondition(it, ConditionOp.TRUE)), 0f) },
            turnAround = TurnAroundDef("backward", turning = listOf("push"), keeping = listOf("ride")),
        )
        return AnimationStateMachine(asset, mapOf("" to RestMotion.of(skeleton)), skeleton.boneCount).also {
            it.mirror = PoseMirror(skeleton)
            it.turnAround = PoseTurn(skeleton, "Spine")
        }
    }

    private fun AnimationStateMachine.go(state: String) {
        controller.states.forEach { parameters.setBool(it.name, it.name == state) }
        update(0.1f)
    }

    @Test
    fun aPushThatStartsBackward_TurnsHim_AndTheRideKeepsIt_UntilTheNextPush() {
        val machine = machine()
        machine.parameters.setFloat("backward", 1f)
        machine.update(0.1f)
        assertFalse(machine.turned)
        machine.go("push")
        machine.parameters.setFloat("backward", 0f)
        machine.go("ride")
        assertTrue(machine.turned && machine.mirrored)
        machine.go("push")
        assertFalse(machine.turned)
        machine.parameters.setFloat("backward", 1f)
        listOf("ride", "push", "walk").forEach { machine.go(it) }
        assertFalse(machine.turned)
    }

    @Test
    fun aBodyThatTurnsRound_TakesOverTheHalfTurn_InTheSameFrame() {
        val machine = machine()
        val hips = skeleton.rootBone.index
        var drawn = 0f
        fun facing(bodyYaw: Float): Quaternionf {
            machine.bodyTurned(bodyYaw - drawn)
            drawn = bodyYaw
            machine.update(0.02f)
            return machine.pose.toMatrix(hips, Matrix4f()).getNormalizedRotation(Quaternionf()).rotateLocalY(bodyYaw)
        }
        machine.parameters.setFloat("backward", 1f)
        facing(0f)
        machine.parameters.setBool("push", true)
        val before = facing(0f)
        val turned = facing(PI.toFloat())
        assertEquals(1f, abs(before.dot(turned)), 1e-3f)
        assertEquals(1f, abs(before.dot(facing(PI.toFloat()))), 1e-3f)
    }

    @Test
    fun aBoardTurnedHalfRound_IsTheSameBoard() {
        fun yaw(degrees: Int) = Quaternionf().rotationY((degrees * PI / 180).toFloat())
        fun same(turned: Int) = yaw(turned).let { MountPose.sameBoard(it, yaw(0), it) }

        assertEquals(1f, abs(same(180).dot(yaw(0))), 1e-3f)
        assertEquals(1f, abs(same(170).dot(yaw(-10))), 1e-3f)
        assertEquals(1f, abs(same(60).dot(yaw(60))), 1e-3f)
    }
}

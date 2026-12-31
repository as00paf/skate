package com.pafoid.skate.engine.animation.graph

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A clip that moves the mount, faded in and out of clips that leave it alone. */
class ClipMountPoseTest {
    private val out = MountPose()

    private fun rising(height: Float) = ClipMotion(
        "rising", 1f,
        mountTrack = { _, pose ->
            pose.position.set(0f, height, 0f)
            pose.rotation.rotationZ(HALF_TURN)
        },
    ) { _, _ -> }

    private fun machine() = AnimationStateMachine(
        AnimationControllerAsset(
            "skater", "ride", listOf(StateDef("ride", "ride"), StateDef("flip", "flip"), StateDef("spin", "spin")),
            listOf("ride", "flip", "spin").map {
                TransitionDef(null, it, listOf(TransitionCondition(it, ConditionOp.TRUE)), duration = 0.2f)
            },
        ),
        mapOf("ride" to ClipMotion("ride", 1f) { _, _ -> }, "flip" to rising(1f), "spin" to rising(3f)),
        1,
    )

    private fun AnimationStateMachine.ask(state: String) {
        listOf("ride", "flip", "spin").forEach { parameters.setBool(it, it == state) }
        update(0f)
    }

    @Test
    fun aClipWithoutAMountTrack_LeavesTheMountAlone() {
        assertEquals(0f, machine().mountPose(out))
    }

    @Test
    fun fadingIn_TheWeightGrowsAndThePoseIsTheClipsOwn() {
        val machine = machine()
        machine.ask("flip")
        machine.update(0.05f)

        assertEquals(0.25f, machine.mountPose(out), 1e-4f)
        assertEquals(1f, out.position.y, 1e-4f, "a clip without the mount does not pull it")
        assertEquals(-1f, out.rotation.transform(Vector3f(0f, 1f, 0f)).y, 1e-4f)
    }

    @Test
    fun betweenTwoClipsThatMoveIt_ItIsFullyTheirsAndInBetween() {
        val machine = machine()
        machine.ask("flip")
        machine.update(0.3f)
        machine.ask("spin")
        machine.update(0.1f)

        assertEquals(1f, machine.mountPose(out), 1e-4f)
        assertEquals(2f, out.position.y, 1e-3f)
    }

    @Test
    fun anInterruptedFade_StartsFromWhatWasShown() {
        val machine = machine()
        machine.ask("flip")
        machine.update(0.1f)
        val shown = machine.mountPose(out)
        machine.ask("ride")

        assertEquals(0.5f, shown, 1e-4f)
        assertEquals(shown, machine.mountPose(out), 1e-4f)
        assertEquals(1f, out.position.y, 1e-4f)
    }

    private companion object {
        const val HALF_TURN = Math.PI.toFloat()
    }
}

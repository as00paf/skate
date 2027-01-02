package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.player.BailCause
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.abs
import kotlin.math.atan2

class SkateClipBailTest {
    private class Watch(val stage: SkateClipStage) {
        private var before = BONES.map(stage::drawn)
        private var moved = BONES.map { Vector3f() }
        private var frame = 0
        var jump = 0f
        var jumpAt = ""
        var knock = 0f
        var stamp = 0f
        val clips = mutableListOf<String>()

        fun step(intent: SkateIntent? = null) {
            stage.step(intent)
            val now = BONES.map(stage::drawn)
            val moves = now.zip(before) { a, b -> Vector3f(a).sub(b) }
            val jumps = moves.zip(moved) { a, b -> a.distance(b) }
            val clip = stage.animator.stateMachine.orFail().leadState
            if (clips.lastOrNull() != clip) clips += clip
            val most = jumps.max()
            val knocked = stage.character.ragdoll.orFail().state in listOf(RagdollState.POWERED, RagdollState.RAGDOLL)
            if (knocked) knock = maxOf(knock, most)
            val swings = jumps.drop(2).take(2).max()
            stamp = maxOf(stamp, if (knocked) 0f else swings)
            if (!knocked && most > jump && most > swings) {
                jump = most
                jumpAt = "$frame in $clip, ${BONES[jumps.indexOf(most)]}"
            }
            frame++
            before = now
            moved = moves
        }
    }

    @ParameterizedTest
    @CsvSource(
        "REGULAR, 2, 90, 0.5, bail_run", "GOOFY, 2, 90, 0.5, bail_run", "REGULAR, 2, -90, 0.5, bail_run",
        "REGULAR, 5, 90, 0.5, bail_fall", "GOOFY, 5, -90, 0.5, bail_fall", "REGULAR, 4, 0, 5, bail_fall",
        "REGULAR, 3, 0, 0.3, KICKFLIP bail_run", "GOOFY, 3, 180, 0.3, KICKFLIP bail_run",
        "REGULAR, 6.5, 0, 0.3, KICKFLIP bail_fall",
    )
    fun aBadLanding_LeavesTheBoard(
        stance: PreferredStance, speed: Float, yaw: Float, height: Float, what: String
    ) = SkateClipStage(stance, 0f).use { stage ->
        val clip = what.substringAfter(' ')
        val trick = TrickType.KICKFLIP.takeIf { it.name in what }
        stage.skate.fakie = yaw > 90f
        stage.drop(Vector3f(0f, height, 0f), Vector3f(0f, 0f, speed), yaw)
        stage.skate.state = SkateState.AIR
        val watch = Watch(stage)
        watch.step(SkateIntent(airTrick = trick))
        var frames = 0
        while (stage.rider.mounted && frames++ < 90) watch.step(SkateIntent.NONE)
        assertFalse(stage.rider.mounted, "he rides on")
        endsOnHisFeet(watch, clip)
    }

    @ParameterizedTest
    @CsvSource("REGULAR, 30", "REGULAR, -30", "GOOFY, 30")
    fun aCrookedLanding_SkidsStraight(stance: PreferredStance, yaw: Float) = SkateClipStage(stance, 0f).use { stage ->
        stage.drop(Vector3f(0f, 0.6f, 0f), Vector3f(0f, 0f, 4f), yaw)
        stage.skate.state = SkateState.AIR
        fun off() = Math.toDegrees(MotionMath.yawOfRotation(stage.body.getRotation()).toDouble()) -
            Math.toDegrees(atan2(stage.body.linearVelocity.x, stage.body.linearVelocity.z).toDouble())
        val between = (0 until 90).map {
            stage.step(SkateIntent.NONE)
            assertTrue(stage.rider.mounted, "he bails")
            off()
        }
        assertTrue(stage.skate.landingCrooked > 0.5f, "it counts as ${stage.skate.landingCrooked} crooked")
        assertTrue(between.zipWithNext { a, b -> abs(a - b) }.max() < 8, "the board snaps straight")
        assertEquals(0.0, between.last(), 2.0)
    }

    @ParameterizedTest
    @CsvSource("LANDED_SIDEWAYS, 5, 90", "FELL_BACK, 4, 0", "FELL_BACK, 8, 0", "KNOCKED_OFF, 10, 0")
    fun theBoard_StopsWithinSixMetres(cause: BailCause, speed: Float, yaw: Float) =
        SkateClipStage(PreferredStance.REGULAR, 0f).use { stage ->
            stage.drop(Vector3f(0f, 0.1f, -20f), Vector3f(0f, 0f, speed), yaw)
            repeat(3) { stage.step(SkateIntent.NONE) }
            stage.character.bail()
            stage.skate.bailing.cause = cause
            while (stage.rider.mounted) stage.step()
            val from = stage.onBoard(Vector3f())
            val way = (0 until 480).map { stage.step().let { stage.onBoard(Vector3f()) } }
            val rolled = way.map { it.distance(from) }
            assertTrue(rolled.max() in 0.5f..6.3f, "it rolls ${rolled.max()} m")
            assertEquals(0f, way.last().distance(way[way.size - 30]), 0.02f, "it still rolls")
        }

    private fun endsOnHisFeet(watch: Watch, clip: String) {
        watch.jump = 0f
        watch.stamp = 0f
        val stage = watch.stage
        var nearest = Float.MAX_VALUE
        var frames = 0
        while (stage.character.state == "BAIL" && frames++ < 400) {
            watch.step()
            if (frames > 20) nearest = minOf(nearest, stage.drawn("Hips").distance(stage.onBoard(Vector3f())))
        }
        repeat(60) { watch.step() }
        assertTrue(clip in watch.clips, "${watch.clips}")
        assertNotEquals("BAIL", stage.character.state)
        assertTrue(watch.jump < MAX_JUMP, "a bone jumps ${watch.jump} m in frame ${watch.jumpAt}")
        assertTrue(watch.stamp < MAX_STAMP, "a foot jumps ${watch.stamp} m")
        assertTrue(watch.knock < MAX_KNOCK, "a bone jumps ${watch.knock} m as he falls")
        assertTrue(stage.drawn("Head").y > 1.4f, "he is not on his feet")
        val board = stage.onBoard(Vector3f())
        assertTrue(board.y in -0.05f..0.25f, "the board is at $board")
        assertTrue(nearest > 0.4f, "the board comes within $nearest m of his hips")
        assertEquals(RagdollState.ANIMATED, stage.character.ragdoll.orFail().state)
        stage.rider.requested = MountRequest.MOUNT
        repeat(200) { watch.step() }
        assertTrue(stage.rider.mounted, "he can not get back on")
    }

    private companion object {
        val BONES = listOf("Hips", "Head", "LeftFoot", "RightFoot", "LeftHand", "RightHand")
        const val MAX_JUMP = 0.12f
        const val MAX_STAMP = 0.22f
        const val MAX_KNOCK = 0.3f
    }
}

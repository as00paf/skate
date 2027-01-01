package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.skate.input.PushFoot
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource

class SkateRollClipsTest {
    private val balls = listOf("LeftToeBase", "RightToeBase")

    @ParameterizedTest
    @CsvSource(
        "REGULAR, RIGHT, 0.5", "REGULAR, RIGHT, 2", "REGULAR, RIGHT, 3.75", "REGULAR, RIGHT, 7",
        "REGULAR, LEFT, 0.5", "REGULAR, LEFT, 3", "REGULAR, LEFT, 7", "GOOFY, LEFT, 5", "GOOFY, RIGHT, 5",
    )
    fun thePushingFoot_StandsStillOnTheGround(stance: PreferredStance, foot: PushFoot, speed: Float) {
        SkateClipStage(stance, 0f).use { stage ->
            stage.skate.push.acceleration = 0f
            stage.skate.push.maxSpeed = 20f
            val spots = mutableListOf<List<Vector3f>>(mutableListOf())
            var down = false
            repeat(PUSH_FRAMES) {
                stage.body.linearVelocity = Vector3f(0f, stage.body.linearVelocity.y, speed)
                stage.step(SkateIntent(pushHeld = true, pushFoot = foot))
                val held = stage.held()
                assertTrue(held in setOf(emptyList(), listOf(foot.ordinal)), "the feet $held stand on the ground")
                if (held.isNotEmpty()) {
                    if (!down) spots += mutableListOf<Vector3f>()
                    val ball = stage.model.transformPosition(stage.at(balls[foot.ordinal]))
                    spots[spots.lastIndex] = spots.last() + ball
                }
                down = held.isNotEmpty()
            }
            val strides = spots.filter { it.size > 2 }

            assertTrue(strides.size >= 2, "he pushes ${strides.size} times")
            val slide = strides.maxOf { stride -> stride.maxOf { it.distance(stride.first()) } }
            assertTrue(slide < MAX_SLIDE, "the foot slides $slide m")
        }
    }

    @ParameterizedTest
    @EnumSource(PreferredStance::class)
    fun pushRideCarveAndBrake_FlowWithoutAJump(stance: PreferredStance) {
        SkateClipStage(stance, 0f).use { stage ->
            val push = SkateIntent(pushHeld = true)
            val mongo = SkateIntent(pushHeld = true, pushFoot = PushFoot.entries.single { it.isMongo(stance) })
            val brake = SkateIntent(brakeHeld = true)
            val steps = listOf(
                100 to brake, 20 to SkateIntent.NONE, 110 to push, 60 to SkateIntent.NONE,
                60 to turn(1f), 60 to turn(-1f),
                22 to push, 40 to brake, 70 to mongo, 90 to SkateIntent.NONE, 15 to brake, 60 to push, 8 to brake,
                90 to SkateIntent.NONE,
            )
            val seen = linkedSetOf<String>()
            var before = BONES.map(stage::at)
            for ((frames, intent) in steps) repeat(frames) { i ->
                stage.step(intent)
                val now = BONES.map(stage::at)
                val state = stage.animator.stateMachine.orFail().leadState
                seen += state
                val step = before.zip(now) { a, b -> a.distance(b) }
                val where = "in a frame of $state, frame $i of $intent"
                assertTrue(step.take(BODY).max() < MAX_BODY_STEP, "the body moves ${step.take(BODY)} m $where")
                assertTrue(step.max() < MAX_STEP, "a hand or a foot moves $step m $where")
                before = now
            }

            assertEquals(
                setOf(
                    "ride", "ride_idle", "push_start", "push", "push_mongo", "brake_in", "brake", "brake_out",
                ),
                seen,
            )
        }
    }

    @ParameterizedTest
    @CsvSource("REGULAR, 1", "GOOFY, -1")
    fun heLeansIntoTheTurn_OverHisToesOrHisHeels(stance: PreferredStance, toes: Float) {
        for (steer in listOf(1f, -1f)) SkateClipStage(stance, 0f).use { stage ->
            stage.body.linearVelocity = Vector3f(0f, 0f, 5f)
            repeat(40) { stage.step(turn(steer)) }

            assertEquals(steer * toes, stage.skate.carve, 0.05f)
            val aside = stage.at("Hips").x - stage.at("LeftFoot").add(stage.at("RightFoot")).mul(0.5f).x
            assertTrue(aside * steer < -0.08f, "steering $steer, his hips are $aside m aside")
        }
    }

    private fun turn(steer: Float) = SkateIntent(move = Vector2f(steer, 0f))

    private companion object {
        const val PUSH_FRAMES = 260
        const val MAX_SLIDE = 0.05f
        const val BODY = 2
        const val MAX_BODY_STEP = 0.055f
        const val MAX_STEP = 0.14f
        val BONES = listOf("Hips", "Head", "LeftFoot", "RightFoot", "LeftHand", "RightHand")
    }
}

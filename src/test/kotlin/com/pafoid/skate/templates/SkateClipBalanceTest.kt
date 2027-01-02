package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.player.ManualType
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.abs
import kotlin.math.hypot

class SkateClipBalanceTest {
    private class Watch(val stage: SkateClipStage) {
        private val soles = ShoeSoles(stage.pose.skeleton)
        private var before = BONES.map(stage::at)
        var fastest = 0f
        var fastestAt = ""
        var offTheDeck = 0f

        fun step(intent: SkateIntent) {
            stage.step(intent)
            val now = BONES.map(stage::at)
            val moved = before.zip(now) { a, b -> a.distance(b) }.max()
            val state = stage.animator.stateMachine.orFail().leadState
            if (moved > fastest) fastestAt = state
            fastest = maxOf(fastest, moved)
            offTheDeck = maxOf(offTheDeck, soles.heights(stage.pose, stage.toBoard()).maxOf { abs(it) })
            before = now
        }

        fun assertSmooth() {
            assertTrue(fastest < MAX_STEP, "a bone moves $fastest m in a frame in $fastestAt")
            assertTrue(offTheDeck < MAX_OFF, "a sole is $offTheDeck m off the deck")
        }
    }

    @ParameterizedTest
    @CsvSource(
        "REGULAR, MANUAL, 1, manual", "GOOFY, MANUAL, 1, manual", "REGULAR, MANUAL, -1, manual",
        "REGULAR, NOSE_MANUAL, 1, nose_manual", "GOOFY, NOSE_MANUAL, 1, nose_manual",
        "GOOFY, NOSE_MANUAL, -1, nose_manual",
    )
    fun aManual_HasTwoWheelsUp(stance: PreferredStance, type: ManualType, way: Float, clip: String) =
        SkateClipStage(stance, 0f).use { stage ->
            stage.skate.fakie = way < 0f
            stage.body.linearVelocity = Vector3f(0f, 0f, 4f * way)
            repeat(30) { stage.step(SkateIntent.NONE) }
            val watch = Watch(stage)
            var lowest = Float.MAX_VALUE
            var highest = 0f
            repeat(150) { frame ->
                watch.step(SkateIntent(manualHeld = true, manual = type))
                val (front, back) = listOf(1f, -1f)
                    .map { stage.onBoard(Vector3f(0f, 0f, it * SkateboardShape.TRUCK_Z)).y }
                val (up, down) = if (type == ManualType.MANUAL) front to back else back to front
                if (frame > 30) lowest = minOf(lowest, up)
                highest = maxOf(highest, abs(down))
            }
            assertEquals(SkateState.MANUAL, stage.skate.state)
            assertEquals(clip, stage.animator.stateMachine.orFail().currentState)
            assertTrue(lowest > 0.04f, "the wheels are only $lowest m up")
            assertTrue(highest < 0.01f, "the other wheels are $highest m off the ground")
            repeat(40) { watch.step(SkateIntent.NONE) }
            watch.assertSmooth()
        }

    @ParameterizedTest
    @CsvSource(
        "REGULAR, 0, 0, grind", "GOOFY, 0, 0, grind", "REGULAR, 0, 180, grind", "REGULAR, 0, 12, grind",
        "REGULAR, -1, 0, five_o", "GOOFY, -1, 0, five_o", "REGULAR, -1, 180, five_o",
        "REGULAR, 1, 0, nosegrind", "GOOFY, 1, 0, nosegrind", "GOOFY, 1, 180, nosegrind",
        "REGULAR, 0, 80, boardslide", "GOOFY, 0, -80, boardslide",
        "REGULAR, 0, -80, boardslide_back", "GOOFY, 0, 80, boardslide_back",
    )
    fun aGrind_LiesOnTheRail(stance: PreferredStance, lean: Float, yaw: Float, clip: String) =
        SkateClipStage(stance, 0f, obstacles = { prefabs ->
            (0 until RAILS).map { prefabs.spawn(PrefabType.RAIL, Vector3f(0f, 0f, 2f * it)) }
        }).use { stage ->
            stage.skate.fakie = yaw > 90f
            stage.drop(Vector3f(-0.05f, TOP + 0.6f, -1f), Vector3f(0.3f, 0f, 4f), yaw)
            stage.skate.state = SkateState.AIR
            val watch = Watch(stage)
            var frames = 0
            while (stage.skate.state != SkateState.GRIND && frames++ < 60) watch.step(asked(lean))
            assertEquals(SkateState.GRIND, stage.skate.state)
            val off = mutableListOf<Float>()
            repeat(90) { frame ->
                watch.step(asked(lean))
                if (frame == 0) watch.fastest = 0f
                val touching = TOUCHES.getValue(clip).map { stage.onBoard(Vector3f(0f, it.y, it.z)) }
                off += touching.maxOf { abs(hypot(it.x, it.y - BAR) - RADIUS) }
            }
            assertEquals(clip, stage.animator.stateMachine.orFail().currentState)
            assertTrue(off.drop(15).max() < 0.012f, "it is ${off.drop(15).max()} m off the rail")
            val ends = listOf(1f, -1f).map { stage.onBoard(Vector3f(0f, 0f, it * SkateboardShape.TRUCK_Z)).y - TOP }
            if (clip == "five_o") assertTrue(ends[0] > 0.05f, "the front wheels are ${ends[0]} m up")
            if (clip == "nosegrind") assertTrue(ends[1] > 0.05f, "the back wheels are ${ends[1]} m up")
            repeat(50) { watch.step(SkateIntent.NONE) }
            watch.assertSmooth()
        }

    @ParameterizedTest
    @CsvSource(
        "REGULAR, LEDGE, 0.4, 0, grind", "REGULAR, LEDGE, 0.55, 80, boardslide", "GOOFY, LEDGE, 0, 80, boardslide_back",
        "REGULAR, HANDRAIL, 0, 0, grind", "REGULAR, HANDRAIL, 0.05, 80, boardslide",
        "REGULAR, HANDRAIL, 0, -80, boardslide_back", "GOOFY, HANDRAIL, 0, -80, boardslide",
        "REGULAR, HANDRAIL, 0, 180, grind", "REGULAR, HANDRAIL, 0, 100, boardslide",
    )
    fun aGrind_HoldsToTheEnd(stance: PreferredStance, type: PrefabType, x: Float, yaw: Float, clip: String) =
        SkateClipStage(stance, 0f, obstacles = { prefabs ->
            when (type) {
                PrefabType.LEDGE -> (0 until RAILS).map { prefabs.spawn(type, Vector3f(0f, 0f, it.toFloat())) }
                else -> listOf(
                    prefabs.spawn(type, Vector3f(0f, 0f, 2f)),
                    prefabs.spawn(PrefabType.STAIRS_5, Vector3f(1.05f, 0f, 2f)),
                )
            }
        }).use { stage ->
            val ledge = type == PrefabType.LEDGE
            val from = if (ledge) Vector3f(x, 0.95f, -0.7f) else Vector3f(x, 2f, 0.7f)
            val end = if (ledge) 3.5f else 3.2f
            stage.skate.fakie = yaw > 90f
            stage.drop(from, Vector3f(0f, 0f, 3.2f), yaw)
            stage.skate.state = SkateState.AIR
            val watch = Watch(stage)
            val states = mutableListOf<SkateState>()
            var falling = 0f
            var played: String? = null
            repeat(130) {
                watch.step(SkateIntent.NONE)
                val state = stage.skate.state
                val before = states.lastOrNull()
                if (state != states.lastOrNull()) states += state
                if (state == SkateState.GRIND) played = stage.animator.stateMachine?.currentState
                val speed = stage.body.linearVelocity.y
                if (state == SkateState.AIR && SkateState.GRIND in states) {
                    if (states.last() != before) assertTrue(stage.onBoard(Vector3f()).z > end - 0.1f, "off early")
                    assertTrue(speed - falling in -1f..0f, "his fall goes from $falling to $speed m/s in a frame")
                }
                falling = if (state == SkateState.AIR || state == SkateState.GRIND) speed else 0f
            }
            assertEquals(listOf(SkateState.AIR, SkateState.GRIND, SkateState.AIR, SkateState.RIDE), states)
            assertEquals(clip, played)
            assertEquals(yaw > 90f, stage.skate.fakie)
            watch.assertSmooth()
        }

    private fun asked(lean: Float) = SkateIntent(move = Vector2f(0f, lean))

    private companion object {
        const val RAILS = 4
        const val BAR = 0.55f
        const val RADIUS = 0.05f
        const val TOP = BAR + RADIUS
        const val MAX_STEP = 0.12f
        const val MAX_OFF = 0.025f
        const val HANGER = 0.029f
        val FRONT_TRUCK = Vector3f(0f, HANGER, SkateboardShape.TRUCK_Z)
        val BACK_TRUCK = Vector3f(0f, HANGER, -SkateboardShape.TRUCK_Z)
        val MIDDLE = Vector3f(0f, SkateboardShape.DECK_BOTTOM, 0f)
        val TOUCHES = mapOf(
            "grind" to listOf(FRONT_TRUCK, BACK_TRUCK), "five_o" to listOf(BACK_TRUCK),
            "nosegrind" to listOf(FRONT_TRUCK),
            "boardslide" to listOf(MIDDLE), "boardslide_back" to listOf(MIDDLE),
        )
        val BONES = listOf("Hips", "Head", "LeftFoot", "RightFoot", "LeftHand", "RightHand")
    }
}

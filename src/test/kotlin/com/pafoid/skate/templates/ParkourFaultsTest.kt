package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs

class ParkourFaultsTest {
    private val swing = ParkourFlowCourses.singles.first { it.name == "swing" }

    private fun ParkourCourse.runner() =
        requireNotNull(requireNotNull(engine.sceneManager.currentScene).findFirstByName(ParkourTemplate.RUNNER))

    private fun ParkourCourse.thrown(after: Int, steers: Boolean): Float {
        var bar = 0f
        var letGo = -1
        val frames = ParkourFlow(this).record(
            FlowRun("swing", swing.boxes, 220, swing.from) {
                run(letGo < 0 || steers)
                tapOnce(CharacterActions.JUMP, whenever = z < -7f)
                if (framesIn(TraversalState.SWING) == after && letGo < 0) {
                    letGo = now.index
                    bar = requireNotNull(runner().requireComponent<TraversalComponent>().barHold).hands.z
                    tapOnce(CharacterActions.JUMP, "off", true)
                }
            },
        )
        val off = frames.first { it.index > letGo && it.move == TraversalState.NONE }.index
        return bar - frames.first { it.index > off + LEAVES && it.grounded }.feet.z
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Swing_LetGoAnywhereInItsForwardHalf_Lands5To10MetresFromTheBar(backend: PhysicsBackend) =
        ParkourCourse(backend).use { course ->
            val thrown = (2..26 step 6).flatMap { at ->
                listOf(true, false).map { "$at, stick $it" to course.thrown(at, it) }
            }
            assertEquals(emptyList<Any>(), thrown.filter { it.second !in 5f..10f })
        }

    private fun ParkourCourse.playFirst(
        title: String, row: Int, size: String? = null, each: () -> Unit = {},
    ): Vector3f {
        val place = ParkourLab.places(row - 1).first {
            it.station.title == title && (size == null || it.station.size == listOf(size))
        }
        val drive = place.station.drives.first()
        val input = drive.events.map { e ->
            val what = e.value?.let { """"value": $it""" } ?: """"press": ${e.press}"""
            """{"frame": ${e.frame}, "action": "${e.action}", $what}"""
        }
        val pad = Vector3f(place.origin).add(place.station.pad).add(0f, 0.05f, 0f)
        return play(pad, drive.frames, input) { _, _ -> each() }.last().feet.sub(place.origin, Vector3f())
    }

    @Test
    fun CrossSlope_AtTheLimit_HeWalksAcrossOnJolt() = ParkourCourse(PhysicsBackend.JOLT).use { course ->
        val end = course.playFirst("slope_across", row = 2, size = degrees(35f))
        assertTrue(end.z < -6f && abs(end.x) < 0.5f && abs(end.y) < 0.1f, "ends at $end")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Crate_PushedAlong_HeKeepsWalking(backend: PhysicsBackend) = ParkourCourse(backend).use { course ->
        val other = ArrayList<String>()
        var frame = 1
        course.playFirst("move_crate", row = 12) {
            val now = course.runner().requireComponent<LocomotionComponent>()
            if (++frame in WALKS && (now.state != LocomotionState.WALK || now.balancing)) {
                other += "$frame: ${now.state}, balances ${now.balancing}"
            }
        }
        assertTrue(frame > WALKS.last)
        assertEquals(emptyList<String>(), other)
    }

    private companion object {
        const val LEAVES = 3
        val WALKS = 60..235
    }
}

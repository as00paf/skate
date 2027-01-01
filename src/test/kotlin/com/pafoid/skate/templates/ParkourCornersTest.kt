package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs

class ParkourCornersTest {
    private class Skin(val turning: Boolean, val deep: Map<CharacterSkin.Part, Float>)

    private class Seen(val frames: List<FlowFrame>, val skins: List<Skin>)

    private val skins = listOf("jimbo", "james").map { CharacterSkin("assets/Models/$it.glb") }

    private fun ParkourCourse.shimmied(run: FlowRun): Seen {
        fun into(p: Vector3f) = run.boxes.maxOf { b ->
            val aside = minOf(p.x - b.min.x, b.max.x - p.x)
            minOf(aside, minOf(p.z - b.min.z, b.max.z - p.z, b.max.y - p.y))
        }
        val seen = ArrayList<Skin>()
        val frames = ParkourFlow(this).record(
            FlowRun(run.name, run.boxes, run.frames, run.from) {
                run.drive(this)
                val scene = requireNotNull(engine.sceneManager.currentScene)
                val runner = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
                if (now.move == TraversalState.SHIMMY) {
                    val normal = requireNotNull(runner.requireComponent<TraversalComponent>().hold).normal
                    val turning = minOf(abs(normal.x), abs(normal.z)) > SQUARE
                    skins.mapTo(seen) { Skin(turning, it.deepest(runner, ::into)) }
                }
            },
        )
        return Seen(frames, seen)
    }

    private fun over(what: String, seen: Float, most: Float) = if (seen > most) "$what $seen, at most $most" else null

    private fun List<Skin>.deepest(part: CharacterSkin.Part) = maxOf { it.deep.getValue(part) } * 100f

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Shimmy_FlowsRoundCorners_WithTheHandsOnTheEdge(backend: PhysicsBackend) = ParkourCourse(backend).use { course ->
        val worse = ParkourFlowCourses.corners.flatMap { run ->
            val seen = course.shimmied(run)
            val frames = seen.frames
            val turned = abs(frames.last().feet.z - frames.first { it.move == TraversalState.HANG }.feet.z)
            assertTrue(turned > 1f, "${run.name}: not round, at ${frames.last().feet}")
            val along = frames.drop(frames.indexOfFirst { it.move == TraversalState.HANG } + FADED)
            val hands = along.flatMap { f -> HANDS.map { f.bones.getValue(it).y } }
            val (turning, straight) = seen.skins.partition { it.turning }
            listOfNotNull(
                over("${run.name}: the pose pops by cm", FlowMetrics.pop(along), 15f),
                over("${run.name}: a fade turns by degrees", FlowMetrics.fadeTurn(along), 20f),
                over("${run.name}: the body's step changes by cm", FlowMetrics.jolt(along), 10f),
                over("${run.name}: the camera moves by m", FlowMetrics.cameraStep(along), 0.3f),
                over("${run.name}: a wrist is under its place by cm", (WRIST - hands.min()) * 100f, 3f),
                over("${run.name}: past it a hand is in the wall by cm", straight.deepest(CharacterSkin.Part.HAND), 1f),
                over("${run.name}: a hand is in the corner by cm", turning.deepest(CharacterSkin.Part.HAND), 3f),
                over("${run.name}: a foot is in the corner by cm", turning.deepest(CharacterSkin.Part.FOOT), 8f),
                over("${run.name}: a shin is in the corner by cm", turning.deepest(CharacterSkin.Part.SHIN), 5f),
            )
        }
        assertEquals(emptyList<String>(), worse)
    }

    private companion object {
        val HANDS = listOf(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND)
        const val FADED = 20
        const val WRIST = 2.03f

        const val SQUARE = 0.03f
    }
}

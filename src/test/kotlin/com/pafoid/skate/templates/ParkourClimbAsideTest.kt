package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.traversal.TraversalGoals
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class ParkourClimbAsideTest {
    private class Seen(val frames: List<FlowFrame>, val slips: List<Slip>)

    private class Slip(val limb: String, val frame: Int, val cm: Float)

    private fun over(what: String, seen: Float, most: Float) = if (seen > most) "$what $seen, at most $most" else null

    private fun ParkourCourse.climbed(run: FlowRun): Seen {
        val slips = ArrayList<Slip>()
        var last = emptyMap<String, Vector3f>()
        val frames = ParkourFlow(this).record(
            FlowRun(run.name, run.boxes, run.frames, run.from, run.tilts) {
                run.drive(this)
                val scene = requireNotNull(engine.sceneManager.currentScene)
                val runner = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
                val grips = runner.requireComponent<TraversalComponent>().grips
                if (now.move == TraversalState.WALL_CLIMB) {
                    grips.filter { it.weight == 1f && it.position == last[it.name] }.mapTo(slips) {
                        val bone = now.bones.getValue(LIMBS.getValue(it.name))
                        Slip(it.name, now.index, it.position.distance(bone) * 100f)
                    }
                }
                last = grips.associate { it.name to Vector3f(it.position) }
            },
        )
        return Seen(frames, slips)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun ClimbingSideways_GoesFromEndToEnd_AndTheLimbsThatHoldStay(backend: PhysicsBackend) =
        ParkourCourse(backend).use { course ->
            val worse = ParkourFlowCourses.asides.flatMap { run ->
                val seen = course.climbed(run)
                val frames = seen.frames
                val first = frames.indexOfFirst { it.move == TraversalState.WALL_CLIMB }
                assertTrue(first > 0, "${run.name}: climbs")
                val climb = frames.drop(first + FADED).takeWhile { it.move == TraversalState.WALL_CLIMB }
                val worst = seen.slips.filter { it.frame > climb.first().index }.maxBy { it.cm }
                val right = climb.maxOf { it.feet.x }
                val left = climb.minOf { it.feet.x }
                val sideways = climb.filter { it.shown.startsWith(TraversalComponent.WALL_SIDE) }
                val steps = sideways.zipWithNext().filter { (a, b) -> b.index == a.index + 1 }
                val speed = steps.maxOf { (a, b) -> b.feet.distance(a.feet) * 60f }
                listOfNotNull(
                    "${run.name}: goes from $left to $right"
                        .takeIf { left !in -1.45f..-1.35f || right !in 1.35f..1.45f },
                    "${run.name}: ends at ${frames.last().feet}".takeIf { frames.last().feet.y < 3.7f },
                    over("${run.name}: m/s", speed, 0.65f),
                    over("${run.name}: in frame ${worst.frame} a ${worst.limb} that holds is off by cm", worst.cm, 3f),
                    over("${run.name}: the pose pops by cm", FlowMetrics.pop(climb), 15f),
                    over("${run.name}: a fade turns by degrees", FlowMetrics.fadeTurn(climb), 20f),
                    over("${run.name}: the body's step changes by cm", FlowMetrics.jolt(climb), 10f),
                    over("${run.name}: the camera moves by m", FlowMetrics.cameraStep(climb), 0.3f),
                )
            }
            assertEquals(emptyList<String>(), worse)
        }

    private companion object {
        const val FADED = 20
        val LIMBS = mapOf(
            TraversalGoals.LEFT_HAND to HumanoidBone.LEFT_HAND, TraversalGoals.RIGHT_HAND to HumanoidBone.RIGHT_HAND,
            TraversalGoals.LEFT_FOOT to HumanoidBone.LEFT_FOOT, TraversalGoals.RIGHT_FOOT to HumanoidBone.RIGHT_FOOT,
        )
    }
}

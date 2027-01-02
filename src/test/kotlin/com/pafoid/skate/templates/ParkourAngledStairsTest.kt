package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs

class ParkourAngledStairsTest {
    private val place = ParkourLab.places(0).single { it.station.title == "stairs_angled" }

    private fun LabBlock.isUnderTheShoes(at: Vector3f): Boolean {
        val from = Vector3f(at).sub(place.origin).sub(center).rotateY(-Math.toRadians(rotation.y.toDouble()).toFloat())
        return abs(from.x) <= half.x + HALF_SHOE && abs(from.z) <= half.z + HALF_SHOE
    }

    private fun under(at: Vector3f): Float =
        place.station.blocks.filter { it.isUnderTheShoes(at) }.maxOfOrNull { it.max.y } ?: 0f

    private fun ParkourCourse.faults(start: Float, sprints: Boolean): List<String> {
        val from = Vector3f(place.origin).add(place.station.pad).add(0f, 0.05f, -start)
        val frames = play(from, if (sprints) 110 else 290, emptyList()) { at, input ->
            val goes = at.feet.z > place.origin.z - FAR
            input.set(CharacterActions.SPRINT, if (sprints && goes) 1f else 0f)
            input.set(CharacterActions.MOVE_Y, if (goes) 1f else 0f)
        }.drop(SETTLED)
        val name = "${if (sprints) "run" else "walk"} from $start"
        val high = frames.maxBy { it.feet.y - under(it.feet) }
        val over = high.feet.y - under(high.feet)
        val end = frames.last().feet
        return listOfNotNull(
            "$name: $over m over the step at ${place.origin.z - high.feet.z}".takeIf { over > 0.15f },
            "$name: ends at $end".takeIf { end.y < 0.7f },
        )
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun StairsMetAt45Degrees_KeepHisFeetOnTheSteps(backend: PhysicsBackend) = ParkourCourse(backend).use { course ->
        val faults = listOf(true, false).flatMap { sprints ->
            (0 until 10).flatMap { course.faults(it * 0.093f, sprints) }
        }
        assertEquals("", faults.joinToString("\n"))
    }

    private companion object {
        const val FAR = 2.5f
        const val HALF_SHOE = 0.15f
        const val SETTLED = 10
    }
}

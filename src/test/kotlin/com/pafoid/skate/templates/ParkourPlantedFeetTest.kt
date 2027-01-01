package com.pafoid.skate.templates

import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class ParkourPlantedFeetTest {
    private fun ParkourCourse.slides(name: String, drive: FlowPilot.() -> Unit): Pair<List<Float>, Float> {
        val shoes = RunnerShoes()
        val seen = ArrayList<PlantedFeet.Seen>()
        val frames = ParkourFlow(this).record(
            FlowRun(name, emptyList(), FRAMES) {
                drive()
                val scene = requireNotNull(engine.sceneManager.currentScene)
                val soles = shoes.of(requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER)))
                seen += PlantedFeet.Seen(now.feet, soles)
            },
        )
        return PlantedFeet.slides(seen.drop(SPEEDING_UP), frames.last().feet.y) to FlowMetrics.pop(frames)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun PlantedShoe_StaysWhereItIs_InWalkAndRun(backend: PhysicsBackend) = ParkourCourse(backend).use { course ->
        val gaits = listOf(
            Triple("walk", 0.95f) { pilot: FlowPilot -> pilot.walk() },
            Triple("run", 0.3f) { pilot: FlowPilot -> pilot.run() },
        )
        for ((name, planted, drive) in gaits) {
            val (slides, pop) = course.slides(name) { drive(this) }
            assertTrue(slides.size > (FRAMES - SPEEDING_UP) * planted, "$name: planted in ${slides.size} frames")
            assertTrue(slides.max() <= 0.15f, "$name: a planted shoe slides by ${slides.max()} of the speed")
            assertTrue(pop <= 8f, "$name: the pose pops by $pop cm")
        }
    }

    private companion object {
        const val FRAMES = 240
        const val SPEEDING_UP = 60
    }
}

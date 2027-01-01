package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.VehicleDriverState
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource

class RacingOpponentsTest {
    @ParameterizedTest
    @CsvSource("BULLET, ${RacingTemplate.LAPS}", "JOLT, 1")
    fun `four drivers race without a pile-up, and the best gains places`(backend: PhysicsBackend, laps: Int) =
        RacingField(backend, listOf(0.4f, 0.55f, 0.7f, 1f)).use { field ->
            val finished = race(field, laps)
            println("$backend, $laps laps: $finished")
            assertEquals(field.cars.size, finished.size, "$backend: $finished")
            assertTrue(finished.keys.indexOf(field.cars.last().name) < 2, "$backend: $finished")
        }

    private fun race(field: RacingField, laps: Int): Map<String, Float> {
        val finished = mutableMapOf<String, Float>()
        val stoodFor = mutableMapOf<String, Int>()
        var step = 0
        while (finished.size < field.cars.size && step++ < laps * SLOWEST_LAP) {
            field.step()
            for (car in field.cars.filter { it.name !in finished }) {
                stoodFor[car.name] = raced(car, stoodFor[car.name] ?: 0)
                if (car.driver.lap > laps) finished[car.name] = step * RacingDrive.DT
            }
        }
        return finished
    }

    private fun raced(car: RacingField.Car, stoodFor: Int): Int {
        val at = "${car.name} at ${car.driver.distance} m, lap ${car.driver.lap}"
        assertTrue(!car.recovering && car.upright > 0.9f, "$at had to recover")
        assertTrue(car.surfaces.all { it in ROAD_SURFACES }, "$at on ${car.surfaces}")
        assertTrue(stoodFor < 2 * 60, "$at stands")
        return if (car.speed < STANDING) stoodFor + 1 else 0
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `a stuck, an overturned and a lost car get back to racing`(backend: PhysicsBackend) {
        val road = RacingTrack.at(250f)
        val barrier = RacingRoad.barrier(250f, RoadSide.LEFT)
        val places = mapOf(
            "nose to the barrier" to (road.beside(barrier - 2.6f) to Vector3f(0f, 90f, 0f)),
            "on its roof" to (road.beside(0f) to Vector3f(0f, 0f, 180f)),
            "behind the barrier" to (road.beside(barrier + 15f) to Vector3f()),
        )
        for ((what, place) in places) RacingField(backend, listOf(0.5f)).use { field ->
            val car = field.cars.single()
            field.step(60)
            field.place(car, place.first.add(0f, RacingTemplate.START_HEIGHT, 0f), place.second)
            var recovered = false
            repeat(10 * 60) {
                field.step()
                recovered = recovered || car.recovering
            }
            val beside = RacingTrack.distance(car.position.x, car.position.z)
            val now = "$backend, $what: ${car.driver.state} at ${car.speed} m/s, $beside m beside the line"
            assertTrue(recovered && car.driver.state == VehicleDriverState.DRIVING, now)
            assertTrue(car.speed > 5f && beside < RacingTrack.HALF_WIDTH && car.upright > 0.9f, now)
        }
    }

    private companion object {
        const val SLOWEST_LAP = 90 * 60
        const val STANDING = 1f
        val ROAD_SURFACES = setOf(SurfaceTypes.ASPHALT.id, SurfaceTypes.CONCRETE.id)
    }
}

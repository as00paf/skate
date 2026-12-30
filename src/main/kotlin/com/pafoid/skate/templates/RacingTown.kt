package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f

internal class RacingTown(private val props: RacingProps) {

    fun build(): List<GameObject> = streets() + buildings() + lamps() + parkedCars()

    private fun tile(name: String, model: String, x: Float, z: Float, yaw: Float): GameObject {
        val scale = Vector3f(TILE / 2f, STREET_HEIGHT, TILE / 2f)
        return props.prop(name, Vector3f(x, ROAD_TOP - 0.1f * STREET_HEIGHT, z), props.pack(model), yaw, scale)
    }

    private fun streets(): List<GameObject> {
        val straights = INNER_ROWS.flatMap { z -> listOf(WEST to z, EAST to z) }.mapIndexed { i, (x, z) ->
            tile("Street_$i", RacingModels.STREET, x, z, 90f)
        }
        val near = ROWS.first()
        val far = ROWS.last()
        return straights + listOf(
            tile("StreetCorner_0", RacingModels.STREET_CORNER, WEST, near, 0f),
            tile("StreetCorner_1", RacingModels.STREET_CORNER, EAST, near, -90f),
            tile("StreetCorner_2", RacingModels.STREET_CORNER, EAST, far, 180f),
            tile("StreetCorner_3", RacingModels.STREET_CORNER, WEST, far, 90f),
        )
    }

    private fun buildings(): List<GameObject> {
        val block = (1..5).map { (WEST + EAST) / 2f to ROWS.first() + it * BUILDING_EVERY }
        val outside = (0..6).flatMap { i ->
            listOf(WEST - SETBACK, EAST + SETBACK).map { it to ROWS.first() + i * BUILDING_EVERY }
        }
        return (block + outside).mapIndexed { i, (x, z) -> props.building("Building_$i", i * 2 + i / 3, x, z) }
    }

    private fun lamps(): List<GameObject> = INNER_ROWS.flatMapIndexed { i, z ->
        listOf(
            props.lamp("TownLamp_West_$i", WEST + KERB, z, 90f),
            props.lamp("TownLamp_East_$i", EAST - KERB, z, -90f),
        )
    }

    private fun parkedCars(): List<GameObject> {
        val scale = Vector3f(CAR_SCALE)
        return listOf(
            props.prop("Taxi", Vector3f(EAST + LANE, ROAD_TOP, 118f), props.pack(RacingModels.TAXI), scale = scale),
            props.prop("Parked", Vector3f(WEST - LANE, ROAD_TOP, 150f), props.pack(RacingModels.PARKED), 180f, scale),
        )
    }

    companion object {
        private const val TILE = 36f
        private const val STREET_HEIGHT = 3f
        private const val ROAD_TOP = 0.1f
        private const val WEST = -100f
        private const val EAST = -64f
        private const val SETBACK = 12.5f
        private const val BUILDING_EVERY = 24f
        private const val KERB = 6.8f
        private const val LANE = 3.5f
        private const val HALF_TILE = TILE / 2f + 3f
        private val ROWS = (0..4).map { 60f + it * TILE }
        private val INNER_ROWS = ROWS.drop(1).dropLast(1)

        fun covers(x: Float, z: Float) =
            x in WEST - HALF_TILE..EAST + HALF_TILE && z in ROWS.first() - HALF_TILE..ROWS.last() + HALF_TILE
    }
}

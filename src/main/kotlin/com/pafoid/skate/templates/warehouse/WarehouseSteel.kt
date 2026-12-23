package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.templates.LatheRing
import com.pafoid.skate.templates.lathe
import com.pafoid.skate.templates.warehouse.WarehouseLayout.DOOR
import com.pafoid.skate.templates.warehouse.WarehouseLayout.EAVES
import com.pafoid.skate.templates.warehouse.WarehouseLayout.FENCE_HEIGHT
import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL_LAMPS
import com.pafoid.skate.templates.warehouse.WarehouseLayout.RIDGE
import com.pafoid.skate.templates.warehouse.WarehouseLayout.RIDGE_Z
import com.pafoid.skate.templates.warehouse.WarehouseLayout.TRUSSES
import com.pafoid.skate.templates.warehouse.WarehouseLayout.WALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.WINDOW_BAYS
import com.pafoid.skate.templates.warehouse.WarehouseLayout.YARD
import com.pafoid.skate.templates.warehouse.WarehouseLayout.YARD_LAMPS
import com.pafoid.skate.templates.warehouse.WarehouseWalls.slope
import com.pafoid.skate.templates.warehouse.WarehouseWalls.slopes
import com.pafoid.skate.templates.warehouse.WarehouseWalls.windows
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs

internal object WarehouseSteel {
    private val STEEL: Vector3fc = Vector3f(0.16f, 0.22f, 0.28f)
    private val HAZARD: Vector3fc = Vector3f(0.9f, 0.62f, 0.05f)
    private val DARK: Vector3fc = Vector3f(0.03f, 0.03f, 0.035f)
    private val WHITE: Vector3fc = Vector3f(1f)

    fun SolidMesh.frame() {
        TRUSSES.forEach { truss(it) }
        for (x in TRUSSES + listOf(HALL.west + 0.15f, HALL.east - 0.15f)) {
            column(x, HALL.north - 0.15f)
            if (x < DOOR.west - 0.5f || x > DOOR.east + 0.5f) column(x, HALL.south + 0.15f)
        }
        for (eave in slopes) for (t in listOf(0.2f, 0.5f, 0.8f)) {
            val place = slope(eave)
            beam(place(Vector3f(HALL.west, -0.12f, t)), place(Vector3f(HALL.east, -0.12f, t)), 0.07f, STEEL)
        }
        val muntins = windows(WINDOW_BAYS)
        for (hole in muntins) for (i in 0..4) {
            val x = hole.west + (hole.east - hole.west) * i / 4f
            beam(Vector3f(x, hole.south, HALL.north + 0.1f), Vector3f(x, hole.north, HALL.north + 0.1f), 0.035f, STEEL)
        }
        box(Vector3f(DOOR.west - 0.3f, DOOR.north, HALL.south), Vector3f(DOOR.east + 0.3f, DOOR.north + 0.5f,
            HALL.south + 0.2f), STEEL)
        for ((from, to) in listOf(DOOR.west - 0.3f to DOOR.west, DOOR.east to DOOR.east + 0.3f)) {
            val stripes = 13
            for (i in 0 until stripes) {
                box(
                    Vector3f(from, DOOR.north * i / stripes, HALL.south),
                    Vector3f(to, DOOR.north * (i + 1) / stripes, HALL.south + 0.12f), if (i % 2 == 0) HAZARD else DARK,
                    solid = true,
                )
            }
        }
        for (lamp in HALL_LAMPS) {
            beam(Vector3f(lamp).add(0f, 0.4f, 0f), Vector3f(lamp.x, EAVES + 1.2f, lamp.z), 0.02f, DARK)
            mesh.lathe(
                listOf(LatheRing(0.42f, 0.04f, STEEL), LatheRing(0.2f, 0.32f, STEEL), LatheRing(0.1f, 0.42f, STEEL)),
                16, lamp,
            )
        }
    }

    private fun SolidMesh.column(x: Float, z: Float) =
        box(Vector3f(x - 0.15f, 0f, z - 0.15f), Vector3f(x + 0.15f, EAVES, z + 0.15f), STEEL, solid = true)

    private fun SolidMesh.truss(x: Float) {
        val chord = EAVES - 0.1f
        beam(Vector3f(x, chord, HALL.south), Vector3f(x, chord, HALL.north), 0.09f, STEEL)
        for (eave in listOf(HALL.south, HALL.north)) {
            val panels = 5
            fun top(i: Int) = Vector3f(
                x, EAVES - 0.1f + (RIDGE - EAVES) * i / panels, eave + (RIDGE_Z - eave) * i / panels,
            )
            fun bottom(i: Int) = Vector3f(x, chord, top(i).z)
            beam(top(0), top(panels), 0.09f, STEEL)
            for (i in 1..panels) {
                beam(bottom(i), top(i), 0.045f, STEEL)
                if (i < panels) beam(top(i), bottom(i + 1), 0.045f, STEEL)
            }
        }
    }

    fun SolidMesh.lampGlow() = HALL_LAMPS.forEach { lens(it, 0.38f) }

    fun SolidMesh.yardLampGlow() = YARD_LAMPS.forEach { lens(it, 0.22f) }

    private fun SolidMesh.lens(at: Vector3f, radius: Float) = mesh.lathe(
        listOf(LatheRing(0f, 0.03f, WHITE), LatheRing(radius, 0.03f, WHITE), LatheRing(radius, 0.06f, WHITE)), 16, at,
    )

    fun SolidMesh.yardSteel() {
        val face = HALL.south - WALL
        beam(
            Vector3f(YARD.west + 0.1f, DOOR.north + 0.1f, face - 0.1f),
            Vector3f(YARD.east - 0.1f, DOOR.north + 0.1f, face - 0.1f), 0.1f, STEEL,
        )
        for (lamp in YARD_LAMPS) {
            beam(Vector3f(lamp.x, lamp.y + 0.2f, face), Vector3f(lamp).add(0f, 0.2f, 0f), 0.05f, STEEL)
            mesh.lathe(listOf(LatheRing(0.26f, 0.07f, STEEL), LatheRing(0.12f, 0.25f, STEEL)), 12, lamp)
        }
        val posts = 6
        for (i in 0..posts) {
            val x = YARD.west + (YARD.east - YARD.west) * i / posts
            if (abs(x - WarehouseMurals.YARD_MURAL_X) < WarehouseMurals.MURAL_WIDTH / 2f) continue
            box(
                Vector3f(x - 0.1f, 0f, YARD.south), Vector3f(x + 0.1f, FENCE_HEIGHT, YARD.south + 0.05f), STEEL,
            )
        }
    }
}

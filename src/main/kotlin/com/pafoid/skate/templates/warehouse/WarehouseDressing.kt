package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.YARD
import org.joml.Vector3f
import org.joml.Vector3fc

internal object WarehouseDressing {
    private val PINE: Vector3fc = Vector3f(0.55f, 0.36f, 0.18f)
    private val PLY: Vector3fc = Vector3f(0.66f, 0.47f, 0.26f)
    private val ORANGE: Vector3fc = Vector3f(0.85f, 0.25f, 0.04f)
    private val BLUE: Vector3fc = Vector3f(0.05f, 0.2f, 0.42f)
    private val CARD: Vector3fc = Vector3f(0.5f, 0.33f, 0.18f)
    private val WHITE: Vector3fc = Vector3f(1f)
    private val CONTAINER: Vector3fc = Vector3f(0.1f, 0.42f, 0.5f)

    fun SolidMesh.hallProps() {
        pallets(Vector3f(19.4f, 0f, 22.6f), 6)
        pallets(Vector3f(17.8f, 0f, 22.7f), 3)
        crate(Vector3f(17.8f, 0.45f, 22.7f), 0.45f)
        rack(HALL.west + 0.75f, 15f)
        rack(HALL.west + 0.75f, 19f)
        pallets(Vector3f(-31.8f, 0f, -18.6f), 5)
        crate(Vector3f(-30.1f, 0f, -18.8f), 0.6f)
        crate(Vector3f(-28.7f, 0f, -18.9f), 0.5f)
        crate(Vector3f(-30f, 1.2f, -18.8f), 0.4f)
        for (z in listOf(-18.6f, -17.4f)) cone(Vector3f(19.9f, 0f, z))
    }

    fun SolidMesh.yardProps() {
        pallets(Vector3f(-18.9f, 0f, -38.8f), 4)
        cone(Vector3f(-13.4f, 0f, -21.3f))
        cone(Vector3f(7.4f, 0f, -21.3f))
        for (z in listOf(-24.5f, -28.5f)) planter(Vector3f(YARD.west + 0.7f, 0f, z))
    }

    fun SolidMesh.container() =
        box(Vector3f(6.5f, 0.02f, -38.6f), Vector3f(12.6f, 2.6f, -36.2f), CONTAINER, solid = true)

    private fun SolidMesh.pallets(at: Vector3f, count: Int) {
        for (i in 0 until count) {
            val y = at.y + i * 0.15f
            for (x in listOf(-0.5f, 0f, 0.5f)) {
                box(
                    Vector3f(at.x + x - 0.05f, y, at.z - 0.6f),
                    Vector3f(at.x + x + 0.05f, y + 0.12f, at.z + 0.6f), PINE,
                )
            }
            for (b in 0 until 6) {
                val z = at.z - 0.6f + b * 0.22f
                box(Vector3f(at.x - 0.6f, y + 0.12f, z), Vector3f(at.x + 0.6f, y + 0.145f, z + 0.12f), PINE)
            }
        }
        block(Vector3f(at.x - 0.6f, at.y, at.z - 0.6f), Vector3f(at.x + 0.6f, at.y + count * 0.15f, at.z + 0.6f))
    }

    private fun SolidMesh.crate(at: Vector3f, half: Float) =
        box(Vector3f(at.x - half, at.y, at.z - half), Vector3f(at.x + half, at.y + 2f * half, at.z + half), PLY, true)

    private fun SolidMesh.cone(at: Vector3f) {
        box(Vector3f(at.x - 0.18f, 0f, at.z - 0.18f), Vector3f(at.x + 0.18f, 0.04f, at.z + 0.18f), ORANGE)
        for (i in 0 until 5) {
            val half = 0.13f - i * 0.022f
            box(
                Vector3f(at.x - half, 0.04f + i * 0.1f, at.z - half),
                Vector3f(at.x + half, 0.14f + i * 0.1f, at.z + half), if (i == 2) WHITE else ORANGE,
            )
        }
    }

    private fun SolidMesh.planter(at: Vector3f) {
        box(Vector3f(at.x - 0.5f, 0f, at.z - 1.2f), Vector3f(at.x + 0.5f, 0.5f, at.z + 1.2f), PINE, solid = true)
        box(
            Vector3f(at.x - 0.4f, 0.5f, at.z - 1.1f), Vector3f(at.x + 0.4f, 0.95f, at.z + 1.1f),
            Vector3f(0.09f, 0.22f, 0.06f),
        )
    }

    private fun SolidMesh.rack(x: Float, z: Float) {
        val halfDepth = 0.55f
        val halfLength = 1.7f
        for (side in listOf(-1f, 1f)) for (end in listOf(-1f, 1f)) {
            val post = Vector3f(x + side * halfDepth, 0f, z + end * halfLength)
            beam(post, Vector3f(post).add(0f, 3.8f, 0f), 0.05f, BLUE)
        }
        for ((level, y) in listOf(0.15f, 1.5f, 2.8f).withIndex()) {
            box(
                Vector3f(x - halfDepth, y, z - halfLength), Vector3f(x + halfDepth, y + 0.1f, z + halfLength), ORANGE,
            )
            for (i in 0 until 3) {
                val size = 0.3f + 0.1f * ((i + level) % 3)
                val boxZ = z - 1.1f + i * 1.1f
                box(
                    Vector3f(x - 0.4f, y + 0.1f, boxZ - size),
                    Vector3f(x + 0.4f, y + 0.1f + 1.6f * size, boxZ + size), CARD,
                )
            }
        }
        block(
            Vector3f(x - halfDepth, 0f, z - halfLength), Vector3f(x + halfDepth, 3.8f, z + halfLength),
        )
    }
}

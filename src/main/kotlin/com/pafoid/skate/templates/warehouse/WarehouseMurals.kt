package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.templates.ObjCorner
import com.pafoid.skate.templates.ObjMesh.Companion.TEXTURE_METRES
import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.YARD
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector3fc

internal object WarehouseMurals {
    private val WHITE: Vector3fc = Vector3f(1f)
    private const val MURAL_LIFT = 0.02f
    private const val MURAL_LOW = 0.35f
    private const val MURAL_HEIGHT = 4f
    const val YARD_MURAL_X = -5.8f
    const val MURAL_WIDTH = 8f

    fun SolidMesh.mainMural() = mural(-1.5f, HALL.north - MURAL_LIFT, facing = -1f)

    fun SolidMesh.sideMural() = mural(-19.5f, HALL.north - MURAL_LIFT, facing = -1f)

    fun SolidMesh.yardMural() = mural(YARD_MURAL_X, YARD.south + MURAL_LIFT, facing = 1f, low = 0f)

    private fun SolidMesh.mural(x: Float, z: Float, facing: Float, low: Float = MURAL_LOW) {
        fun corner(u: Float, v: Float) = ObjCorner(
            Vector3f(x + facing * (u - 0.5f) * MURAL_WIDTH, low + v * MURAL_HEIGHT, z), WHITE,
            Vector2f(u, v).mul(TEXTURE_METRES),
        )
        mesh.face(Vector3f(0f, 0f, facing), listOf(corner(0f, 0f), corner(1f, 0f), corner(1f, 1f), corner(0f, 1f)))
    }
}

package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.ecs.components.Component
import org.joml.Vector3f
import java.lang.reflect.Field
import kotlin.math.abs

interface EditsComponentFields {
    data class EditedField(
        val component: Component,
        val field: Field,
        val keys: Set<String>? = null,
        val axes: EditedAxes? = null,
    )

    fun editedFields(): List<EditedField>
}

data class EditedAxes(val x: Float?, val y: Float?, val z: Float?) {
    val isEmpty: Boolean get() = x == null && y == null && z == null

    fun over(other: EditedAxes?): EditedAxes = EditedAxes(x ?: other?.x, y ?: other?.y, z ?: other?.z)

    fun over(value: Vector3f): Vector3f = Vector3f(x ?: value.x, y ?: value.y, z ?: value.z)

    companion object {
        fun all(value: Vector3f) = EditedAxes(value.x, value.y, value.z)

        fun changed(from: Vector3f, to: Vector3f, tolerance: Float) = EditedAxes(
            to.x.takeIf { abs(it - from.x) > tolerance },
            to.y.takeIf { abs(it - from.y) > tolerance },
            to.z.takeIf { abs(it - from.z) > tolerance },
        )
    }
}

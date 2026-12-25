package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.physics3d.CollisionLayers
import com.pafoid.skate.engine.physics3d.LayerMask
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import java.lang.reflect.Field

internal object FieldRefusal {
    fun of(field: Field, value: Any?): String? {
        val oneLayer = field.getAnnotation(LayerMask::class.java)?.single == true
        return if (oneLayer && value is Int) ofLayer(value) else ofRange(field, value)
    }

    private fun ofLayer(mask: Int): String? =
        "cannot be $mask (${CollisionLayers.layers(mask).size} layers): it must be exactly one layer (1, 2, 4, 8, ...)"
            .takeUnless { CollisionLayers.isSingle(mask) }

    private fun ofRange(field: Field, value: Any?): String? {
        val range = FieldRange.of(field)
        val problem = numbers(value).firstNotNullOfOrNull(range::problem)
        return problem?.let { "cannot be ${shown(value)}: it must be ${it.allowed}" }
    }

    private fun numbers(value: Any?): List<Number> = when (value) {
        is Number -> listOf(value)
        is Vector2f -> listOf(value.x, value.y)
        is Vector3f -> listOf(value.x, value.y, value.z)
        is Vector4f -> listOf(value.x, value.y, value.z, value.w)
        else -> emptyList()
    }

    private fun shown(value: Any?): String =
        if (value is Number) "$value" else numbers(value).joinToString(prefix = "(", postfix = ")")
}

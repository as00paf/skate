package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.components.VehicleEdits.CurveSpec
import com.pafoid.skate.editor.terrain.TerrainFieldRanges
import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.physics3d.CollisionLayers
import com.pafoid.skate.engine.physics3d.LayerMask
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import java.lang.reflect.Field

internal data class FieldRefusal(val path: String, val reason: String) {
    companion object {
        fun of(field: Field, value: Any?, path: String = field.name): FieldRefusal? {
            val oneLayer = field.getAnnotation(LayerMask::class.java)?.single == true
            if (oneLayer && value is Int) return ofLayer(path, value)
            val range = TerrainFieldRanges.of(field) ?: FieldRange.of(field)
            return ofValue(path, value, range, VehicleEdits.curveOf(field))
        }

        private fun ofLayer(path: String, mask: Int): FieldRefusal? {
            if (CollisionLayers.isSingle(mask)) return null
            val layers = CollisionLayers.layers(mask).size
            val reason = "cannot be $mask ($layers layers): it must be exactly one layer (1, 2, 4, 8, ...)"
            return FieldRefusal(path, reason)
        }

        private fun ofValue(path: String, value: Any?, range: FieldRange, curve: CurveSpec?): FieldRefusal? = when {
            value is List<*> ->
                value.indices.firstNotNullOfOrNull { ofValue("$path[$it]", value[it], range, curve) }
            value is Map<*, *> ->
                value.entries.firstNotNullOfOrNull { (key, entry) -> ofValue("$path.$key", entry, range, curve) }
            value is CurvePoint && curve != null ->
                ofRange("$path.x", value.x, curve.x) ?: ofRange("$path.y", value.y, curve.y)
            value != null && FieldKind.of(value.javaClass) is FieldKind.Nested -> ofFields(path, value)
            else -> ofRange(path, value, range)
        }

        private fun ofFields(path: String, value: Any): FieldRefusal? =
            FieldKind.nestedFields(value.javaClass)
                .firstNotNullOfOrNull { of(it, it.get(value), "$path.${it.name}") }

        private fun ofRange(path: String, value: Any?, range: FieldRange): FieldRefusal? {
            val problem = numbers(value).firstNotNullOfOrNull(range::problem)
            return problem?.let { FieldRefusal(path, "cannot be ${shown(value)}: it must be ${it.allowed}") }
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
}

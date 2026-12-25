package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Readout
import java.lang.reflect.Field
import java.util.Locale

object Readouts {

    fun isReadout(field: Field): Boolean = field.isAnnotationPresent(Readout::class.java)

    fun shown(strings: StringManager, value: Any?): String =
        if (value is Enum<*>) EnumLabels.of(strings, value) else format(value)

    fun format(value: Any?): String = when (value) {
        null -> "-"
        is Float -> if (value.isNaN()) "-" else String.format(Locale.ROOT, "%.3f", value)
        is Double -> if (value.isNaN()) "-" else String.format(Locale.ROOT, "%.3f", value)
        is IntArray -> value.joinToString(", ")
        is LongArray -> value.joinToString(", ")
        is FloatArray -> value.joinToString(", ") { String.format(Locale.ROOT, "%.3f", it) }
        is BooleanArray -> value.joinToString(", ")
        is Array<*> -> value.joinToString(", ") { format(it) }
        else -> value.toString()
    }
}

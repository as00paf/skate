package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ecs.components.Readout
import java.lang.reflect.Field
import java.util.Locale

/** Pure logic of [Readout] fields (NET-09): runtime values the generic inspector shows read-only. */
object Readouts {

    fun isReadout(field: Field): Boolean = field.isAnnotationPresent(Readout::class.java)

    /** Text shown for a readout [value]: floats to 3 decimals, arrays as their comma-separated items. */
    fun format(value: Any?): String = when (value) {
        null -> "-"
        is Float -> String.format(Locale.ROOT, "%.3f", value)
        is Double -> String.format(Locale.ROOT, "%.3f", value)
        is IntArray -> value.joinToString(", ")
        is LongArray -> value.joinToString(", ")
        is FloatArray -> value.joinToString(", ") { String.format(Locale.ROOT, "%.3f", it) }
        is BooleanArray -> value.joinToString(", ")
        is Array<*> -> value.joinToString(", ") { format(it) }
        else -> value.toString()
    }
}

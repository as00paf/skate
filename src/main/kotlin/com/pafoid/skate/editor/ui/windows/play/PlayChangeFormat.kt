package com.pafoid.skate.editor.ui.windows.play

import com.pafoid.skate.editor.commands.objects.ComponentValues
import org.joml.Quaternionf
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import java.util.Locale

/** A Play change's value as one short line: numbers to 3 decimals, vectors by component, structures cut short. */
object PlayChangeFormat {
    const val MAX_LENGTH = 48
    private const val EMPTY = "-"

    fun text(value: Any?): String = shorten(
        when (value) {
            null -> EMPTY
            is Float, is Double -> number((value as Number).toDouble())
            is Vector2f -> numbers(value.x, value.y)
            is Vector3f -> numbers(value.x, value.y, value.z)
            is Vector4f -> numbers(value.x, value.y, value.z, value.w)
            is Quaternionf -> numbers(value.x, value.y, value.z, value.w)
            is ComponentValues.Structure -> value.json
            is List<*> -> value.joinToString(", ") { text(it) }
            else -> value.toString()
        },
    )

    private fun number(v: Double) = String.format(Locale.ROOT, "%.3f", v)

    private fun numbers(vararg v: Float) = v.joinToString(", ") { number(it.toDouble()) }

    private fun shorten(text: String) = if (text.length <= MAX_LENGTH) text else text.take(MAX_LENGTH - 1) + "…"
}

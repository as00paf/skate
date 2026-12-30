package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.NumberProblem
import com.pafoid.skate.engine.core.StringManager

internal class NumberText<N : Number>(
    private val refusalKey: String,
    private val isNumber: (String) -> Boolean,
    val show: (N) -> String = { it.toString() },
    val parse: (String) -> N?,
) {
    fun problem(strings: StringManager, typed: String, limits: NumberProblem.OutOfRange?): String? {
        val number = parse(typed)
        return when {
            !isNumber(typed) -> strings.getString(refusalKey, typed)
            number == null -> NumberProblem.NotFinite.message(strings)
            limits != null && !limits.allows(number.toDouble()) -> limits.message(strings)
            else -> null
        }
    }

    private fun NumberProblem.OutOfRange.allows(number: Double) =
        number >= (min ?: number) && number <= (max ?: number)

    companion object {
        private const val WHOLE_KEY = "definitions.number.whole"
        private const val DECIMAL_KEY = "definitions.number.decimal"

        private val isWhole = { text: String -> text.toBigIntegerOrNull() != null }
        private val isDecimal = { text: String -> text.toBigDecimalOrNull() != null }

        val INT = NumberText(WHOLE_KEY, isWhole, parse = String::toIntOrNull)
        val LONG = NumberText(WHOLE_KEY, isWhole, parse = String::toLongOrNull)
        val LIMIT = NumberText(
            WHOLE_KEY,
            { it.isEmpty() || isWhole(it) },
            show = { if (it == Long.MAX_VALUE) "" else it.toString() },
        ) { if (it.isEmpty()) Long.MAX_VALUE else it.toLongOrNull() }
        val FLOAT = NumberText(DECIMAL_KEY, isDecimal) { text -> text.toFloatOrNull()?.takeIf { it.isFinite() } }
        val DOUBLE = NumberText(DECIMAL_KEY, isDecimal) { text -> text.toDoubleOrNull()?.takeIf { it.isFinite() } }

        fun from(min: Int) = NumberProblem.OutOfRange(min.toDouble(), null)

        fun between(min: Int, max: Int) = NumberProblem.OutOfRange(min.toDouble(), max.toDouble())
    }
}

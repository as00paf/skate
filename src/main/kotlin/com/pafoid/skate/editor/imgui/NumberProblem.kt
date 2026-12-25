package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.core.StringManager
import java.math.BigDecimal

internal sealed interface NumberProblem {
    val allowed: String

    fun message(strings: StringManager): String

    data object NotANumber : NumberProblem {
        override val allowed = "a number"

        override fun message(strings: StringManager) = strings.getString("inspector.number.invalid")
    }

    data object NotFinite : NumberProblem {
        override val allowed = "a finite number"

        override fun message(strings: StringManager) = strings.getString("inspector.number.too_large")
    }

    data class OutOfRange(val min: Double?, val max: Double?) : NumberProblem {
        override val allowed: String
            get() = when {
                min != null && max != null -> "from ${shown(min)} to ${shown(max)}"
                min != null -> "${shown(min)} or more"
                else -> "${shown(max ?: 0.0)} or less"
            }

        override fun message(strings: StringManager): String = when {
            min != null && max != null -> strings.getString("inspector.number.range", shown(min), shown(max))
            min != null -> strings.getString("inspector.number.min", shown(min))
            else -> strings.getString("inspector.number.max", shown(max ?: 0.0))
        }

        private fun shown(bound: Double): String {
            val whole = bound.toLong()
            if (whole.toDouble() == bound) return whole.toString()
            return BigDecimal(bound.toFloat().toString()).toPlainString()
        }
    }
}

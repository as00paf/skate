package com.pafoid.skate.engine.gameplay.stats

/** A derived stat ([derivedFrom] not empty) is `value(derivedFrom) * factor`; its [base] is unused. */
data class StatEntry(
    val name: String,
    val base: Float = 0f,
    val min: Float = Float.NEGATIVE_INFINITY,
    val max: Float = Float.POSITIVE_INFINITY,
    val derivedFrom: String = "",
    val factor: Float = 1f,
) {
    companion object {
        /** The line [parse] reads back as [entry]. */
        fun format(entry: StatEntry): String {
            val derived = "${entry.derivedFrom}*${entry.factor}"
            val head = if (entry.derivedFrom.isEmpty()) entry.base.toString() else derived
            val min = entry.min.takeIf { it.isFinite() }?.toString().orEmpty()
            val max = entry.max.takeIf { it.isFinite() }?.toString().orEmpty()
            val bounds = if (min.isEmpty() && max.isEmpty()) "" else ":$min:$max"
            return "${entry.name}=$head$bounds"
        }

        /**
         * `name=base`, `name=base:min:max` or, derived, `name=other*factor` (`damage=strength*2`); an empty min or max
         * is unbounded. Null when the text is not that, or when min is above max.
         */
        fun parse(text: String): StatEntry? {
            val sides = text.split('=', limit = 2).map(String::trim)
            val parts = sides.getOrNull(1)?.split(':')?.map(String::trim)
            val min = bound(parts?.getOrNull(1), Float.NEGATIVE_INFINITY)
            val max = bound(parts?.getOrNull(2), Float.POSITIVE_INFINITY)
            return if (sides[0].isEmpty() || parts == null) null else build(sides[0], parts[0], min, max)
        }

        private fun build(name: String, head: String, min: Float?, max: Float?): StatEntry? {
            if (min == null || max == null || !(min <= max)) return null
            val base = head.toFloatOrNull()?.let { StatEntry(name, it, min, max) }
            return if ('*' in head) derived(name, head, min, max) else base
        }

        private fun derived(name: String, head: String, min: Float, max: Float): StatEntry? {
            val (from, factor) = head.split('*', limit = 2).map(String::trim)
            return factor.toFloatOrNull()?.takeIf { from.isNotEmpty() }
                ?.let { StatEntry(name, 0f, min, max, from, it) }
        }

        private fun bound(text: String?, unbounded: Float): Float? =
            if (text.isNullOrEmpty()) unbounded else text.toFloatOrNull()
    }
}

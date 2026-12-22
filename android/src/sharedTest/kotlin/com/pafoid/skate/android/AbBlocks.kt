package com.pafoid.skate.android

class AbBlocks(val count: Int) {
    class Block(val on: Boolean, val values: Map<String, Double>, val problems: List<String> = emptyList())

    class Cost(val off: Double, val on: Double, val median: Double, val min: Double, val max: Double, val pairs: Int)

    private val blocks = ArrayList<Block>()

    init {
        require(count > 0 && count % CYCLE.size == 0) { "$count blocks do not fill whole off-on-on-off cycles" }
    }

    val done: Boolean get() = blocks.size == count

    val nextIsOn: Boolean get() = CYCLE[blocks.size % CYCLE.size]

    val validPairs: Int get() = pairs().size

    fun add(block: Block) {
        check(!done) { "all $count blocks are recorded" }
        require(block.on == nextIsOn) { "block ${blocks.size} is out of order" }
        blocks += block
    }

    fun cost(metric: String): Cost? {
        val values = pairs().mapNotNull { (off, on) ->
            val a = off.values[metric]
            val b = on.values[metric]
            if (a == null || b == null) null else a to b
        }
        if (values.isEmpty()) return null
        val deltas = values.map { (off, on) -> on - off }
        return Cost(
            off = median(values.map { it.first }),
            on = median(values.map { it.second }),
            median = median(deltas),
            min = deltas.min(),
            max = deltas.max(),
            pairs = values.size,
        )
    }

    private fun pairs(): List<Pair<Block, Block>> = blocks.chunked(2)
        .filter { pair -> pair.size == 2 && pair.all { it.problems.isEmpty() } }
        .map { (first, second) -> if (first.on) second to first else first to second }

    companion object {
        private val CYCLE = booleanArrayOf(false, true, true, false)

        fun median(values: List<Double>): Double {
            require(values.isNotEmpty()) { "no values" }
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        }
    }
}

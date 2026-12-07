package com.pafoid.skate.engine.assets.pack

import java.nio.ByteBuffer
import java.util.Locale

/**
 * What the pack index (the JSON atlas at the head of `game.bin`) costs to load (AST-18 §2, AST-32): its size, entry
 * count and decode time: the first decode of the measurement ([coldDecodeMs]; truly cold only when nothing decoded an
 * atlas in this JVM before) and the median of the following runs. [startupMs] is the start-up it is compared with.
 */
data class PackIndexStats(
    val entries: Int,
    val atlasBytes: Int,
    val packBytes: Long,
    val coldDecodeMs: Double,
    val warmDecodeMs: Double,
    val startupMs: Double? = null,
) {
    /** The cold decode as a fraction of [startupMs], or null when start-up is unknown. */
    val startupShare: Double? get() = startupMs?.takeIf { it > 0.0 }?.let { coldDecodeMs / it }

    /** AST-18 decision 2: a binary atlas is only worth it when the decode exceeds this share of start-up. */
    val binaryAtlasPays: Boolean get() = (startupShare ?: 0.0) > BINARY_ATLAS_THRESHOLD

    fun format(): String = buildString {
        appendLine("pack index: $entries entries, ${kb(atlasBytes.toLong())} atlas in a ${kb(packBytes)} pack")
        appendLine("atlas decode: cold ${ms(coldDecodeMs)}, warm median ${ms(warmDecodeMs)}")
        startupMs?.let { s ->
            val share = startupShare ?: 0.0
            appendLine("start-up: ${ms(s)}; atlas share ${String.format(Locale.ROOT, "%.2f", share * 100)} % " +
                "(threshold ${(BINARY_ATLAS_THRESHOLD * 100).toInt()} %): ${if (binaryAtlasPays) "binary atlas pays" else "keep JSON"}")
        }
    }.trimEnd()

    companion object {
        const val BINARY_ATLAS_THRESHOLD = 0.05

        /**
         * Measures the atlas of [pack] (`[4-byte length][atlas text][entries]`), reading only that header: decodes it
         * once, then [runs] times for the warm median, with [decode] (the game's `Serializer.decode<Atlas>`), which
         * returns the entry count.
         */
        fun measure(pack: PackSource, packBytes: Long, runs: Int = 20, startupMs: Double? = null, decode: (String) -> Int): PackIndexStats {
            require(runs >= 1) { "runs must be at least 1" }
            val length = ByteBuffer.wrap(pack.read(0, Int.SIZE_BYTES)).int
            val text = pack.read(Int.SIZE_BYTES.toLong(), length).toString(Charsets.UTF_8)
            var entries = 0
            val cold = time { entries = decode(text) }
            val warm = DoubleArray(runs) { time { entries = decode(text) } }.sorted()
            return PackIndexStats(entries, length, packBytes, cold, warm[warm.size / 2], startupMs)
        }

        private inline fun time(block: () -> Unit): Double {
            val start = System.nanoTime()
            block()
            return (System.nanoTime() - start) / 1e6
        }

        private fun ms(v: Double) = String.format(Locale.ROOT, "%.2f ms", v)

        private fun kb(bytes: Long) = String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    }
}

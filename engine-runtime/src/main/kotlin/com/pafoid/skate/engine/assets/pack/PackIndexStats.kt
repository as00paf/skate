package com.pafoid.skate.engine.assets.pack

import java.nio.ByteBuffer
import java.util.Locale

/** [coldDecodeMs] is the first decode, truly cold only when nothing decoded an atlas in this JVM before; the rest is the warm median. */
data class PackIndexStats(
    val entries: Int,
    val atlasBytes: Int,
    val packBytes: Long,
    val coldDecodeMs: Double,
    val warmDecodeMs: Double,
    val startupMs: Double? = null,
) {
    val startupShare: Double? get() = startupMs?.takeIf { it > 0.0 }?.let { coldDecodeMs / it }

    /** A binary atlas only pays when the decode exceeds this share of start-up. */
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

        /** Reads only the `[4-byte length][atlas text]` header. [decode] returns the entry count. */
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

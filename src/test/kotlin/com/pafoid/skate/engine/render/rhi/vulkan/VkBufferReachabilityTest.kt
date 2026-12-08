package com.pafoid.skate.engine.render.rhi.vulkan

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * REN-74 (BUG-028, after QA-28 for GL): the Vulkan backend copies caller buffers through their raw address
 * (`memCopy(memAddress(p), …)`, or a `memByteBuffer` view that doesn't keep `p` alive). Once only the address is
 * left, a GC can free a GC-managed direct buffer mid-copy. Every function that takes `memAddress(<buffer parameter>)`
 * must fence that parameter with `Reference.reachabilityFence`.
 */
class VkBufferReachabilityTest {
    private val root = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
        .resolve("src/main/kotlin/com/pafoid/skate/engine/render/rhi/vulkan")

    @Test
    fun VulkanBackend_BufferAddressesTaken_AreFenced() {
        val files = Files.walk(root).use { p -> p.filter { it.isRegularFile() && it.toString().endsWith(".kt") }.toList() }
        assertTrue(files.isNotEmpty())
        val unfenced = files.flatMap { f -> unfenced(f.readText()).map { "${f.fileName}: $it" } }
        assertTrue(unfenced.isEmpty(), "add Reference.reachabilityFence(<param>) after the copy: $unfenced")
    }

    @Test
    fun Detection_FlagsAnAddressTakenWithoutAFence() {
        val bad = "fun staging(bytes: ByteBuffer): Long {\n    MemoryUtil.memCopy(MemoryUtil.memAddress(bytes), 1L, 4L)\n    return 1L\n}\n"
        val good = "fun staging(bytes: ByteBuffer): Long {\n    MemoryUtil.memCopy(MemoryUtil.memAddress(bytes), 1L, 4L)\n    Reference.reachabilityFence(bytes)\n    return 1L\n}\n"
        assertEquals(listOf("staging(bytes)"), unfenced(bad))
        assertEquals(emptyList<String>(), unfenced(good))
    }

    private companion object {
        val FUNCTION = Regex("""\bfun\s+(?:<[^>]*>\s*)?(\w+)\s*\(([^)]*)\)""")
        val BUFFER_PARAMETER = Regex("""(\w+)\s*:\s*(?:Byte|Short|Int|Long|Float|Double)Buffer\b""")

        fun unfenced(text: String): List<String> = FUNCTION.findAll(text).flatMap { fn ->
            val body = body(text, fn.range.last + 1)
            BUFFER_PARAMETER.findAll(fn.groupValues[2]).map { it.groupValues[1] }
                .filter { p -> Regex("""memAddress\(\s*$p\s*\)""").containsMatchIn(body) && !Regex("""reachabilityFence\(\s*$p\s*\)""").containsMatchIn(body) }
                .map { "${fn.groupValues[1]}($it)" }
        }.toList()

        /** The function's braced body (or the rest of its line for an expression body). */
        fun body(text: String, from: Int): String {
            val open = text.indexOf('{', from)
            val newline = text.indexOf('\n', from).let { if (it < 0) text.length else it }
            if (open < 0 || open > newline) return text.substring(from, newline)
            var depth = 0
            for (i in open until text.length) when (text[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(open, i + 1)
            }
            return text.substring(open)
        }
    }
}

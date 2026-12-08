package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * QA-28: LWJGL hands GL only the address of an NIO buffer. When the caller has dropped its last reference (SdfFont's
 * atlas), a GC during the native call frees the memory the driver is about to read: an access violation in
 * igxe3icd64.dll under glTexImage2D. In the GL backend, every function that passes a buffer parameter to a `gl*` call
 * must end the buffer's reachability after it with `Reference.reachabilityFence(param)`.
 */
class GlBufferReachabilityGuardTest {

    private val backendRoot: Path = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
        .resolve("src/main/kotlin/com/pafoid/skate/engine/render/rhi/opengl")

    @Test
    fun GlBackend_BufferParametersPassedToGl_AreFenced() {
        val files = Files.walk(backendRoot).use { paths ->
            paths.filter { it.isRegularFile() && it.fileName.toString().endsWith(".kt") }.toList()
        }
        assertTrue(files.isNotEmpty(), "no sources under $backendRoot")
        val unfenced = files.flatMap { file ->
            unfencedBufferParameters(file.readText()).map { "${backendRoot.relativize(file).invariantSeparatorsPathString}: $it" }
        }
        assertTrue(unfenced.isEmpty(), "add Reference.reachabilityFence(<param>) after the GL call: $unfenced")
    }

    @Test
    fun Detection_FlagsUnfencedGlUse_AndIgnoresJavaSideCopies() {
        val unfenced = """
            fun update(offset: Long, data: ByteBuffer) { bind(); glBufferSubData(target, offset, data) }
        """
        val fenced = """
            override fun upload(level: Int, data: ByteBuffer?) {
                withBound { glTexImage2D(GL_TEXTURE_2D, level, 1, 2, 3, 0, 4, 5, data) }
                Reference.reachabilityFence(data)
            }
        """
        val copied = """
            private fun compress(w: Int, data: ByteBuffer?) {
                val rgba = ByteArray(w).also { data?.duplicate()?.get(it) }
                glCompressedTexImage2D(GL_TEXTURE_2D, 0, 1, w, w, 0, ByteBuffer.wrap(rgba))
            }
        """
        val commented = """
            fun read(out: FloatBuffer) {
                glReadPixels(0, 0, 1, 1, 2, 3, out)
                // Reference.reachabilityFence(out)
            }
        """
        assertEquals(listOf("update(data)"), unfencedBufferParameters(unfenced))
        assertEquals(emptyList<String>(), unfencedBufferParameters(fenced))
        assertEquals(emptyList<String>(), unfencedBufferParameters(copied))
        assertEquals(listOf("read(out)"), unfencedBufferParameters(commented))
    }

    companion object {
        private val FUNCTION = Regex("""\bfun\s+(?:<[^>]*>\s*)?(\w+)\s*\(([^)]*)\)""")
        private val BUFFER_PARAMETER = Regex("""(\w+)\s*:\s*(?:java\.nio\.)?(?:Byte|Short|Int|Long|Float|Double)Buffer\b""")
        private val GL_CALL = Regex("""\bgl[A-Z]\w*\s*\(""")

        /** `name(param)` for each buffer parameter a function passes to a `gl*` call without fencing it afterwards. */
        fun unfencedBufferParameters(text: String): List<String> {
            val code = scanKotlinSource(text).code
            return FUNCTION.findAll(code).flatMap { fn ->
                val body = body(code, fn.range.last + 1)
                BUFFER_PARAMETER.findAll(fn.groupValues[2]).map { it.groupValues[1] }
                    .filter { param -> passedToGl(body, param) && !body.contains(Regex("""reachabilityFence\(\s*$param\s*\)""")) }
                    .map { "${fn.groupValues[1]}($it)" }
            }.toList()
        }

        /** The block body that opens after [from], or the rest of the line for an expression body. */
        private fun body(code: String, from: Int): String {
            val open = code.indexOf('{', from)
            val newline = code.indexOf('\n', from).let { if (it < 0) code.length else it }
            val equals = code.indexOf('=', from)
            if (open < 0 || (equals in from until open && equals < newline)) return code.substring(from, newline)
            var depth = 0
            for (i in open until code.length) {
                when (code[i]) {
                    '{' -> depth++
                    '}' -> if (--depth == 0) return code.substring(open, i + 1)
                }
            }
            return code.substring(open)
        }

        /** Whether [param] is an argument of a `gl*` call in [body] (the call's parenthesised arguments, nested ones included). */
        private fun passedToGl(body: String, param: String): Boolean = GL_CALL.findAll(body).any { call ->
            var depth = 0
            var end = call.range.last
            while (end < body.length) {
                when (body[end]) {
                    '(' -> depth++
                    ')' -> if (--depth == 0) break
                }
                end++
            }
            Regex("""\b$param\b""").containsMatchIn(body.substring(call.range.last, minOf(end + 1, body.length)))
        }
    }
}

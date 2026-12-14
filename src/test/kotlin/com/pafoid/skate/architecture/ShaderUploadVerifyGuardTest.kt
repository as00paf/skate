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
 * mockk keeps a reference to each call argument, and render code reuses scratch vectors and matrices. A
 * `verify { shader.uploadVec3f("uColor", expected) }` therefore compares against the scratch value at the end of the
 * test, not at the upload, and passes or fails for the wrong reason. Render tests record uploads as copies with
 * `engine.render.shader.ShaderUploads` instead. Inside a verify block the value argument may only be `any()`.
 */
class ShaderUploadVerifyGuardTest {

    private val renderTests: Path = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
        .resolve("src/test/kotlin/com/pafoid/skate/engine/render")

    @Test
    fun RenderTests_VectorAndMatrixUploads_AreNotVerifiedByReference() {
        val files = Files.walk(renderTests).use { paths ->
            paths.filter { it.isRegularFile() && it.fileName.toString().endsWith(".kt") }.toList()
        }
        assertTrue(files.isNotEmpty(), "no sources under $renderTests")
        val hits = files.flatMap { file ->
            verifiedByReference(file.readText()).map { "${renderTests.relativize(file).invariantSeparatorsPathString}:$it" }
        }
        assertTrue(hits.isEmpty(), "record uploads with engine.render.shader.ShaderUploads.record(shader) and assert on the copies: $hits")
    }

    @Test
    fun Detection_FlagsValueOrMatcherArguments_AndAllowsAnyOrCallsOutsideVerify() {
        val source = """
            fun t() {
                verify { shader.uploadVec3f("uColor", expected) }
                verify(exactly = 1) {
                    shader.uploadMat4f("uView, uProj", match { it.m00() == 1f })
                }
                coVerifyOrder { s.uploadVec2f("a", Vector2f(1f, 2f)); s.uploadVec4f(name, eq(v)) }
                verify(exactly = 0) { shader.uploadVec3f(any(), any()) }
                verify { shader.uploadMat4f("uM", any<Matrix4f>()) }
                verify { shader.uploadFloat("uTime", 2f) }
                shader.uploadVec3f("uColor", expected)
                // verify { shader.uploadVec3f("uColor", expected) }
            }
        """.trimIndent()
        assertEquals(
            listOf("2 uploadVec3f", "4 uploadMat4f", "6 uploadVec2f", "6 uploadVec4f"),
            verifiedByReference(source),
        )
    }

    companion object {
        private val VERIFY = Regex("""\b(?:verify|coVerify)(?:Order|Sequence|All)?\b""")
        private val UPLOAD = Regex("""\b(uploadVec[234]f|uploadMat4f)\s*\(""")
        private val ANY = Regex("""any\s*(?:<[^>]*>)?\s*\(\s*\)""")

        /** `<line> <function>` for each vector or matrix upload inside a verify block whose value is not `any()`. */
        fun verifiedByReference(text: String): List<String> {
            val code = scanKotlinSource(text).code
            return VERIFY.findAll(code).flatMap { verify ->
                val open = lambdaStart(code, verify.range.last + 1) ?: return@flatMap emptySequence()
                val close = matching(code, open, '{', '}')
                UPLOAD.findAll(code.substring(open, close)).mapNotNull { call ->
                    val argsStart = open + call.range.last + 1
                    val args = topLevelArgs(code.substring(argsStart, matching(code, argsStart - 1, '(', ')') - 1))
                    val value = args.getOrNull(1)?.trim() ?: return@mapNotNull null
                    if (ANY.matches(value)) null
                    else "${lineOf(code, open + call.range.first)} ${call.groupValues[1]}"
                }
            }.toList()
        }

        /** The `{` of the verify lambda, after an optional `(...)` argument list. */
        private fun lambdaStart(code: String, from: Int): Int? {
            var i = from
            while (i < code.length && code[i].isWhitespace()) i++
            if (i < code.length && code[i] == '(') {
                i = matching(code, i, '(', ')')
                while (i < code.length && code[i].isWhitespace()) i++
            }
            return if (i < code.length && code[i] == '{') i else null
        }

        /** Index just past the bracket matching the one at [open]. */
        private fun matching(code: String, open: Int, l: Char, r: Char): Int {
            var depth = 0
            for (i in open until code.length) {
                when (code[i]) {
                    l -> depth++
                    r -> if (--depth == 0) return i + 1
                }
            }
            return code.length
        }

        private fun topLevelArgs(args: String): List<String> {
            val out = ArrayList<String>()
            var depth = 0
            var start = 0
            args.forEachIndexed { i, c ->
                when (c) {
                    '(', '{', '[' -> depth++
                    ')', '}', ']' -> depth--
                    ',' -> if (depth == 0) { out += args.substring(start, i); start = i + 1 }
                }
            }
            out += args.substring(start)
            return out
        }

        private fun lineOf(code: String, index: Int): Int = code.substring(0, index).count { it == '\n' } + 1
    }
}

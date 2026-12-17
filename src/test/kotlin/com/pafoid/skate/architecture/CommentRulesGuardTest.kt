package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.readText

/**
 * GameEngine.md rule 13, for the Kotlin sources and the root build scripts: no comment names a task or a design-note
 * section, no section banners, no commented-out code. The patterns and the line classification mirror
 * tools/herdr/comment_rules.py, which the pre-commit hook uses, so the hook and this guard agree on every line. No
 * allowlist.
 */
class CommentRulesGuardTest {

    private val root = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
    private val scanRoots = (MainSources.kotlinRoots + TestSources.kotlinRoots).map { it.toPath() } +
        listOf("tools", "android").map(root::resolve).filter { it.isDirectory() }
    private val skippedDirs = setOf("build", ".gradle")

    private val task = Regex("""\b(REN|VK|AND|AST|ECS|PHY|ANI|AUD|INP|GPL|GUI|SCR|NET|EDT|TLG|QA|BUG)-\d+|§\s*\d""")
    private val banner = Regex("""^//\s*([-=*#~]{3,}|region\b|endregion\b)""")
    private val code = Regex("""^//\s*(val |var |fun |if \(|for \(|while \(|return\b|import |[A-Za-z_][\w.]*\(.*\)\s*$|[A-Za-z_][\w.]*\s*=\s*\S|\}|\{$)""")

    private enum class Kind { TASK_ID, BANNER, CODE }

    private data class Hit(val line: Int, val kind: Kind, val text: String)

    private fun forbidden(lines: List<String>): List<Hit> {
        val hits = mutableListOf<Hit>()
        var inBlock = false
        var inRaw = false
        for ((index, raw) in lines.withIndex()) {
            val s = raw.trim()
            val oddQuotes = Regex("\"\"\"").findAll(s).count() % 2 == 1
            if (inRaw) {
                if (oddQuotes) inRaw = false
                continue
            }
            val comment = when {
                inBlock -> { if ("*/" in s) inBlock = false; true }
                s.startsWith("/*") -> { inBlock = "*/" !in s; true }
                s.startsWith("//") -> true
                else -> false
            }
            if (!comment) {
                if (oddQuotes) inRaw = true
                continue
            }
            val kind = when {
                task.containsMatchIn(s) -> Kind.TASK_ID
                banner.containsMatchIn(s) -> Kind.BANNER
                s.startsWith("//") && code.containsMatchIn(s) -> Kind.CODE
                else -> null
            }
            if (kind != null) hits += Hit(index + 1, kind, s)
        }
        return hits
    }

    private fun forbidden(source: String) = forbidden(source.lines())

    private fun isRootBuildScript(p: Path) = p.name.endsWith(".kts") || p.name == "settings.gradle"

    private fun rootBuildScripts(): List<Path> = Files.list(root).use { s -> s.filter { it.isRegularFile() && isRootBuildScript(it) }.toList() }

    private fun sources(): List<Path> = rootBuildScripts() + scanRoots.flatMap { r ->
        Files.walk(r).use { s ->
            s.filter { p -> p.isRegularFile() && (p.name.endsWith(".kt") || p.name.endsWith(".kts")) }
                .filter { p -> r.relativize(p).none { it.toString() in skippedDirs } }
                .toList()
        }
    }.map { it.toAbsolutePath().normalize() }.distinct()

    @Test
    fun Comments_NoTaskIdsBannersOrCommentedOutCode() {
        val offenders = sources().flatMap { f ->
            val rel = root.relativize(f).toString().replace('\\', '/')
            forbidden(f.readLines()).map { "$rel:${it.line} [${it.kind}] ${it.text.take(140)}" }
        }
        assertTrue(offenders.isEmpty(), "Rule 13: delete or reword these comments (keep only a non-obvious why):\n" + offenders.joinToString("\n"))
    }

    @Test
    fun RootBuildScripts_AreScanned() {
        val names = rootBuildScripts().map { it.name }
        assertTrue("build.gradle.kts" in names && "settings.gradle" in names, "root build scripts missing from the scan: $names")
    }

    @Test
    fun TaskId_LineAndKdocNamingATaskOrSectionAreFlagged() {
        val src = """
            // Fixed in REN-12, see the note.
            /** Layout from docs/design/AST-17.md § 4.2. */
            /*
             * Owned by QA-7.
             */
            // Three-letter words like REND-1x or PHYSICS-2 are not task ids.
        """.trimIndent()
        assertEquals(listOf(1 to Kind.TASK_ID, 2 to Kind.TASK_ID, 4 to Kind.TASK_ID), forbidden(src).map { it.line to it.kind })
    }

    @Test
    fun Banner_DashEqualsAndRegionMarkersAreFlagged() {
        val src = """
            // --- Physics ---
            // ===
            // region Helpers
            // endregion
            // A dash - in prose is fine.
        """.trimIndent()
        assertEquals(listOf(1, 2, 3, 4), forbidden(src).filter { it.kind == Kind.BANNER }.map { it.line })
        assertEquals(4, forbidden(src).size)
    }

    @Test
    fun CommentedOutCode_DeclarationsCallsAssignmentsAndBracesAreFlagged() {
        val src = """
            // val speed = 3f
            // renderer.draw(mesh)
            // count = count + 1
            // return null
            // }
            // Keeps the order stable because the native side reads it once.
            // A call such as this one, explained in prose, is fine.
        """.trimIndent()
        assertEquals(listOf(1, 2, 3, 4, 5), forbidden(src).map { it.line })
        assertTrue(forbidden(src).all { it.kind == Kind.CODE })
    }

    @Test
    fun RawString_FixtureLinesAreNotComments() {
        val quotes = "\"\"\""
        val src = "val fixture = $quotes\n// REN-12 inside a string\n// --- banner in a string\n$quotes\n// GPL-3 after the string"
        assertEquals(listOf(5), forbidden(src).map { it.line })
    }

    @Test
    fun Patterns_MatchThePreCommitHookRules() {
        val rules = root.resolve("tools/herdr/comment_rules.py")
        if (!rules.isRegularFile()) return
        val text = rules.readText()
        fun pattern(name: String) = Regex("""(?m)^$name = re\.compile\(r"(.*)"\)$""").find(text)?.groupValues?.get(1)
        assertEquals(task.pattern, pattern("TASK"), "TASK drifted from comment_rules.py")
        assertEquals(banner.pattern, pattern("BANNER"), "BANNER drifted from comment_rules.py")
        assertEquals(code.pattern, pattern("CODE"), "CODE drifted from comment_rules.py")
    }
}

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
import kotlin.io.path.readText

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
        SourceIndex.files(r, skippedDirs).filter { p -> p.name.endsWith(".kt") || p.name.endsWith(".kts") }
    }.map { it.toAbsolutePath().normalize() }.distinct()

    @Test
    fun Comments_NoTaskIdsBannersOrCommentedOutCode() {
        val offenders = sources().flatMap { f ->
            val rel = root.relativize(f).toString().replace('\\', '/')
            forbidden(SourceIndex.lines(f)).map { "$rel:${it.line} [${it.kind}] ${it.text.take(140)}" }
        }
        assertTrue(offenders.isEmpty(), "Rule 13: delete or reword these comments (keep only a non-obvious why):\n" + offenders.joinToString("\n"))
    }

    private fun isEngineModule(rel: String) = rel.startsWith("engine-runtime/") || rel.startsWith("engine-desktop/")

    private fun disallowedCommentLines(rel: String, lines: List<String>): Int {
        val engine = isEngineModule(rel)
        var count = 0
        var inBlock = false
        var blockIsKdoc = false
        var inRaw = false
        for (raw in lines) {
            val s = raw.trim()
            val odd = s.split("\"\"\"").size % 2 == 0
            if (inRaw) {
                if (odd) inRaw = false
                continue
            }
            when {
                inBlock -> {
                    if (!(blockIsKdoc && engine)) count++
                    if ("*/" in s) inBlock = false
                }
                s.startsWith("/*") -> {
                    blockIsKdoc = s.startsWith("/**")
                    inBlock = "*/" !in s
                    if (!(blockIsKdoc && engine)) count++
                }
                s.startsWith("//") -> count++
                odd -> inRaw = true
            }
        }
        return count
    }

    private val baselineFile = root.resolve("config/comment-baseline.txt")

    private fun loadBaseline(): Map<String, Int> =
        if (!baselineFile.isRegularFile()) {
            emptyMap()
        } else {
            baselineFile.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
                .associate { it.substringBeforeLast(' ') to it.substringAfterLast(' ').toInt() }
        }

    private fun currentCounts(): Map<String, Int> = sources().associate { f ->
        val rel = root.relativize(f).toString().replace('\\', '/')
        rel to disallowedCommentLines(rel, SourceIndex.lines(f))
    }.filterValues { it > 0 }.toSortedMap()

    @Test
    fun Comments_OnlyKdocOnEngineApiAndNoNewOthers() {
        val current = currentCounts()
        val update = System.getProperty("skate.commentBaseline.update") != null ||
            System.getenv("SKATE_COMMENT_BASELINE_UPDATE") != null
        if (update) {
            val header = "# Rule 13 ratchet: per file, comment lines that are not KDoc " +
                "in engine-runtime/engine-desktop. Counts may only shrink.\n"
            Files.createDirectories(baselineFile.parent)
            val body = current.entries.joinToString("\n", postfix = "\n") { "${it.key} ${it.value}" }
            Files.writeString(baselineFile, header + body)
            return
        }
        val baseline = loadBaseline()
        val offenders = current.filter { (file, n) -> n > (baseline[file] ?: 0) }
            .map { (file, n) -> "$file: $n comment lines, baseline ${baseline[file] ?: 0}" }
        assertTrue(
            offenders.isEmpty(),
            "Rule 13: the only comments allowed are KDoc on public API in engine-runtime/engine-desktop. " +
                "Remove the new comments:\n" +
                offenders.joinToString("\n"),
        )
    }

    @Test
    fun InlineComments_PlainLineBlockAndNonEngineKdocAreCounted() {
        val src = "// a\n/* b */\n/**\n * c\n */\nval x = 1\n"
        assertEquals(5, disallowedCommentLines("src/main/kotlin/A.kt", src.lines()))
        assertEquals(2, disallowedCommentLines("engine-runtime/src/main/kotlin/A.kt", src.lines()))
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

    private fun isScanned(rel: String): Boolean {
        val file = root.resolve(rel)
        if (file.parent == root) return isRootBuildScript(file)
        val kotlin = rel.endsWith(".kt") || rel.endsWith(".kts")
        return kotlin && scanRoots.any { dir ->
            file.startsWith(dir) && dir.relativize(file.parent).none { it.name in skippedDirs }
        }
    }

    @Test
    fun Cases_CountAndScanMatchTheHooks() {
        val file = root.resolve("tools/herdr/comment_rules_cases.txt")
        if (!file.isRegularFile()) return
        val missed = sources().map { root.relativize(it).toString().replace('\\', '/') }.filterNot(::isScanned)
        assertEquals(emptyList<String>(), missed)
        val header = Regex("""=== (\S+) scanned=(yes|no) disallowed=(\d+) forbidden=(\d+)""")
        val cases = file.readText().replace("\r\n", "\n").removeSuffix("\n").split(Regex("\n(?==== )")).drop(1)
        assertTrue(cases.size > 10, "only ${cases.size} cases read from $file")
        for (case in cases) {
            val lines = case.lines()
            val fields = checkNotNull(header.matchEntire(lines.first())) { lines.first() }.groupValues
            val rel = fields[1]
            val source = lines.drop(1)
            val expected = Triple(fields[2] == "yes", fields[3].toInt(), fields[4].toInt())
            val actual = Triple(isScanned(rel), disallowedCommentLines(rel, source), forbidden(source).size)
            assertEquals(expected, actual, rel)
        }
    }
}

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

class NonNullAssertionGuardTest {

    private val root = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
    private val scanRoots = (MainSources.kotlinRoots + TestSources.kotlinRoots).map { it.toPath() } +
        listOf("tools", "android").map(root::resolve).filter { it.isDirectory() }
    private val skippedDirs = setOf("build", ".gradle")
    private val baselineFile = root.resolve("config/non-null-assertion-baseline.txt")

    private fun rootBuildScripts(): List<Path> = Files.list(root).use { s ->
        s.filter { it.isRegularFile() && it.name.endsWith(".kts") }.toList()
    }

    private fun sources(): List<Path> = rootBuildScripts() + scanRoots.flatMap { r ->
        SourceIndex.files(r, skippedDirs).filter { p -> p.name.endsWith(".kt") || p.name.endsWith(".kts") }
    }.map { it.toAbsolutePath().normalize() }.distinct()

    private fun assertions(code: String): Int = Regex("!!").findAll(code).count()

    private fun currentCounts(): Map<String, Int> = sources().associate { f ->
        root.relativize(f).toString().replace('\\', '/') to assertions(SourceIndex.code(f))
    }.filterValues { it > 0 }.toSortedMap()

    private fun loadBaseline(): Map<String, Int> {
        if (!baselineFile.isRegularFile()) return emptyMap()
        return baselineFile.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
            .associate { it.substringBeforeLast(' ') to it.substringAfterLast(' ').trim().toInt() }
    }

    @Test
    fun NonNullAssertions_NoFileGainsOne() {
        val current = currentCounts()
        if (System.getenv("SKATE_NNA_BASELINE_UPDATE") != null) {
            val header = "# Rule 14(h) ratchet: per file, non-null assertions (!!) in code. Counts may only shrink.\n"
            val rows = current.entries.joinToString("\n", postfix = "\n") { "${it.key} ${it.value}" }
            Files.writeString(baselineFile, header + rows)
            return
        }
        val baseline = loadBaseline()
        assertTrue(
            baselineFile.isRegularFile() && sources().isNotEmpty(),
            "the !! scan finds no sources or its baseline file is missing: the guard is not live",
        )
        val offenders = current.filter { (file, n) -> n > (baseline[file] ?: 0) }
            .map { (file, n) -> "$file: $n non-null assertions, baseline ${baseline[file] ?: 0}" }
        assertTrue(
            offenders.isEmpty(),
            "Rule 14(h): no new `!!`. Use ?.let, ?:, requireNotNull/checkNotNull with a message, a local val after " +
                "a null check, or a non-null type:\n" + offenders.joinToString("\n"),
        )
    }

    @Test
    fun NonNullAssertions_CountsCodeAndTemplatesButNotCommentsOrStrings() {
        val src = "val a = b!!.c!!\n// d!!\nval e = \"f!! \${g!!}\"\nval h = x != y && !z\n"
        assertEquals(3, assertions(scanKotlinSource(src).code))
    }
}

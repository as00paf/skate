package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class DetektBaselineGuardTest {
    @Test
    fun DetektBaseline_NoUnstableRuleEntries() {
        val problems = baselineFiles().flatMap { file ->
            unstableEntries(SourceIndex.text(file)).map { "${file.relativeTo(File(".")).invariantSeparatorsPath}: $it" }
        }
        assertEquals(emptyList<String>(), problems, "fix these in the source (sort the imports) and drop the entries")
    }

    @Test
    fun DetektBaseline_ListingIsLive() {
        val paths = baselineFiles().map { it.relativeTo(File(".")).invariantSeparatorsPath }
        assertTrue("detekt-baseline.xml" in paths, "the listing misses the root baseline: $paths")
        assertTrue("engine-runtime/detekt-baseline.xml" in paths, "the listing misses engine-runtime: $paths")
    }

    @Test
    fun DetektBaseline_ReportsPlantedImportOrderingEntry() {
        val xml = """
            <?xml version="1.0" ?>
            <SmellBaseline>
              <ManuallySuppressedIssues></ManuallySuppressedIssues>
              <CurrentIssues>
                <ID>LongMethod:Foo.kt${'$'}Foo${'$'}fun bar()</ID>
                <ID>ImportOrdering:Foo.kt${'$'}import b.B import a.A</ID>
                <ID>MaxLineLength:ImportOrderingHelper.kt${'$'}val x = 1</ID>
              </CurrentIssues>
            </SmellBaseline>
        """.trimIndent()
        assertEquals(listOf("ImportOrdering:Foo.kt\$import b.B import a.A"), unstableEntries(xml))
    }

    private fun baselineFiles(): List<File> =
        File(".").walkTopDown()
            .onEnter { it.name !in skippedDirs }
            .filter { it.isFile && it.name == "detekt-baseline.xml" }
            .toList()

    companion object {
        private val unstableRules = setOf("ImportOrdering")
        private val skippedDirs = setOf(".git", ".gradle", "build", "graphify-out", "node_modules", ".idea")
        private val idPattern = Regex("<ID>([A-Za-z]+):(.*?)</ID>")

        fun unstableEntries(xml: String): List<String> =
            idPattern.findAll(xml)
                .filter { it.groupValues[1] in unstableRules }
                .map { "${it.groupValues[1]}:${it.groupValues[2]}" }
                .toList()
    }
}

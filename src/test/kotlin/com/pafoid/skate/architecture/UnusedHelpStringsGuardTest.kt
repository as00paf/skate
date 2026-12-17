package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** Window help lives in Markdown articles, so no editor string table keeps the old `help.<id>.*` popover text. */
class UnusedHelpStringsGuardTest {
    private val popoverKey = Regex("""^help\.[a-z_]+\.(what|how|related)\s*=""", RegexOption.MULTILINE)

    @Test
    fun StringTables_HaveNoPopoverHelpText() {
        val tables = File("src/main/resources/editor/strings").listFiles { f -> f.extension == "properties" }!!
        val hits = tables.filter { popoverKey.containsMatchIn(SourceIndex.text(it)) }.map { it.name }.sorted()
        assertEquals(emptyList<String>(), hits)
    }
}

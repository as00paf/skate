package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class UnusedHelpStringsGuardTest {
    private val popoverKey = Regex("""^help\.[a-z_]+\.(what|how|related)\s*=""", RegexOption.MULTILINE)

    @Test
    fun StringTables_HaveNoPopoverHelpText() {
        val tables = File("src/main/resources/editor/strings").listFiles { f -> f.extension == "properties" }!!
        val hits = tables.filter { popoverKey.containsMatchIn(SourceIndex.text(it)) }.map { it.name }.sorted()
        assertEquals(emptyList<String>(), hits)
    }
}

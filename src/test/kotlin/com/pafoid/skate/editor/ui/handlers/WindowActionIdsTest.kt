package com.pafoid.skate.editor.ui.handlers

import java.io.File
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WindowActionIdsTest {
    // EDT-130: Hide("project_wizard") matched no window, so the wizard stayed open over the opened project.
    @Test
    fun WindowActions_NamesCarryTheWindowPrefix() {
        val literal = Regex("""WindowAction\.(?:Show|Hide)\("([^"]+)"\)""")
        val bad = File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> literal.findAll(f.readText()).map { f.name to it.groupValues[1] } }
            .filter { !it.second.startsWith("window.") }.toList()
        assertTrue(bad.isEmpty(), "Window ids without the window. prefix match no window: $bad")
    }
}

package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.architecture.MainSources
import java.io.File
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WindowActionIdsTest {
    @Test
    fun WindowActions_NamesCarryTheWindowPrefix() {
        val literal = Regex("""WindowAction\.(?:Show|Hide)\("([^"]+)"\)""")
        val bad = MainSources.files()
            .flatMap { f -> literal.findAll(f.readText()).map { f.name to it.groupValues[1] } }
            .filter { !it.second.startsWith("window.") }.toList()
        assertTrue(bad.isEmpty(), "Window ids without the window. prefix match no window: $bad")
    }
}

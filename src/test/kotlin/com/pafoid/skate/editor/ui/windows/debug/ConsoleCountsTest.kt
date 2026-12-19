package com.pafoid.skate.editor.ui.windows.debug

import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ConsoleCountsTest {
    private val logs = listOf(
        LogEntry("a", LogLevel.INFO, "engine"),
        LogEntry("b", LogLevel.ERROR, "editor"),
        LogEntry("c", LogLevel.WARN, "engine"),
        LogEntry("d", LogLevel.ERROR, "game"),
    )

    @Test
    fun ConsoleCounts_PerSourceCountsOnlyThatTab() {
        assertEquals(0, ConsoleCounts(logs, ConsoleCounts.ENGINE)[LogLevel.ERROR])
        assertEquals(1, ConsoleCounts(logs, ConsoleCounts.EDITOR)[LogLevel.ERROR])
        assertEquals(1, ConsoleCounts(logs, ConsoleCounts.ENGINE)[LogLevel.WARN])
    }

    @Test
    fun ConsoleCounts_AllSourcesAndTotals() {
        assertEquals(2, ConsoleCounts.errors(logs))
        assertEquals(4, ConsoleCounts(logs).total)
        assertEquals(1, ConsoleCounts(logs, ConsoleCounts.EDITOR).total)
    }
}

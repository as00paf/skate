package com.pafoid.skate.editor.ui.windows.debug

import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.core.LoggerService.LogLevel

/** Log entries per level, for all sources or for one source tab. */
class ConsoleCounts(logs: Collection<LogEntry>, source: String? = null) {
    private val byLevel: Map<LogLevel, Int> =
        logs.filter { source == null || it.source == source }.groupingBy { it.level }.eachCount()

    operator fun get(level: LogLevel): Int = byLevel[level] ?: 0
    val total: Int get() = byLevel.values.sum()

    companion object {
        const val ENGINE = "engine"
        const val EDITOR = "editor"
        const val GAME = "game"

        fun errors(logs: Collection<LogEntry>): Int = ConsoleCounts(logs)[LogLevel.ERROR]
    }
}

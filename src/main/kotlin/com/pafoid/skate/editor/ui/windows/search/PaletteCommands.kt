package com.pafoid.skate.editor.ui.windows.search

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.search.data.SearchCategory
import com.pafoid.skate.editor.search.data.SearchResult
import com.pafoid.skate.editor.ui.windows.input.KeyBindingsWindow
import com.pafoid.skate.engine.core.StringManager

/** A command the palette offers itself, on top of the search providers (EDT-52F): it opens [window]. */
data class PaletteCommand(
    val id: String,
    val labelKey: String,
    val keywordsKey: String,
    val icon: String,
    val window: String,
) {
    fun toResult(strings: StringManager) = SearchResult(
        id = id,
        displayName = strings.getString(labelKey),
        category = SearchCategory.ACTION,
        subcategory = "",
        icon = icon,
        relevanceScore = 1f,
    )
}

object PaletteCommands {
    /** Test Input opens Key Bindings on its Test tab (EDT-51 §3.1, EDT-52I). */
    const val TEST_INPUT_WINDOW = KeyBindingsWindow.TEST_TAB

    val TEST_INPUT = PaletteCommand(
        id = "palette.test_input",
        labelKey = "search.command.test_input",
        keywordsKey = "search.command.test_input.keywords",
        icon = Icons.KEYBOARD,
        window = TEST_INPUT_WINDOW,
    )

    val ALL = listOf(TEST_INPUT)

    fun byId(id: String): PaletteCommand? = ALL.firstOrNull { it.id == id }

    /**
     * Commands whose label, keywords (from [text], the current language) or id contain every word of [query],
     * case-insensitive, so "test", "manette" or "gamepad" all find Test Input. A blank query matches nothing.
     */
    fun matching(query: String, text: (String) -> String): List<PaletteCommand> {
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return ALL.filter { command ->
            val haystack = listOf(text(command.labelKey), text(command.keywordsKey), command.id).joinToString(" ").lowercase()
            words.all { it in haystack }
        }
    }
}

package com.pafoid.skate.editor.search.providers

import com.pafoid.skate.editor.imgui.WindowCategory
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.search.BaseSearchProvider
import com.pafoid.skate.editor.search.data.SearchCategory
import com.pafoid.skate.editor.search.data.SearchResult
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager

class WindowSearchProvider(private val stringManager: StringManager) : BaseSearchProvider() {
    override val category: SearchCategory = SearchCategory.WINDOW

    override suspend fun search(query: String): List<SearchResult> =
        (WindowCategory.windows + SETTINGS_WINDOWS)
            .mapNotNull { window ->
                val title = stringManager.getString(window)
                val englishName = window.removePrefix("window.").replace('_', ' ')
                val nameScore = calculateRelevance(englishName, query) * NAME_WEIGHT
                val score = maxOf(calculateRelevance(title, query), nameScore)
                if (score > 0f) createSearchResult(window, title, score) else null
            }
            .sortedByDescending { it.relevanceScore }

    override fun navigate(result: SearchResult) {
        val window = result.metadata[WINDOW] as? String ?: return
        EditorViews.windows.show(window)
    }

    private fun createSearchResult(window: String, title: String, score: Float) = SearchResult(
        id = window,
        displayName = title,
        category = category,
        subcategory = "",
        icon = Icons.WINDOW_RESTORE,
        relevanceScore = score,
        metadata = mapOf(WINDOW to window),
    )

    private companion object {
        const val WINDOW = "window"
        const val NAME_WEIGHT = 0.9f
        val SETTINGS_WINDOWS = setOf("window.editor_settings", "window.project_settings", "window.keybindings")
    }
}

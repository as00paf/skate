package com.pafoid.skate.editor.search.providers

import com.pafoid.skate.editor.search.BaseSearchProvider
import com.pafoid.skate.editor.search.data.SearchCategory
import com.pafoid.skate.editor.search.data.SearchResult
import com.pafoid.skate.editor.ui.actions.ActionFailure
import com.pafoid.skate.editor.ui.actions.EditorAction
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.engine.core.Engine

/** The search palette's actions: the [EditorActions] entries that have a description. */
class ActionSearchProvider(
    val engine: Engine,
    private val actions: () -> List<EditorAction> = { EditorActions.searchable },
) : BaseSearchProvider() {
    private val stringManager = engine.stringManager
    private val logger = engine.logger

    override val category: SearchCategory = SearchCategory.ACTION

    override suspend fun search(query: String): List<SearchResult> {
        if (query.isBlank()) return emptyList()

        return actions()
            .mapNotNull { action ->
                val score = calculateActionScore(action, query)
                if (score > 0.0f) {
                    createSearchResult(action, score)
                } else {
                    null
                }
            }
            .sortedByDescending { it.relevanceScore }
    }

    override fun navigate(result: SearchResult) {
        val actionId = result.metadata["actionId"] as? String ?: return
        val action = actions().find { it.id == actionId } ?: return
        try {
            EditorActions.run(action)
        } catch (e: ActionFailure) {
            logger.logEditor("${action.id}: ${e.message}")
        }
    }

    private fun calculateActionScore(action: EditorAction, query: String): Float {
        var bestScore = 0.0f

        val displayName = stringManager.getString(action.labelKey)
        val displayNameScore = calculateRelevance(displayName, query)
        bestScore = maxOf(bestScore, displayNameScore)

        for (keyword in action.keywords) {
            val keywordScore = calculateRelevance(keyword, query)
            bestScore = maxOf(bestScore, keywordScore * 0.9f) // Keywords score slightly lower
        }

        // Try fuzzy match on display name if no exact match found
        if (bestScore == 0.0f) {
            bestScore = fuzzyMatch(displayName, query)
        }

        return bestScore
    }

    private fun createSearchResult(action: EditorAction, score: Float): SearchResult {
        return SearchResult(
            id = "action_${action.id}",
            displayName = stringManager.getString(action.labelKey),
            category = SearchCategory.ACTION,
            subcategory = stringManager.getString("search.action.subcategory"),
            description = action.descriptionKey?.let(stringManager::getString).orEmpty(),
            icon = action.icon,
            relevanceScore = score,
            metadata = mapOf(
                "actionId" to action.id
            )
        )
    }
}

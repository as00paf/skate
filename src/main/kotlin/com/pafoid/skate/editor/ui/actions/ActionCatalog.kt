package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.operations.UiAction
import com.pafoid.skate.engine.core.StringManager

object ActionCatalog {
    fun list(strings: StringManager, enabled: ((EditorAction) -> Boolean)? = null): List<UiAction> =
        EditorActions.all.map { action ->
            UiAction(
                id = action.id,
                label = strings.getString(action.labelKey),
                enabled = enabled?.let { runCatching { it(action) }.getOrDefault(false) },
                shortcut = action.shortcut?.takeIf { it.combo().isBound }?.display(),
                params = action.params,
                operation = EditorActions.operationOf(action.id),
                labelKey = action.labelKey,
                icon = action.icon,
                keywords = action.keywords,
            )
        }
}

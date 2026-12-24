package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.imgui.data.Icons

enum class GameUiView(val icon: String, val tooltipKey: String) {
    ALL(Icons.EYE, "tooltip.viewport_toolbar.game_ui.all"),
    SELECTED_CANVAS(Icons.CROSSHAIRS, "tooltip.viewport_toolbar.game_ui.selected_canvas"),
    HIDDEN(Icons.EYE_SLASH, "tooltip.viewport_toolbar.game_ui.hidden"),
    ;

    val next: GameUiView get() = entries[(ordinal + 1) % entries.size]

    val probeValue: String get() = name.lowercase()
}

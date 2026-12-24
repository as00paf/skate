package com.pafoid.skate.editor.imgui

enum class WindowCategory(val labelKey: String) {
    SCENE("menu.view.windows.scene"),
    ASSETS("menu.view.windows.assets"),
    DEBUG("menu.view.windows.debug"),
    SCRIPTING("menu.view.windows.scripting"),
    AUDIO("menu.view.windows.audio"),
    HELP("menu.view.windows.help"),
    PROJECT("menu.view.windows.project");

    companion object {
        private val byWindow = mapOf(
            "window.hierarchy" to SCENE,
            "window.game_viewport" to SCENE,
            "window.properties" to SCENE,
            "window.project" to SCENE,
            "window.post_process" to SCENE,
            "window.placement" to SCENE,
            "window.asset_browser" to ASSETS,
            "window.asset_store" to ASSETS,
            "window.video_to_animation" to ASSETS,
            "window.animation_editor" to ASSETS,
            "window.animator" to ASSETS,
            "window.console" to DEBUG,
            "window.profiler" to DEBUG,
            "window.command_history" to DEBUG,
            "window.render_graph" to DEBUG,
            "window.shell" to DEBUG,
            "window.script_editor" to SCRIPTING,
            "window.audio_inspector" to AUDIO,
            "window.help" to HELP,
            "window.version_control" to PROJECT,
            "window.achievements" to PROJECT,
            "window.quests" to PROJECT,
            "window.skills" to PROJECT,
            "window.currencies" to PROJECT,
            "window.weapons" to PROJECT,
            "window.shops" to PROJECT,
            "window.scenario_tests" to PROJECT,
        )

        val windows: Set<String> get() = byWindow.keys

        fun of(window: EditorWindow): WindowCategory? = of(window.name)

        fun of(windowName: String): WindowCategory? = byWindow[windowName]

        fun grouped(windows: List<EditorWindow>): Map<WindowCategory, List<EditorWindow>> =
            windows.filter { it !is EditorDialog }.mapNotNull { w -> of(w)?.let { it to w } }
                .groupBy({ it.first }, { it.second }).toSortedMap()
    }
}

package com.pafoid.skate.editor.imgui

object DefaultDockLayout {
    enum class Zone { LEFT, CENTER, RIGHT, RIGHT_LOWER, BOTTOM }

    const val LEFT_RATIO = 0.18f
    const val RIGHT_RATIO = 0.22f
    const val RIGHT_LOWER_RATIO = 0.4f
    const val BOTTOM_RATIO = 0.28f

    private val zones: Map<String, Zone> = linkedMapOf(
        "window.hierarchy" to Zone.LEFT,
        "window.project" to Zone.LEFT,
        "window.game_viewport" to Zone.CENTER,
        "window.properties" to Zone.RIGHT,
        "window.audio_inspector" to Zone.RIGHT,
        // Next to the Properties panel, like the Audio Inspector
        "window.post_process" to Zone.RIGHT,
        // Below Properties, so the selected object's Transform stays visible while placing.
        "window.placement" to Zone.RIGHT_LOWER,
        "window.asset_browser" to Zone.BOTTOM,
        "window.asset_store" to Zone.BOTTOM,
        "window.video_to_animation" to Zone.BOTTOM,
        "window.animation_editor" to Zone.BOTTOM,
        "window.animator" to Zone.BOTTOM,
        // Open by default as a bottom tab, so the viewport stays in front; Maximize can dock it over the viewport when
        // needed.
        "window.script_editor" to Zone.BOTTOM,
        "window.console" to Zone.BOTTOM,
        "window.profiler" to Zone.BOTTOM,
        "window.command_history" to Zone.BOTTOM,
        "window.render_graph" to Zone.BOTTOM,
        "window.shell" to Zone.BOTTOM,
        // Next to the Console when first opened.
        "window.help" to Zone.BOTTOM,
        "window.version_control" to Zone.BOTTOM,
        "window.scenario_tests" to Zone.BOTTOM,
        "window.achievements" to Zone.BOTTOM,
        "window.quests" to Zone.BOTTOM,
        "window.skills" to Zone.BOTTOM,
        "window.currencies" to Zone.BOTTOM,
        "window.weapons" to Zone.BOTTOM,
        "window.shops" to Zone.BOTTOM,
    )

    val ACTIVE_TABS = listOf("window.console")

    /** Dialogs, popups and settings windows have no zone and stay floating. */
    fun zoneOf(windowName: String): Zone? = zones[windowName]

    fun windowsIn(zone: Zone): List<String> = zones.filterValues { it == zone }.keys.toList()

    val docks = DockMemory()

    class DockMemory {
        private val current = HashMap<String, Int>()
        private val home = HashMap<String, Int>()

        /** [dockId] is ImGui's dock id of [window] this frame; 0 = floating. */
        fun record(window: String, dockId: Int) {
            if (dockId == 0) {
                current.remove(window)
                return
            }
            current[window] = dockId
            home.putIfAbsent(window, dockId)
        }

        fun resetTarget(window: String): Int? {
            val zone = zoneOf(window) ?: return null
            return windowsIn(zone).filter { it != window }.firstNotNullOfOrNull { current[it] } ?: home[window]
        }

        fun dockOfAny(windows: List<String>): Int? = windows.firstNotNullOfOrNull { current[it] }

        fun clear() {
            current.clear()
            home.clear()
        }
    }
}

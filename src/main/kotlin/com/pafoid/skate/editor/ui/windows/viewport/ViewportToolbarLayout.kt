package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.systems.PlayMode

enum class ToolbarButton {
    SELECT, TRANSLATE, ROTATE, SCALE, GIZMO_SPACE, SNAP, MEASURE,
    PLAY_PAUSE, STOP,

    /** Records Play's input actions to `Captures/input/`; from edit mode it starts Play too. */
    RECORD_INPUT,
    REPLAY, EXPORT_REPLAY,
    RESET, PHYSICS_DEBUG, IK_DEBUG,
    NAVIGATION_DEBUG,

    /** Cycles the edit view's game UI: all canvases, the selected element's canvas only, hidden. */
    GAME_UI,

    /** The aspect preview dropdown: the ratio the game image is drawn at, and the simulated notch. */
    ASPECT,
    SCREENSHOT, FULL_SCREEN,
    /** The viewport's `?` (the viewport has no title bar, so its help sits at the end of the toolbar). */
    HELP,
}

object ViewportToolbarLayout {
    val GROUPS: List<List<ToolbarButton>> = listOf(
        listOf(ToolbarButton.SELECT, ToolbarButton.TRANSLATE, ToolbarButton.ROTATE, ToolbarButton.SCALE, ToolbarButton.MEASURE),
        listOf(ToolbarButton.PLAY_PAUSE, ToolbarButton.STOP, ToolbarButton.RECORD_INPUT),
        listOf(ToolbarButton.REPLAY, ToolbarButton.EXPORT_REPLAY),
        listOf(
            ToolbarButton.RESET, ToolbarButton.PHYSICS_DEBUG, ToolbarButton.IK_DEBUG, ToolbarButton.NAVIGATION_DEBUG,
            ToolbarButton.GAME_UI, ToolbarButton.SCREENSHOT, ToolbarButton.FULL_SCREEN,
        ),
        listOf(ToolbarButton.ASPECT),
        // World/Local and Snap sit at the end, just before the `?`.
        listOf(ToolbarButton.GIZMO_SPACE, ToolbarButton.SNAP),
        listOf(ToolbarButton.HELP),
    )

    val GIZMOS: Set<ToolbarButton> = setOf(
        ToolbarButton.SELECT, ToolbarButton.TRANSLATE, ToolbarButton.ROTATE, ToolbarButton.SCALE, ToolbarButton.MEASURE,
        ToolbarButton.GIZMO_SPACE, ToolbarButton.SNAP,
    )

    fun isEnabled(button: ToolbarButton, mode: PlayMode, canReset: Boolean): Boolean = when (button) {
        in GIZMOS -> mode == PlayMode.EDIT
        ToolbarButton.STOP -> mode != PlayMode.EDIT
        ToolbarButton.REPLAY, ToolbarButton.EXPORT_REPLAY -> mode == PlayMode.PLAYING
        ToolbarButton.RESET -> canReset
        else -> true
    }

    /**
     * The toolbar's total width: every slot's [slotWidth], [buttonSpacing] between buttons of a group and
     * [separatorWidth] between groups.
     */
    fun totalWidth(
        groups: List<List<ToolbarButton>>,
        buttonSpacing: Float,
        separatorWidth: Float,
        slotWidth: (ToolbarButton) -> Float,
    ): Float {
        val buttons = groups.sumOf { group -> group.sumOf { slotWidth(it).toDouble() } }.toFloat()
        val spacings = groups.sumOf { (it.size - 1).coerceAtLeast(0) }
        val separators = (groups.size - 1).coerceAtLeast(0)
        return buttons + buttonSpacing * spacings + separatorWidth * separators
    }

    /** `16:9`, `project` (following the project), with `+safe` when the notch is simulated. */
    fun aspectProbeValue(aspect: ViewportAspect): String =
        (aspect.preset?.id ?: "project") + if (aspect.simulateSafeArea) "+safe" else ""

    private val LABELED: Set<ToolbarButton> = GIZMOS - setOf(ToolbarButton.GIZMO_SPACE, ToolbarButton.SNAP) + setOf(
        ToolbarButton.PLAY_PAUSE, ToolbarButton.STOP, ToolbarButton.RESET, ToolbarButton.PHYSICS_DEBUG,
        ToolbarButton.IK_DEBUG, ToolbarButton.NAVIGATION_DEBUG, ToolbarButton.GAME_UI, ToolbarButton.SCREENSHOT,
    )

    private val ICONS: Map<ToolbarButton, String> = mapOf(
        ToolbarButton.SELECT to Icons.MOUSE_POINTER, ToolbarButton.TRANSLATE to Icons.MOVE,
        ToolbarButton.ROTATE to Icons.ROTATE, ToolbarButton.SCALE to Icons.SCALE, ToolbarButton.MEASURE to Icons.RULER,
        ToolbarButton.STOP to Icons.STOP, ToolbarButton.RESET to Icons.REDO, ToolbarButton.PHYSICS_DEBUG to Icons.ATOM,
        ToolbarButton.IK_DEBUG to Icons.USER, ToolbarButton.NAVIGATION_DEBUG to Icons.ROUTE,
        ToolbarButton.SCREENSHOT to Icons.CAMERA,
    )

    /** The string key of the label shown beside [button]'s icon when the toolbar is wide, or null when it has none. */
    fun labelKey(button: ToolbarButton, mode: PlayMode): String? = when {
        button !in LABELED -> null
        button == ToolbarButton.PLAY_PAUSE ->
            "lbl.viewport_toolbar.label." + playLabel(mode)
        else -> "lbl.viewport_toolbar.label." + button.name.lowercase()
    }

    private fun playLabel(mode: PlayMode): String = when (mode) {
        PlayMode.PLAYING -> "pause"
        PlayMode.PAUSED -> "resume"
        else -> "play"
    }

    /** The icon of a labeled button except the game UI view's, which follows its state. */
    fun icon(button: ToolbarButton, mode: PlayMode): String =
        when {
            button != ToolbarButton.PLAY_PAUSE -> ICONS.getValue(button)
            showsPause(mode) -> Icons.PAUSE
            else -> Icons.PLAY
        }

    fun showsPause(mode: PlayMode): Boolean = mode == PlayMode.PLAYING

    /** The button's stable name for UI scripts: `toolbar.play_pause`. */
    fun probeKey(button: ToolbarButton): String = "toolbar." + button.name.lowercase()

    /**
     * What a button shows, for UI scripts' `expect`: Play/Pause what a press does (`play`, `pause`, `resume`), the
     * gizmo space `world` or `local`, an on/off button ([on] not null) `on` or `off`; null for the others.
     */
    fun probeValue(button: ToolbarButton, mode: PlayMode, localSpace: Boolean, on: Boolean?): String? = when {
        button == ToolbarButton.PLAY_PAUSE && showsPause(mode) -> "pause"
        button == ToolbarButton.PLAY_PAUSE -> if (mode == PlayMode.PAUSED) "resume" else "play"
        button == ToolbarButton.GIZMO_SPACE -> if (localSpace) "local" else "world"
        on != null -> if (on) "on" else "off"
        else -> null
    }
}

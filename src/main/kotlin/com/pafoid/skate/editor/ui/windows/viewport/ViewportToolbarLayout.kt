package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.systems.PlayMode

enum class ToolbarButton {
    SELECT, TRANSLATE, ROTATE, SCALE, GIZMO_SPACE, SNAP, MEASURE,
    PLAY_PAUSE, STOP,

    RECORD_INPUT,
    REPLAY, EXPORT_REPLAY,
    RESET, PHYSICS_DEBUG, IK_DEBUG,
    NAVIGATION_DEBUG,

    GAME_UI,

    ASPECT,
    SCREENSHOT, FULL_SCREEN,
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

    fun icon(button: ToolbarButton, mode: PlayMode): String =
        when {
            button != ToolbarButton.PLAY_PAUSE -> ICONS.getValue(button)
            showsPause(mode) -> Icons.PAUSE
            else -> Icons.PLAY
        }

    fun showsPause(mode: PlayMode): Boolean = mode == PlayMode.PLAYING

    fun probeKey(button: ToolbarButton): String = "toolbar." + button.name.lowercase()

    fun probeValue(button: ToolbarButton, mode: PlayMode, localSpace: Boolean, on: Boolean?): String? = when {
        button == ToolbarButton.PLAY_PAUSE && showsPause(mode) -> "pause"
        button == ToolbarButton.PLAY_PAUSE -> if (mode == PlayMode.PAUSED) "resume" else "play"
        button == ToolbarButton.GIZMO_SPACE -> if (localSpace) "local" else "world"
        on != null -> if (on) "on" else "off"
        else -> null
    }
}

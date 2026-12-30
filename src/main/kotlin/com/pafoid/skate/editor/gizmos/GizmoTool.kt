package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.KeyCombo

object GizmoTool {
    const val NONE = -1
    const val TRANSLATE_GIZMO = 0
    const val ROTATION_GIZMO = 1
    const val SCALE_GIZMO = 2
    const val SELECTION_GIZMO = 3
    const val MEASURE_GIZMO = 4

    fun pressed(mappings: EditorInputMappings, isHeld: (KeyCombo) -> Boolean): Int = listOf(
        EditorShortcuts.GIZMO_TRANSLATE to TRANSLATE_GIZMO,
        EditorShortcuts.GIZMO_ROTATE to ROTATION_GIZMO,
        EditorShortcuts.GIZMO_SCALE to SCALE_GIZMO,
        EditorShortcuts.GIZMO_SELECT to SELECTION_GIZMO,
        EditorShortcuts.MEASURE to MEASURE_GIZMO,
    ).firstOrNull { (shortcut, _) -> isHeld(shortcut.combo(mappings)) }?.second ?: NONE
}

package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputMappings

/** The viewport tools the toolbar and the tool keys pick (`GizmoSystem.usingGizmo`). */
object GizmoTool {
    const val NONE = -1
    const val TRANSLATE_GIZMO = 0
    const val ROTATION_GIZMO = 1
    const val SCALE_GIZMO = 2
    const val SELECTION_GIZMO = 3
    const val MEASURE_GIZMO = 4

    /** The tool whose key is down, first match in toolbar order; none while Ctrl is held, so Ctrl+<key> shortcuts do not switch tools. */
    fun pressed(mappings: EditorInputMappings, controlDown: Boolean, isKeyDown: (Int) -> Boolean): Int {
        if (controlDown) return NONE
        return listOf(
            mappings.gizmoTranslate to TRANSLATE_GIZMO,
            mappings.gizmoRotate to ROTATION_GIZMO,
            mappings.gizmoScale to SCALE_GIZMO,
            mappings.gizmoSelect to SELECTION_GIZMO,
            mappings.measureTool to MEASURE_GIZMO,
        ).firstOrNull { (binding, _) -> isKeyDown(binding.keyboardKey) }?.second ?: NONE
    }
}

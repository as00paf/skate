package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputMappings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

class GizmoToolTest {
    private val mappings = EditorInputMappings()

    @Test
    fun ToolKey_PicksItsTool() {
        assertEquals(GizmoTool.ROTATION_GIZMO, GizmoTool.pressed(mappings, false) { it == GLFW.GLFW_KEY_3 })
        assertEquals(GizmoTool.MEASURE_GIZMO, GizmoTool.pressed(mappings, false) { it == GLFW.GLFW_KEY_M })
    }

    @Test
    fun ControlHeld_PicksNoTool() {
        assertEquals(GizmoTool.NONE, GizmoTool.pressed(mappings, true) { it == GLFW.GLFW_KEY_2 })
    }

    @Test
    fun SeveralKeys_TranslateWinsInToolbarOrder() {
        assertEquals(GizmoTool.TRANSLATE_GIZMO, GizmoTool.pressed(mappings, false) { true })
    }
}

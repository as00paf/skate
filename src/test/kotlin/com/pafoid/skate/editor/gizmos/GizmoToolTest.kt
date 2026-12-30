package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.data.KeyCombo
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.Engine
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

class GizmoToolTest {
    private val mappings = EditorInputMappings()

    @Test
    fun ToolKey_PicksItsTool() {
        assertEquals(GizmoTool.ROTATION_GIZMO, GizmoTool.pressed(mappings) { it == KeyCombo(GLFW.GLFW_KEY_E) })
        assertEquals(GizmoTool.MEASURE_GIZMO, GizmoTool.pressed(mappings) { it == KeyCombo(GLFW.GLFW_KEY_M) })
    }

    @Test
    fun ControlHeld_PicksNoTool() {
        assertEquals(GizmoTool.NONE, GizmoTool.pressed(mappings) { it == KeyCombo(GLFW.GLFW_KEY_W, ctrl = true) })
    }

    @Test
    fun SeveralKeys_TranslateWinsInToolbarOrder() {
        assertEquals(GizmoTool.TRANSLATE_GIZMO, GizmoTool.pressed(mappings) { true })
    }

    @Test
    fun GizmoSystem_OpensOnTranslateAndKeepsTheToolOnRepeatClick() {
        val gizmos = GizmoSystem(
            mockk<Engine>(relaxed = true),
            mockk(relaxed = true),
            UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true)),
            EditorCamera(mockk(relaxed = true), EditorInputState()),
            EditorInputState(),
        )
        assertEquals(GizmoTool.TRANSLATE_GIZMO, gizmos.usingGizmo)
        gizmos.toggleGizmo(GizmoTool.SELECTION_GIZMO)
        gizmos.toggleGizmo(GizmoTool.SELECTION_GIZMO)
        assertEquals(GizmoTool.SELECTION_GIZMO, gizmos.usingGizmo)
    }
}

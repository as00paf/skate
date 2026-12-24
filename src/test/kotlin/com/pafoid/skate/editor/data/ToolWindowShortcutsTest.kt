package com.pafoid.skate.editor.data

import com.pafoid.skate.editor.imgui.EditorLayoutStore
import com.pafoid.skate.engine.input.InputBinding
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.lwjgl.glfw.GLFW
import java.io.File

class ToolWindowShortcutsTest {
    @TempDir
    lateinit var dir: File

    private val m = EditorInputMappings()

    @Test
    fun NoDefaultConflicts_AndUnboundShortcutsNeverConflict() {
        assertEquals(emptyList<Pair<EditorShortcut, EditorShortcut>>(), EditorShortcuts.conflicts(m))
        val console = EditorShortcuts.toolWindow("window.console").orFail()
        val help = EditorShortcuts.toolWindow("window.help").orFail()
        help.binding.orFail().set(m, InputBinding(keyboardKey = GLFW.GLFW_KEY_4))
        assertEquals(listOf(help), EditorShortcuts.conflictsOf(console, m))
    }

    @Test
    fun Rebinding_IsSaved_AndResetRestoresTheDefault() {
        val console = EditorShortcuts.toolWindow("window.console").orFail()
        console.binding.orFail().set(m, InputBinding(keyboardKey = GLFW.GLFW_KEY_C))
        assertEquals("Alt+C", console.display(m))
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val back = json.decodeFromString(EditorInputMappings.serializer(), json.encodeToString(EditorInputMappings.serializer(), m))
        assertEquals("Alt+C", console.display(back))
        m.resetToDefault()
        assertEquals("Alt+4", console.display(m))
        assertEquals(EditorInputMappings(), m)
    }

    @Test
    fun SettingsSavedBefore_UseTheDefaults() {
        val json = Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString(EditorInputMappings.serializer(), "{}")
        assertEquals("Alt+1", EditorShortcuts.toolWindow("window.project").orFail().display(old))
        old.toolWindows = mapOf("window.console" to InputBinding(keyboardKey = GLFW.GLFW_KEY_C))
        assertEquals(
            "Alt+2",
            EditorShortcuts.toolWindow("window.hierarchy").orFail().display(old),
            "a window missing from the map",
        )
    }

    @Test
    fun TheBarsPlacement_IsSavedWithTheLayout_AndResetDeletesIt() {
        val store = EditorLayoutStore(File(dir, "imgui.ini"), File(dir, "imgui.windows"), File(dir, "imgui.toolbars"))
        assertNull(store.loadToolBars())
        store.saveToolBars("LEFT_TOP=window.console")
        assertEquals("LEFT_TOP=window.console", store.loadToolBars())
        store.clear()
        assertNull(store.loadToolBars())
    }
}

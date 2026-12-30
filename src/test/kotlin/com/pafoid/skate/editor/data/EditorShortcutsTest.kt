package com.pafoid.skate.editor.data

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.BindingNames
import com.pafoid.skate.engine.input.InputBinding
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW
import kotlin.reflect.full.memberProperties

class EditorShortcutsTest {

    @Test
    fun Defaults_HaveNoConflicts() {
        assertEquals(emptyList<Pair<EditorShortcut, EditorShortcut>>(), EditorShortcuts.conflicts(EditorInputMappings()))
    }

    @Test
    fun SameKeyOnTwoGlobalShortcuts_IsAConflict() {
        val mappings = EditorInputMappings(focusSelected = InputBinding(keyboardKey = GLFW.GLFW_KEY_DELETE))
        assertEquals(listOf(EditorShortcuts.DELETE), EditorShortcuts.conflictsOf(EditorShortcuts.FOCUS, mappings))
    }

    @Test
    fun HierarchyKeys_DoNotConflictWithGlobalKeys() {
        val m = EditorInputMappings()
        assertEquals(EditorShortcuts.SELECT_FIRST.combo(m), EditorShortcuts.CAMERA_RESET.combo(m))
        assertTrue(EditorShortcuts.conflictsOf(EditorShortcuts.CAMERA_RESET, m).isEmpty())
    }

    @Test
    fun ModifiersAreFixed_AndPartOfTheCombo() {
        val m = EditorInputMappings()
        assertEquals("Ctrl+D", EditorShortcuts.DUPLICATE.display(m))
        assertEquals("D", EditorShortcuts.CAMERA_RIGHT.display(m))
        assertEquals("Ctrl+Shift+Z", EditorShortcuts.REDO_ALT.display(m))
        assertFalse(EditorShortcuts.SAVE_SCENE.combo(m) == EditorShortcuts.SAVE_SCENE_AS.combo(m))
    }

    @Test
    fun KeyNames_FollowTheEditorLanguage() {
        KeyNames.strings = StringManager(mockk(relaxed = true), "fr").apply {
            loadStrings(Assets.Strings.EDITOR_STRINGS)
            addStrings("${Assets.Strings.GAME_STRINGS}/${BindingNames.TABLE}")
        }
        try {
            assertEquals("Ctrl+Maj+Espace", KeyCombo(GLFW.GLFW_KEY_SPACE, ctrl = true, shift = true).display())
            assertEquals("Suppr", EditorShortcuts.DELETE.display(EditorInputMappings()))
        } finally {
            KeyNames.strings = null
        }
    }

    @Test
    fun Rebinding_ChangesTheDisplayedCombo() {
        val m = EditorInputMappings()
        EditorShortcuts.FOCUS.binding.orFail().set(m, InputBinding(keyboardKey = GLFW.GLFW_KEY_F3))
        assertEquals("F3", EditorShortcuts.FOCUS.display(m))
    }

    @Test
    fun EveryBinding_IsInTheCatalog_AndResetRestoresAll() {
        val bindings = EditorInputMappings::class.memberProperties.filter { it.returnType.classifier == InputBinding::class }.map { it.name }.toSet()
        val catalogued = EditorShortcuts.rebindable.mapNotNull { (it.binding as? PropertyBinding)?.name }.toSet()
        assertEquals(bindings, catalogued, "every key in EditorInputMappings needs a catalog entry (label, scope) and vice versa")

        val m = EditorInputMappings()
        EditorShortcuts.rebindable.forEach { it.binding.orFail().set(m, InputBinding(keyboardKey = GLFW.GLFW_KEY_F9)) }
        m.resetToDefault()
        assertEquals(EditorInputMappings(), m)
    }

    @Test
    fun FocusClaims_LastOneFrame() {
        val combo = EditorShortcuts.COPY.combo(EditorInputMappings())
        EditorFocus.claim(combo)
        assertFalse(EditorFocus.isClaimed(combo), "a claim applies from the next frame")
        EditorFocus.endFrame()
        assertTrue(EditorFocus.isClaimed(combo))
        EditorFocus.endFrame()
        assertFalse(EditorFocus.isClaimed(combo))
    }
}

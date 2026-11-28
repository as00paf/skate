package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.components.InputActionRefs
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.InputContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputActionRefsTest {

    private val translations = mapOf("action.jump" to "Jump", "action.menu_back" to "Back")
    private val translate: (String) -> String? = translations::get

    private fun def(id: String, context: InputContext, category: String = "General", origin: ActionOrigin = ActionOrigin.CODE, name: String? = null) =
        ActionDefinition(id, context, category, origin = origin, displayName = name)

    @Test
    fun InputActionRefs_CameraCycleActionIdIsAnActionRef() {
        assertTrue(InputActionRefs.isInputActionRef(CameraCycleComponent::class.java.getDeclaredField("actionId")))
        assertFalse(InputActionRefs.isInputActionRef(CameraCycleComponent::class.java.getDeclaredField("buttonName")))
        assertFalse(InputActionRefs.isInputActionRef(FollowCameraComponent::class.java.getDeclaredField("targetName")))
    }

    @Test
    fun InputActionRefs_EntriesGroupByBuiltInContextFirstThenCategoryAndName() {
        val defs = listOf(
            def("vehicle_horn", InputContext("vehicle"), "Vehicle"),
            def("menu_back", InputContext.UI, "Menu"),
            def("zoom", InputContext.GAMEPLAY, "Camera"),
            def("jump", InputContext.GAMEPLAY, "Movement"),
            def("dash", InputContext.GAMEPLAY, "Movement", ActionOrigin.PROJECT, name = "Dash"),
        )
        val entries = InputActionRefs.entries(defs, translate)
        assertEquals(listOf("zoom", "dash", "jump", "menu_back", "vehicle_horn"), entries.map { it.id })
        assertEquals(listOf("gameplay", "gameplay", "gameplay", "ui", "vehicle"), entries.map { it.context })
    }

    @Test
    fun InputActionRefs_EntryNameUsesTranslationThenPlainNameThenId() {
        val entries = InputActionRefs.entries(
            listOf(def("jump", InputContext.GAMEPLAY), def("dash", InputContext.GAMEPLAY, name = "Dash"), def("raw", InputContext.GAMEPLAY)),
            translate,
        ).associateBy { it.id }
        assertEquals("Jump (jump)", entries.getValue("jump").label)
        assertEquals("Dash (dash)", entries.getValue("dash").label)
        assertEquals("raw", entries.getValue("raw").label)
        assertEquals(ActionOrigin.PROJECT, InputActionRefs.entries(listOf(def("p", InputContext.UI, origin = ActionOrigin.PROJECT)), translate).single().origin)
    }

    @Test
    fun InputActionRefs_FilterMatchesNameOrIdIgnoringCase() {
        val entries = InputActionRefs.entries(listOf(def("jump", InputContext.GAMEPLAY), def("menu_back", InputContext.UI)), translate)
        assertEquals(listOf("jump"), InputActionRefs.filter(entries, "JU").map { it.id })
        assertEquals(listOf("menu_back"), InputActionRefs.filter(entries, "back").map { it.id })
        assertEquals(listOf("menu_back"), InputActionRefs.filter(entries, "menu_").map { it.id })
        assertEquals(2, InputActionRefs.filter(entries, "  ").size)
    }

    @Test
    fun InputActionRefs_UnknownFlagsOnlySetIdsMissingFromTheMap() {
        val map = ActionMap().apply { define(def("jump", InputContext.GAMEPLAY)) }
        assertFalse(InputActionRefs.isUnknown("jump", map.names))
        assertFalse(InputActionRefs.isUnknown("", map.names), "empty means no action")
        assertFalse(InputActionRefs.isUnknown(null, map.names))
        assertTrue(InputActionRefs.isUnknown("missing", map.names))
    }

    @Test
    fun InputActionRefs_DefaultCameraCycleActionIsListedOnceRegistered() {
        val map = ActionMap()
        CameraCycle.bindDefaults(map)
        val ids = InputActionRefs.entries(map.definitions(), translate).map { it.id }
        assertTrue(CameraCycle.ACTION in ids)
        assertFalse(InputActionRefs.isUnknown(CameraCycleComponent().actionId, map.names))
    }
}

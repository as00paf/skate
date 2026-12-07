package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.LocomotionConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-121: review fixes of the LocomotionComponent inspector (preset filter, owned animations map, undo). */
class LocomotionInspectorTest {
    private var clock = 0L
    private val tracker = InspectorEditTracker { clock }

    @Suppress("UNCHECKED_CAST")
    private fun LocomotionComponent.editableAnimations() = animations as MutableMap<String, String>

    @Test
    fun onlyCharacterConfigs_ArePresets() {
        assertTrue(isLocomotionPreset("Data/skater.character.json"))
        assertTrue(isLocomotionPreset("engine:Data/skater.character.json"))
        assertTrue(isLocomotionPreset("Data/Hero.CHARACTER.JSON"))
        assertFalse(isLocomotionPreset("Data/inputs.json"), "any other JSON would load as a default preset")
        assertFalse(isLocomotionPreset("Data/skater.controller.json"))
        assertFalse(isLocomotionPreset("Data/notes.txt"))
    }

    @Test
    fun ownAnimations_EditingOneComponentLeavesTheDefaultAndOthersAlone() {
        val edited = LocomotionComponent()
        val other = locomotionOf(LocomotionConfig())
        // GPL-51: each component starts with its own copy of the default.
        assertEquals(LocomotionConfig.DEFAULT_ANIMATIONS, edited.animations)
        assertNotSame(LocomotionConfig.DEFAULT_ANIMATIONS, edited.animations)

        edited.ownAnimations()
        edited.editableAnimations()["IDLE"] = "wave"

        assertEquals("idle", LocomotionConfig.DEFAULT_ANIMATIONS["IDLE"])
        assertEquals("idle", other.animations["IDLE"])
        assertEquals("idle", LocomotionComponent().animations["IDLE"])
    }

    @Test
    fun ownAnimations_SeparatesAMapSharedThroughTheConstructor() {
        val shared = LinkedHashMap(LocomotionConfig.DEFAULT_ANIMATIONS)
        val edited = LocomotionComponent(animations = shared)
        val other = LocomotionComponent(animations = shared)
        assertSame(shared, edited.animations, "precondition: the constructor keeps the map it is given")

        edited.ownAnimations()
        edited.editableAnimations()["IDLE"] = "wave"

        assertEquals("idle", shared["IDLE"])
        assertEquals("idle", other.animations["IDLE"])
    }

    @Test
    fun ownAnimations_CopiesOncePerMap() {
        val component = LocomotionComponent()
        component.ownAnimations()
        val owned = component.animations
        assertNotSame(LocomotionConfig.DEFAULT_ANIMATIONS, owned)

        component.ownAnimations()
        assertSame(owned, component.animations, "the map editor keys its draft on the map's identity")

        val preset = mapOf("IDLE" to "breathe")
        component.applyPreset(LocomotionConfig(animations = preset))
        component.ownAnimations()
        assertNotSame(preset, component.animations)
        assertEquals(preset, component.animations)
    }

    @Test
    fun animationsMapEdit_IsOneUndoableEdit() {
        val component = LocomotionComponent().also { it.ownAnimations() }

        tracker.track(component) { component.editableAnimations()["IDLE"] = "wave" }
        val edit = tracker.settle(anyItemActive = false).single()

        assertEquals(setOf("animations"), edit.changes.keys.map { it.name }.toSet())
        EditComponentFieldsCommand(component, edit.changes).undo()
        assertEquals("idle", component.animations["IDLE"])
    }

    @Test
    fun presetLoad_IsOneEdit_AndUndoRestoresTuningAndAnimations() {
        val component = LocomotionComponent().also { it.ownAnimations() }

        tracker.track(component) {
            component.applyPreset(LocomotionConfig(walkSpeed = 1f, animations = mapOf("IDLE" to "breathe")))
            component.ownAnimations()
        }
        val edit = tracker.settle(anyItemActive = false).single()
        assertTrue(edit.changes.keys.map { it.name }.containsAll(listOf("walkSpeed", "animations")), edit.changes.keys.toString())

        EditComponentFieldsCommand(component, edit.changes).undo()
        assertEquals(2.5f, component.walkSpeed)
        assertEquals(LocomotionConfig.DEFAULT_ANIMATIONS, component.animations)
    }
}

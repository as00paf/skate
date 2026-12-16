package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class NestedGameObjectRefTest {
    private val scene = Scene("S").apply { addChild(GameObject("SpotCamera")); addChild(GameObject("DroneCam")) }
    private lateinit var engine: Engine

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(1200f, 900f, theme = "dark")

    @BeforeEach
    fun setup() {
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        engine = mockk(relaxed = true) {
            every { stringManager } returns strings
            every { sceneManager.currentScene } returns scene
        }
    }

    @AfterEach
    fun teardown() {
        StringFields.pickerProbe = null
    }

    private fun frame(skater: SkateStateComponent, tracker: InspectorEditTracker, pick: ((String?) -> Unit) -> Unit = {}): List<String> {
        val drawn = mutableListOf<String>()
        StringFields.pickerProbe = { id, set -> drawn += id; pick(set) }
        val field = SkateStateComponent::class.java.getDeclaredField("spotCamera")
        ImGuiTestHarness.windowFrame("Inspector") {
            tracker.track(skater) {
                ImGui.setNextItemOpen(true)
                StructuredFields.field(engine, skater, field, "Spot Camera", "component.SkateStateComponent.spotCamera.tooltip")
            }
        }
        return drawn
    }

    @Test
    fun NestedCameraName_DrawsTheObjectPicker() {
        val drawn = frame(SkateStateComponent(), InspectorEditTracker { 0L })
        assertEquals(listOf("cameraName"), drawn, "only the @GameObjectRef field gets a picker (spotTag stays plain text)")
    }

    @Test
    fun PickingAnObject_IsOneUndoableEdit() {
        val skater = SkateStateComponent()
        val tracker = InspectorEditTracker { 0L }
        frame(skater, tracker) { set -> set("DroneCam") }
        assertEquals("DroneCam", skater.spotCamera.cameraName)

        val edit = tracker.settle(anyItemActive = false).single()
        val command = EditComponentFieldsCommand(skater, edit.changes)
        command.undo()
        assertEquals("SpotCamera", skater.spotCamera.cameraName)
        command.execute()
        assertEquals("DroneCam", skater.spotCamera.cameraName)
    }
}

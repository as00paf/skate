package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.game.player.SkateStateComponent
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-149: a `@GameObjectRef` String inside a nested object (SkateStateComponent.spotCamera.cameraName) gets the
 * object picker and hierarchy drop in the generic inspector, and a pick is one undoable edit. Headless ImGui frames.
 */
class NestedGameObjectRefTest {
    private val scene = Scene("S").apply { addChild(GameObject("SpotCamera")); addChild(GameObject("DroneCam")) }
    private lateinit var engine: Engine

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1200f, 900f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        ImGuiStyleManager.sync("dark")
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        engine = mockk(relaxed = true) {
            every { stringManager } returns strings
            every { sceneManager.currentScene } returns scene
        }
    }

    @AfterEach
    fun teardown() {
        StringFields.pickerProbe = null
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    /** One frame of the spotCamera field with its header open; [pick] runs inside the inspector call, as a click would. */
    private fun frame(skater: SkateStateComponent, tracker: InspectorEditTracker, pick: ((String?) -> Unit) -> Unit = {}): List<String> {
        val drawn = mutableListOf<String>()
        StringFields.pickerProbe = { id, set -> drawn += id; pick(set) }
        val field = SkateStateComponent::class.java.getDeclaredField("spotCamera")
        ImGui.newFrame()
        ImGui.begin("Inspector")
        tracker.track(skater) {
            ImGui.setNextItemOpen(true)
            StructuredFields.field(engine, skater, field, "Spot Camera", "component.SkateStateComponent.spotCamera.tooltip")
        }
        ImGui.end()
        ImGui.render()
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

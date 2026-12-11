package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowController
import com.pafoid.skate.editor.animation.controllereditor.ResolvedController
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.LayerBlend
import com.pafoid.skate.engine.animation.graph.LayerDef
import com.pafoid.skate.engine.animation.graph.MaskPreset
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** EDT-168: the Layers section of the Animator window renders every layer kind with balanced scopes and only keys. */
class AnimatorWindowLayersRenderTest {
    @TempDir lateinit var dir: File

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        ImGuiStyleManager.sync("dark")
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    @Test
    fun Layers_Render_WithEveryBlendAndMask_AndDrawOnlyKeys() {
        val requested = mutableSetOf<String>()
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg<String>().also { requested += it } }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg<String>().also { requested += it } }
        val engine = mockk<Engine>(relaxed = true) { every { stringManager } returns strings }
        val projects = mockk<ProjectManager>(relaxed = true) { every { getProjectDirectory() } returns dir }
        val asset = AnimationControllerAsset(
            "c", "idle", listOf(StateDef("idle", "")),
            layers = listOf(
                LayerDef("Aim", "Off", listOf(StateDef("Off", ""), StateDef("Aiming", "aim")), mask = AnimatorMaskDef(MaskPreset.UPPER_BODY)),
                LayerDef("Flinch", "Off", listOf(StateDef("Off", ""), StateDef("Hit", "hit")), blend = LayerBlend.ADDITIVE, weight = 0.5f,
                    mask = AnimatorMaskDef(MaskPreset.SUBTREE, "Spine")),
            ),
        )
        val file = File(dir, "c.controller.json").apply { writeText(asset.toJson()) }
        val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val controller = AnimatorWindowController(
            execute = { undo.executeCommand(it) },
            resolve = { p -> if (File(p).isFile) ResolvedController(p, File(p), File(p).readText()) else null },
        )
        val window = AnimatorWindow(engine, mockk<Editor>(relaxed = true), projects, controller).also { it.isOpen.set(true) }
        assertTrue(controller.open(file.absolutePath))

        repeat(3) {
            ImGui.newFrame()
            ImGui.setNextWindowPos(20f, 20f)
            ImGui.setNextWindowSize(1400f, 700f)
            window.imgui()
            ImGui.render()
        }

        // The icon buttons' tooltips are read on hover only; EditorStringKeysTest checks that they exist
        val expected = listOf(
            "lbl.animator_window.layers", "btn.animator_window.add_layer", "lbl.animator_window.layer_name.tooltip",
            "lbl.animator_window.layer_blend.override", "lbl.animator_window.layer_blend.additive", "lbl.animator_window.layer_blend.tooltip",
            "lbl.animator_window.layer_weight", "lbl.animator_window.layer_weight.tooltip", "lbl.animator_window.layer_mask.tooltip",
            "lbl.animator.mask.upper_body", "lbl.animator.mask.subtree", "lbl.animator.mask_bone.tooltip",
            "lbl.animator_window.layer_off", "lbl.animator_window.layer_states.tooltip",
        )
        assertEquals(emptyList<String>(), expected.filter { it !in requested }, "keys the layers section should draw")
        // Sideways fit with the real strings, at every density and scale: AnimatorWindowLayoutTest (its controller has layers)
        assertEquals(0, undo.getUndoCount(), "drawing alone never edits")

        // EDT-169: a layer's graph, with one of its states selected, then the base states again
        requested.clear()
        controller.showGraph("Aim")
        controller.select("Aiming")
        repeat(2) { ImGui.newFrame(); window.imgui(); ImGui.render() }
        assertEquals(
            emptyList<String>(),
            listOf("lbl.animator_window.states_of_layer", "lbl.animator_window.graph.base", "lbl.animator_window.graph.tooltip").filter { it !in requested },
        )
        controller.showGraph(null)
        repeat(2) { ImGui.newFrame(); window.imgui(); ImGui.render() }
        assertEquals(0, undo.getUndoCount(), "switching graphs never edits")

        // Without layers it says so
        controller.layers.remove("Aim"); controller.layers.remove("Flinch")
        requested.clear()
        ImGui.newFrame(); window.imgui(); ImGui.render()
        assertTrue("lbl.animator_window.no_layers" in requested)
    }
}

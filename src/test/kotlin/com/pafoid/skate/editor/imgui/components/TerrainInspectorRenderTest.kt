package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.editor.terrain.TerrainTool
import com.pafoid.skate.editor.terrain.TerrainToolState
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.terrain.StampFootprint
import com.pafoid.skate.engine.terrain.TerrainStamp
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-92: the terrain inspector draws headless with its Asset, Tools and Stamps sections open, for every tool, with
 * and without an asset and a selected stamp, with balanced ImGui stacks and only string keys (no literal text).
 */
class TerrainInspectorRenderTest {
    private val asserts = mutableListOf<String>()
    private val requested = mutableSetOf<String>()

    private val strings = mockk<StringManager>(relaxed = true) {
        every { getString(any()) } answers { firstArg<String>().also { requested += it }.let { "!!$it!!" } }
        every { getString(any(), *anyVararg()) } answers { firstArg<String>().also { requested += it }.let { "!!$it!!" } }
        every { hasString(any()) } returns false
    }
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { eventSystem } returns EventSystem()
        every { logger } returns LoggerService().apply { consoleSink = { _, _ -> } }
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.uiScale = { 1f }
        ImGuiStyleManager.appearance = { AppearanceSettings.THEME_ONLY }
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        MImGui.strings = null
        TerrainToolState.shared.reset()
        TerrainSettingsInspector.expandAll = false
    }

    private fun terrain(): TerrainComponent {
        val t = TerrainComponent(sizeMetres = 32f, sampleSpacing = 1f, chunkQuads = 8, recipe = everyStepRecipe(),
            streaming = TerrainStreaming.OFF, seedName = "terrain/inspector")
        GameObject("Hills").addComponent(Transform()).addComponent(t)
        t.runtime.ensureBuilt(t.key(1L), parallel = false)
        t.stamps += TerrainStamp(x = 2f)
        t.stamps += TerrainStamp(footprint = StampFootprint.CIRCLE, radius = 3f)
        return t
    }

    private fun draw(t: TerrainComponent, frames: Int = 3) {
        ImGui.createContext()
        ImGui.setAssertCallback(object : ImAssertCallback() {
            override fun imAssertCallback(assertion: String, line: Int, file: String) { asserts += "$assertion ($file:$line)" }
        })
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.sync("dark")
        try {
            repeat(frames) {
                ImGui.newFrame()
                ImGui.setNextWindowPos(20f, 20f)
                ImGui.setNextWindowSize(460f, 960f)
                ImGui.begin("Properties##terrain_probe")
                // Open the collapsing headers the inspector draws (stable IDs: text###key)
                for (key in SECTIONS) ImGui.getStateStorage().setInt(ImGui.getID(strings.label(key)), 1)
                TerrainSettingsInspector.expandAll = true
                t.imgui(engine)
                ImGui.end()
                ImGui.render()
            }
        } finally {
            ImGui.destroyContext()
        }
    }

    @Test
    fun TerrainInspector_EveryTool_DrawsWithBalancedStacks_AndOnlyKeys() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        val t = terrain()
        val state = TerrainToolState.shared
        for (tool in TerrainTool.entries) {
            state.tool = tool
            state.selectedStamp = if (tool == TerrainTool.STAMP) 1 else 0
            draw(t)
            assertTrue(asserts.isEmpty(), "ImGui asserts with $tool: $asserts")
        }
        assertSame(t, state.terrain, "the inspector hands its terrain to the viewport tool")

        // Without an asset the section offers to create one; the sections, every tool and the stamp fields drew
        val expected = SECTIONS + TerrainTool.entries.map { toolKey(it) } + listOf(
            "component.TerrainComponent.asset.none", "component.TerrainComponent.asset.create",
            "component.TerrainComponent.preset", "component.TerrainComponent.applyPreset", "component.TerrainComponent.reroll",
            "component.TerrainComponent.brush.radius", "component.TerrainComponent.brush.strength", "component.TerrainComponent.brush.biome",
            "component.TerrainComponent.brush.noiseScale",
            "component.TerrainComponent.showBiomes", "component.TerrainComponent.stamp.row", "component.TerrainComponent.stamp.add",
            "component.TerrainComponent.stamp.remove", "component.TerrainComponent.stamp.radius", "component.TerrainComponent.stamp.width",
            "component.TerrainComponent.stamp.falloff", "component.TerrainComponent.tool.hint.brush", "component.TerrainComponent.tool.hint.stamp",
        )
        val missing = expected.filter { it !in requested }
        assertEquals(emptyList<String>(), missing, "keys the inspector should have drawn")

        // With an asset it names it instead
        t.asset = "0123456789abcdef"
        requested.clear()
        draw(t, frames = 1)
        assertTrue("component.TerrainComponent.asset.linked" in requested)
        assertTrue(asserts.isEmpty(), "$asserts")
    }

    /** REN-51: expanded, the recipe, layers, biomes and climate sections draw every field they have a key for. */
    @Test
    fun TerrainInspector_Expanded_DrawsEverySettingsField() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        val t = terrain()
        draw(t)
        assertTrue(asserts.isEmpty(), "$asserts")

        val source = File("src/main/kotlin/com/pafoid/skate/editor/imgui/components/TerrainSettingsInspector.kt").readText()
        // Hints that only show for a Data source, painted biomes or empty lists
        val conditional = setOf("recipe.dataSource", "recipe.empty", "biomes.empty", "climate.painted", "scatter.id.duplicate").map { "component.TerrainComponent.$it" }
        val keys = com.pafoid.skate.architecture.EditorStringKeysTest.referencedKeys(source).map { it.second }
            .filter { it.startsWith("component.TerrainComponent.") && !it.endsWith(".tooltip") && it !in conditional }
        assertTrue(keys.size > 80, "keys found: ${keys.size}")
        assertEquals(emptyList<String>(), keys.filter { it !in requested }, "settings fields the expanded inspector did not draw")

        // EDT-96: two scatter rules sharing an id are flagged under the id field
        val duplicate = "component.TerrainComponent.scatter.id.duplicate"
        assertTrue(duplicate !in requested, "no duplicate ids in the fixture")
        t.biomes[0] = t.biomes[0].copy(scatter = listOf(com.pafoid.skate.engine.terrain.ScatterRule(id = "same"), com.pafoid.skate.engine.terrain.ScatterRule(id = "same")))
        requested.clear()
        draw(t)
        assertTrue(duplicate in requested, "duplicate id warning drawn")
        assertTrue(asserts.isEmpty(), "$asserts")
    }

    @Test
    fun TerrainInspector_NotesACappedSpacing() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        // 16 km at 0.5 m would exceed the resident sample budget: the spacing is capped
        val t = TerrainComponent(sizeMetres = 16000f, sampleSpacing = 0.5f, streaming = TerrainStreaming.OFF)
        GameObject("Big").addComponent(Transform()).addComponent(t)
        assertTrue(t.spacingCapped())
        draw(t, frames = 1)
        assertTrue("component.TerrainComponent.spacingCapped" in requested)
        assertTrue(asserts.isEmpty(), "$asserts")
    }

    private companion object {
        val SECTIONS = listOf(
            "component.TerrainComponent.recipe", "component.TerrainComponent.layers", "component.TerrainComponent.biomes",
            "component.TerrainComponent.climate", "component.TerrainComponent.asset", "component.TerrainComponent.section.tools",
            "component.TerrainComponent.stamps",
        )
    }

    /** EDT-95: a streamed terrain with unsaved edits shows the memory note and Save; the reroll warning draws. */
    @Test
    fun StreamedTerrainWithPinnedChunks_ShowsTheNote_AndTheRerollWarningDraws() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        every { engine.systemManager } returns com.pafoid.skate.engine.ecs.systems.SystemManager()
        val t = terrain()
        t.runtime.ensureBuilt(t.key(1L).copy(streamed = true), parallel = false)
        t.asset = "0123456789abcdef"
        com.pafoid.skate.editor.terrain.TerrainPins.pin(t.runtime, listOf(0 to 0, 1 to 0))

        draw(t)
        assertTrue("component.TerrainComponent.pinned" in requested, "pinned note")
        assertTrue("component.TerrainComponent.pinned.save" in requested, "save button")
        assertTrue(asserts.isEmpty(), "$asserts")

        requested.clear()
        TerrainRerollModal.of(engine).ask(t)
        draw(t)
        assertTrue("dialog.terrain_reroll.message" in requested, "the warning")
        assertTrue("dialog.terrain_reroll.discard" in requested && "dialog.terrain_reroll.keep" in requested)
        assertTrue(asserts.isEmpty(), "$asserts")
    }
}

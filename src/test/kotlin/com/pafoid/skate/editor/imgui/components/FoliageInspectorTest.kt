package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.vegetation.FoliageType
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.ScatterRule
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-158 (REN-38 task 10b): the Foliage inspector's layers list (add up to 8, move, remove, the `.skfoliage` picker)
 * and the terrain scatter rule's Foliage Type row. Every edit is one undoable edit. Headless ImGui frames.
 */
class FoliageInspectorTest {
    @TempDir
    lateinit var dir: File

    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    private lateinit var engine: Engine
    private val tracker = InspectorEditTracker { 0L }

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1600f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        ImGuiStyleManager.sync("dark")
        FoliageLayersEdits.expandAll = true
        engine = mockk(relaxed = true) {
            every { stringManager } returns strings
            every { assetsManager.paths.projectRoot } returns dir
        }
    }

    @AfterEach
    fun teardown() {
        FoliageTypePicker.probe = null
        TerrainSettingsInspector.expandAll = false
        FoliageLayersEdits.expandAll = false
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun foliage() = FoliageComponent().also { GameObject("Meadow").addComponent(Transform()).addComponent(it) }

    /** Frames of [body] in a [width]-pixel window, every tree node open; returns the sideways overflow of the last. */
    private fun frames(width: Float = 600f, count: Int = 1, body: () -> Unit): Float {
        var scroll = 0f
        repeat(count) {
            ImGui.newFrame()
            ImGui.setNextWindowPos(0f, 0f)
            ImGui.setNextWindowSize(width, 1500f)
            ImGui.begin("Inspector")
            body()
            scroll = ImGui.getScrollMaxX()
            ImGui.end()
            ImGui.render()
        }
        return scroll
    }


    @Test
    fun Edits_AddUpToEight_MoveAndRemove() {
        val layers = mutableListOf(FoliageLayer())
        repeat(10) { FoliageLayersEdits.add(layers) }
        assertEquals(FoliageComponent.MAX_LAYERS, layers.size)
        assertFalse(FoliageLayersEdits.canAdd(layers))

        layers[0].foliageType = "a.skfoliage"
        FoliageLayersEdits.move(layers, 0, -1)
        assertEquals("a.skfoliage", layers[0].foliageType, "nothing above the first")
        FoliageLayersEdits.move(layers, 0, 1)
        assertEquals("a.skfoliage", layers[1].foliageType)
        FoliageLayersEdits.remove(layers, 1)
        assertTrue(layers.none { it.foliageType == "a.skfoliage" })
        assertTrue(FoliageLayersEdits.canAdd(layers))
    }

    @Test
    fun Picker_OffersTheBuiltInGrassAndTheProjectsFoliageFiles() {
        File(dir, "Assets/Vegetation").mkdirs()
        File(dir, "Assets/Vegetation/pine.skfoliage").writeText("{}")
        File(dir, "Assets/Models/bush.SKFOLIAGE").apply { parentFile.mkdirs(); writeText("{}") }
        File(dir, "Assets/Models/bush.glb").writeText("")
        assertEquals(
            listOf(FoliageType.DEFAULT_GRASS_ID, "Assets/Models/bush.SKFOLIAGE", "Assets/Vegetation/pine.skfoliage"),
            FoliageTypePicker.candidates(dir),
        )
        assertEquals(listOf(FoliageType.DEFAULT_GRASS_ID), FoliageTypePicker.candidates(null))
        assertTrue(FoliageTypePicker.accepts("Assets/Vegetation/pine.skfoliage"))
        assertFalse(FoliageTypePicker.accepts("Assets/Models/bush.glb"), "a drop of another file is refused")
        assertEquals("Grass (built-in)", FoliageTypePicker.displayName(engine, "", blankIsGrass = true))
        assertEquals("pine", FoliageTypePicker.displayName(engine, "Assets/Vegetation/pine.skfoliage", blankIsGrass = true))
    }

    @Test
    fun LayersList_PickingAType_AndAddingALayer_AreUndoable() {
        val patch = foliage()
        val picked = mutableListOf<String>()
        FoliageTypePicker.probe = { id, value, set ->
            picked += "$id=$value"
            set("Assets/Vegetation/pine.skfoliage")
        }
        tracker.track(patch) {
            frames { patch.imgui(engine) }
            FoliageLayersEdits.add(patch.layers)
        }
        assertEquals(listOf("layer=${FoliageType.DEFAULT_GRASS_ID}"), picked, "the open layer draws its type picker")
        assertEquals(listOf("Assets/Vegetation/pine.skfoliage", FoliageType.DEFAULT_GRASS_ID), patch.layers.map { it.foliageType })

        val edit = tracker.settle(anyItemActive = false).single()
        val command = EditComponentFieldsCommand(patch, edit.changes)
        command.undo()
        assertEquals(listOf(FoliageLayer()), patch.layers)
        command.execute()
        assertEquals(2, patch.layers.size)
        assertEquals("Assets/Vegetation/pine.skfoliage", patch.layers[0].foliageType)
    }

    @Test
    fun ScatterRule_HasAFoliageTypeRow_AndAPickIsUndoable() {
        val terrain = TerrainComponent()
        terrain.biomes.clear()
        terrain.biomes += Biome(name = "Forest", scatter = listOf(ScatterRule(id = "trees", model = "Assets/Models/tree.glb")))
        val inspector = TerrainSettingsInspector(engine)
        val ids = mutableListOf<String>()
        FoliageTypePicker.probe = { id, value, set ->
            ids += "$id=$value"
            set("Assets/Vegetation/pine.skfoliage")
        }
        TerrainSettingsInspector.expandAll = true
        tracker.track(terrain) {
            frames {
                ImGui.setNextItemOpen(true) // the Biomes header
                inspector.biomesSection(terrain)
            }
        }
        assertEquals(listOf("terrain.scatter.foliageType="), ids, "one None picker for the rule")
        assertEquals("Assets/Vegetation/pine.skfoliage", terrain.biomes.single().scatter.single().foliageType)

        EditComponentFieldsCommand(terrain, tracker.settle(anyItemActive = false).single().changes).undo()
        assertEquals("", terrain.biomes.single().scatter.single().foliageType)
    }

    @Test
    fun FoliageInspector_FitsANarrowDock_InEnglishAndFrench() {
        val patch = foliage()
        patch.layers += FoliageLayer(foliageType = "Assets/Vegetation/a_very_long_folder/missing_pine_with_a_long_name.skfoliage")
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            val overflow = frames(width = 260f, count = 3) { patch.imgui(engine) }
            assertEquals(0f, overflow, "$locale: nothing past the right edge")
        }
        strings.setLocale("en")
    }

    @Test
    fun NewStrings_ExistInEnglishAndFrench() {
        val keys = listOf(
            "component.FoliageComponent.layers.empty", "component.FoliageComponent.layers.add", "component.FoliageComponent.layers.add.tooltip",
            "component.FoliageComponent.layers.full.tooltip", "component.FoliageLayer.foliageType.grass", "component.FoliageLayer.foliageType.empty",
            "component.TerrainComponent.scatter.foliageType", "component.TerrainComponent.scatter.foliageType.tooltip",
        )
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
        }
        strings.setLocale("en")
    }
}

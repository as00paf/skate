package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.AddComponentCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.render.DrawDistance
import com.pafoid.skate.editor.commands.render.RaiseFarPlaneCommand
import com.pafoid.skate.editor.events.OceanAction
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.OceanActionHandler
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterPreset
import com.pafoid.skate.engine.environment.OceanMask
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-163 (REN-29 task 21): the Ocean inspector's wave editor, material picker and shore mask preview, each edit one
 * undo step through the inspector tracker; and the 4 km draw distance an ocean or a streamed terrain sets when added,
 * undone with the add. Headless ImGui frames with the real strings.
 */
class OceanInspectorTest {
    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    private val scene = Scene("Island")
    private val sceneCamera = CameraComponent(isDefault = true)
    private val published = mutableListOf<Any>()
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
        scene.addChild(GameObject("Main Camera").addComponent(Transform()).addComponent(sceneCamera))
        engine = mockk(relaxed = true) {
            every { stringManager } returns strings
            every { sceneManager.currentScene } returns scene
            every { eventSystem.publish(any()) } answers { published += firstArg<Any>() }
        }
    }

    @AfterEach
    fun teardown() {
        OceanWaveEdits.probe = null
        oceanMaterialProbe = null
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun ocean() = OceanComponent().also { GameObject("Sea").addComponent(Transform()).addComponent(it) }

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

    /** A 33 x 33 mask (8 m cells): an island of land in the middle, open sea around it, a basin below sea level inside. */
    private fun islandMask(): OceanMask = OceanMask.build(-128f, -128f, 8f, 33, 0f) { i, j ->
        val d = maxOf(kotlin.math.abs(i - 16), kotlin.math.abs(j - 16))
        when {
            d == 0 -> -3f // an inland basin: below sea level, cut off by the island
            d <= 6 -> 5f
            else -> -(d - 6).toFloat() // deeper away from the shore
        }
    }

    // ── Waves ──────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun Waves_EditAddAndRemove_AreOneUndoStep() {
        val ocean = ocean()
        val swell = WaterPreset.OCEAN_SWELL.waves().map { it.copy() }
        assertEquals(swell, ocean.waves)
        val drawn = mutableListOf<Int>()
        OceanWaveEdits.probe = { i, wave ->
            drawn += i
            if (i == 0) wave.amplitude = 1.5f
        }
        tracker.track(ocean) {
            frames { ocean.imgui(engine) }
            OceanWaveEdits.remove(ocean.waves, ocean.waves.lastIndex)
            OceanWaveEdits.add(ocean.waves)
        }
        assertEquals(swell.indices.toList(), drawn, "every wave has its rows")
        assertEquals(1.5f, ocean.waves[0].amplitude)
        assertEquals(OceanWaveEdits.newWave(), ocean.waves.last())

        val command = EditComponentFieldsCommand(ocean, tracker.settle(anyItemActive = false).single().changes)
        command.undo()
        assertEquals(swell, ocean.waves, "undo restores the swell")
        command.execute()
        assertEquals(1.5f, ocean.waves[0].amplitude)
        assertEquals(OceanWaveEdits.newWave(), ocean.waves.last())
    }

    @Test
    fun Waves_StopAtFour() {
        val waves = mutableListOf<com.pafoid.skate.engine.environment.GerstnerWave>()
        repeat(6) { OceanWaveEdits.add(waves) }
        assertEquals(4, waves.size)
        assertFalse(OceanWaveEdits.canAdd(waves))
        OceanWaveEdits.remove(waves, 9)
        assertEquals(4, waves.size, "an index out of range removes nothing")
    }

    // ── Material ───────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun Material_PickIsUndoable_AndOnlySkmatFilesAreTaken() {
        val ocean = ocean()
        assertEquals(WaterMaterials.OCEAN, ocean.material)
        val seen = mutableListOf<String>()
        oceanMaterialProbe = { current -> seen += current; WaterMaterials.POOL }
        tracker.track(ocean) { frames { ocean.imgui(engine) } }
        assertEquals(listOf(WaterMaterials.OCEAN), seen)
        assertEquals(WaterMaterials.POOL, ocean.material)

        val command = EditComponentFieldsCommand(ocean, tracker.settle(anyItemActive = false).single().changes)
        command.undo()
        assertEquals(WaterMaterials.OCEAN, ocean.material)

        assertFalse(ocean.pickMaterial("Assets/Textures/sea.png"), "a dropped texture is refused")
        assertFalse(ocean.pickMaterial(WaterMaterials.OCEAN), "the same material changes nothing")
        assertTrue(ocean.pickMaterial("Assets/Materials/my_sea.SKMAT"))
        assertEquals("Assets/Materials/my_sea.SKMAT", ocean.material)
    }

    // ── Mask preview ───────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun MaskPreview_ShowsSeaByDepth_LandAndTheInlandBasin() {
        val mask = islandMask()
        val cells = OceanMaskPreview.cells(mask)
        val n = 33
        assertEquals(n * n, cells.size, "a 33-cell mask is shown cell for cell")
        assertEquals(OceanMaskPreview.LAND, cells[16 * n + 16], "the basin inside the island is not sea")
        assertEquals(OceanMaskPreview.LAND, cells[16 * n + 20], "the island")
        assertEquals(1f, cells[0], "the deepest sea, in the corner")
        assertTrue(cells[16 * n + 23] in 0f..0.2f, "shallow sea next to the shore: ${cells[16 * n + 23]}")
        val land = cells.count { it == OceanMaskPreview.LAND }
        assertEquals(13 * 13, land)
        assertEquals(1f - land / (n * n).toFloat(), OceanMaskPreview.seaFraction(mask), 1e-6f)

        val big = OceanMask.build(0f, 0f, 8f, 257, 0f) { _, _ -> -10f }
        assertEquals(OceanMaskPreview.MAX_CELLS * OceanMaskPreview.MAX_CELLS, OceanMaskPreview.cells(big).size, "large masks are sampled down")
    }

    @Test
    fun MaskPreview_SaysWhyThereIsNone() {
        val ocean = ocean()
        assertEquals(OceanMaskPreview.State.NO_TERRAIN, OceanMaskPreview.state(ocean, scene))
        assertEquals(OceanMaskPreview.State.NO_TERRAIN, OceanMaskPreview.state(ocean, null))
        ocean.runtime.useMask(islandMask())
        assertEquals(OceanMaskPreview.State.READY, OceanMaskPreview.state(ocean, scene))
        ocean.shoreMask = ShoreMask.NONE
        assertEquals(OceanMaskPreview.State.OFF, OceanMaskPreview.state(ocean, scene))
    }

    @Test
    fun Inspector_FitsANarrowDock_InEnglishAndFrench_WithTheMaskAndTheWarning() {
        val ocean = ocean()
        ocean.runtime.useMask(islandMask())
        ocean.material = "Assets/Materials/a_very_long_folder_name/an_ocean_material_with_a_long_name.skmat"
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            val overflow = frames(width = 260f, count = 3) { ocean.imgui(engine) }
            assertEquals(0f, overflow, "$locale: nothing past the right edge")
        }
        strings.setLocale("en")
    }

    // ── Draw distance ──────────────────────────────────────────────────────────────────────────────────────────

    private fun addWithFollowUp(target: GameObject, viewport: CameraComponent, create: () -> com.pafoid.skate.engine.ecs.components.Component) =
        AddComponentCommand(target, create, mockk(relaxed = true)) { added ->
            DrawDistance.afterAdding(added, listOf(DrawDistance.sceneCamera(scene), viewport))
        }

    @Test
    fun AddingAnOcean_RaisesTheFarPlaneTo4km_AndUndoRestoresIt() {
        val viewport = CameraComponent()
        val sea = GameObject("Sea").addComponent(Transform())
        scene.addChild(sea)
        val add = addWithFollowUp(sea, viewport) { OceanComponent() }
        add.execute()
        assertTrue(sea.components.any { it is OceanComponent })
        assertEquals(4000f, sceneCamera.farPlane)
        assertEquals(4000f, viewport.farPlane, "the editor view too")

        add.undo()
        assertFalse(sea.components.any { it is OceanComponent })
        assertEquals(1000f, sceneCamera.farPlane)
        assertEquals(1000f, viewport.farPlane)

        add.execute()
        assertEquals(4000f, sceneCamera.farPlane, "redo raises it again")
    }

    @Test
    fun AStreamedTerrain_RaisesIt_OtherComponentsAndFarCamerasDoNot() {
        val viewport = CameraComponent()
        val ground = GameObject("Ground").addComponent(Transform())
        scene.addChild(ground)
        addWithFollowUp(ground, viewport) { WaterComponent() }.execute()
        addWithFollowUp(ground, viewport) { TerrainComponent(streaming = TerrainStreaming.OFF) }.execute()
        assertEquals(1000f, sceneCamera.farPlane, "water and a terrain that does not stream leave it")

        sceneCamera.farPlane = 6000f
        val add = addWithFollowUp(ground, viewport) { TerrainComponent(streaming = TerrainStreaming.ON) }
        add.execute()
        assertEquals(6000f, sceneCamera.farPlane, "a camera already past 4 km keeps its value")
        assertEquals(4000f, viewport.farPlane)
        assertEquals(listOf(viewport), (add.followUpCommand as RaiseFarPlaneCommand).cameras)
        add.undo()
        assertEquals(1000f, viewport.farPlane)
        assertNull(DrawDistance.raise(listOf(sceneCamera, null)), "nothing to raise, no command")
        assertEquals(sceneCamera, DrawDistance.sceneCamera(scene))
        assertNull(DrawDistance.sceneCamera(Scene("Empty")))
    }

    @Test
    fun SetFourKm_IsOneUndoStep_ThroughTheHandler() {
        val events = EventSystem(mockk(relaxed = true))
        val undo = UndoRedoManager(events, mockk(relaxed = true))
        val sceneManager = mockk<SceneManager> { every { currentScene } returns scene }
        val viewport = CameraComponent(farPlane = 500f)
        OceanActionHandler(events, undo, sceneManager) { viewport }

        events.publish(OceanAction.RaiseDrawDistance)
        assertEquals(4000f, sceneCamera.farPlane)
        assertEquals(4000f, viewport.farPlane)
        assertEquals(1, undo.getUndoCount())
        assertTrue(scene.isDirty)

        events.publish(OceanAction.RaiseDrawDistance)
        assertEquals(1, undo.getUndoCount(), "already 4 km: nothing recorded")
        undo.undo()
        assertEquals(1000f, sceneCamera.farPlane)
        assertEquals(500f, viewport.farPlane)
    }

    @Test
    fun TheNote_DrawsInEveryCase_AndPublishesNothingWithoutAClick() {
        for (far in listOf(500f, 4000f)) {
            sceneCamera.farPlane = far
            frames { drawDistanceNote(engine, scene) }
        }
        frames { drawDistanceNote(engine, Scene("No camera")) }
        frames { TerrainComponent(streaming = TerrainStreaming.ON).imgui(engine) }
        assertTrue(published.isEmpty(), "nothing is published without a click: $published")
    }

    @Test
    fun NewStrings_ExistInEnglishAndFrench() {
        val k = "component.OceanComponent"
        val keys = listOf("section.sea", "section.flow", "section.buoyancy", "maskPreview", "maskPreview.tooltip", "maskPreview.off",
            "maskPreview.noTerrain", "maskPreview.building", "maskPreview.caption", "drawDistance.ok", "drawDistance.low",
            "drawDistance.noCamera", "drawDistance.raise", "drawDistance.raise.tooltip").map { "$k.$it" } + "command.RaiseFarPlaneCommand"
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
        }
        strings.setLocale("en")
        assertEquals("1024 m square, 40% sea.", strings.getString("$k.maskPreview.caption", 1024, 40))
    }
}

package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.editor.terrain.TerrainToolState
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.samples.FeatureShowcase
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * REN-51: the Feature Showcase's `[Terrain] Hills`, where the human tests the terrain inspector, draws every recipe,
 * layer, biome, scatter-rule and climate field through the real inspector entry point, and drawing alone records no
 * edit (a spurious write would add an undo step every frame).
 */
class TerrainInspectorShowcaseTest {
    private val asserts = mutableListOf<String>()
    private val requested = mutableSetOf<String>()

    private val strings = mockk<StringManager>(relaxed = true) {
        every { getString(any()) } answers { firstArg<String>().also { requested += it } }
        every { getString(any(), *anyVararg()) } answers { firstArg<String>().also { requested += it } }
        every { hasString(any()) } returns true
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
        InspectorEditTracker.shared.settle(anyItemActive = false)
    }

    private fun showcaseTerrain(): TerrainComponent {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
            every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
            every { it.getTexture(any()) } returns Texture()
        }
        val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets })
            .apply { projectAssetsDir = "P\\Assets\\" }
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
        val hills = scene.getAllChildren().first { it.name == FeatureShowcase.TERRAIN }
        return checkNotNull(hills.getComponent<TerrainComponent>()) { "the showcase hills have no TerrainComponent" }
    }

    private fun draw(component: Component) {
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
        TerrainSettingsInspector.expandAll = true
        try {
            repeat(3) {
                ImGui.newFrame()
                ImGui.setNextWindowSize(460f, 960f)
                ImGui.begin("Properties##terrain_showcase")
                for (key in SECTIONS) ImGui.getStateStorage().setInt(ImGui.getID(strings.label(key)), 1)
                component.imgui(engine)
                ImGui.end()
                ImGui.render()
            }
        } finally {
            ImGui.destroyContext()
        }
    }

    @Test
    fun ShowcaseHills_InspectorDrawsEveryTerrainField_AndRecordsNoEditWhenUntouched() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings
        val terrain = showcaseTerrain()
        val before = Triple(terrain.recipe, terrain.biomes.toList(), terrain.climate)
        InspectorEditTracker.shared.settle(anyItemActive = false) // edits other tests left in the shared tracker

        draw(terrain)

        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        val expected = SECTIONS + listOf(
            "biomeSource", "step.strength", "step.amplitude", "noise.frequency", "noise.octaves", "step.shape", "step.min",
            "layer.material", "layer.tilingMetres", "layer.triplanar", "biome.name", "biome.debugColor", "rule.layer", "rule.maxSlope",
            "scatter.id", "scatter.model", "scatter.material", "scatter.prefab", "scatter.densityPer100m2", "scatter.respawnAfterSeconds",
            "climate.temperature", "climate.lapseRate", "climate.gridSize", "climate.grid", "climate.borderSharpness",
            "stamp.add",
        ).map { "component.TerrainComponent.$it" }
        assertEquals(emptyList<String>(), expected.filter { it !in requested }, "terrain fields the showcase inspector did not draw")
        val edits = InspectorEditTracker.shared.settle(anyItemActive = false).filter { it.component === terrain }
        assertEquals(emptyList<InspectorEditTracker.Edit>(), edits, "drawing alone must not edit")
        assertEquals(before, Triple(terrain.recipe, terrain.biomes.toList(), terrain.climate))
    }

    private companion object {
        val SECTIONS = listOf("recipe", "layers", "biomes", "climate", "asset", "stamps").map { "component.TerrainComponent.$it" } +
            "component.TerrainComponent.section.tools"
    }
}

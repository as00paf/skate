package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.templates.prefabsOver
import com.pafoid.skate.templates.blankAssets
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.editor.terrain.TerrainToolState
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.showcase.FeatureShowcase
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class TerrainInspectorShowcaseTest {
    private val asserts = mutableListOf<String>()
    private val requested = mutableSetOf<String>()

    private val strings = keyStrings(requested)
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
        val assets = blankAssets()
        val prefabs = prefabsOver(assets)
            .apply { projectAssetsDir = "P\\Assets\\" }
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
        val hills = scene.getAllChildren().first { it.name == FeatureShowcase.TERRAIN }
        return checkNotNull(hills.getComponent<TerrainComponent>()) { "the showcase hills have no TerrainComponent" }
    }

    private fun draw(component: Component) {
        ImGuiTestHarness.open(themes = false, theme = "dark", asserts = asserts)
        TerrainSettingsInspector.expandAll = true
        try {
            repeat(3) {
                ImGuiTestHarness.windowFrame("Properties##terrain_showcase", width = 460f, height = 960f) {
                    for (key in SECTIONS) ImGui.getStateStorage().setInt(ImGui.getID(strings.label(key)), 1)
                    component.imgui(engine)
                }
            }
        } finally {
            ImGuiTestHarness.close()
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

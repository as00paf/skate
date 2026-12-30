package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.drawnRows
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CloudLayerInspectorTest {

    @AfterEach
    fun cleanup() {
        MImGui.strings = null
    }

    @Test
    fun Inspector_DrawsEverySectionAndTheTier_WithoutImGuiErrors() {
        val requested = mutableSetOf<String>()
        val strings = keyStrings(requested)
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns EventSystem()
            every { renderer.renderResources.renderPasses.cloudMarch.available } returns true
        }
        val asserts = mutableListOf<String>()
        MImGui.strings = strings
        val rows = drawnRows {
            ImGuiTestHarness.use(1200f, 1600f, themes = false, theme = "dark", asserts = asserts) {
                repeat(2) { ImGuiTestHarness.windowFrame("Inspector##clouds") { CloudLayerComponent().imgui(engine) } }
            }
        }

        assertEquals(emptyList<String>(), asserts)
        val sections = CloudSection.entries.map { "component.CloudLayerComponent.section.${it.key}" }
        assertEquals(emptyList<String>(), sections.filterNot { it in requested }, "sections not drawn")
        val fields = CloudSection.entries.flatMap { it.fields } + "activeTier"
        val expected = fields.map { "component.CloudLayerComponent.$it" }
        assertEquals(emptyList<String>(), expected.filterNot { it in rows }, "rows not drawn")
    }

    @Test
    fun EverySavedField_IsInExactlyOneSection() {
        val saved = FieldKind.savedFields(CloudLayerComponent::class.java)
            .filterNot { FieldKind.isHidden(CloudLayerComponent::class.java, it) }.map { it.name }
        assertEquals(saved.sorted(), CloudSection.entries.flatMap { it.fields }.sorted())
    }

    @Test
    fun ActiveTier_FollowsGraphicsQualityAndDevice() {
        val auto = CloudLayerComponent()
        fun shown(clouds: CloudLayerComponent, graphics: PostProcessQuality, volumetric: Boolean = true) =
            clouds.activeTierKey(graphics, volumetric).substringAfter("activeTier.")

        assertEquals("flat", shown(auto, PostProcessQuality.LOW))
        assertEquals("volumetric_quarter", shown(auto, PostProcessQuality.MEDIUM))
        assertEquals("volumetric_half", shown(auto, PostProcessQuality.HIGH))
        assertEquals("flat", shown(auto, PostProcessQuality.HIGH, volumetric = false))
        assertEquals("off", shown(CloudLayerComponent(quality = CloudQuality.OFF), PostProcessQuality.HIGH))
        assertEquals("off", shown(CloudLayerComponent().apply { enabled = false }, PostProcessQuality.HIGH))
    }
}

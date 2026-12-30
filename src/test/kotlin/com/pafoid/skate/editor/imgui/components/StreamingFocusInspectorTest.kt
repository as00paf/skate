package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.drawnRows
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.settings.AppearanceSettings
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.blankAssets
import com.pafoid.skate.templates.prefabsOver
import com.pafoid.skate.templates.showcase.FeatureShowcase
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class StreamingFocusInspectorTest {
    private val fields = listOf("physics", "radiusScale", "priority")
    private val asserts = mutableListOf<String>()
    private val strings = keyStrings(mutableSetOf())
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
    }

    private fun showcaseFocus(): StreamingFocus {
        val assets = blankAssets()
        val prefabs = prefabsOver(assets)
            .apply { projectAssetsDir = "P\\Assets\\" }
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
        val ball = scene.getAllChildren().first { it.name == FeatureShowcase.TERRAIN_BALL }
        return checkNotNull(ball.getComponent<StreamingFocus>()) { "the showcase ball has no StreamingFocus" }
    }

    private fun draw(focus: StreamingFocus): List<String> = drawnRows {
        ImGuiTestHarness.use(themes = false, theme = "dark", asserts = asserts) {
            repeat(2) {
                ImGuiTestHarness.windowFrame("Properties##streaming_focus") {
                    focus.imgui(engine)
                }
            }
        }
    }

    @Test
    fun StreamingFocus_ShowcaseBallInspectorDrawsEveryFieldWithItsLabel() {
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        MImGui.strings = strings

        val rows = draw(showcaseFocus())

        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        val expected = fields.map { "component.StreamingFocus.$it" }
        assertEquals(emptyList<String>(), expected.filter { it !in rows }, "rows not drawn")
    }

    @Test
    fun StreamingFocus_RangesMatchWhatStreamingUses() {
        val radius = FieldRange.of(StreamingFocus::class.java.getDeclaredField("radiusScale"))
        assertEquals(0.1f, radius.clamp(0f))
        assertEquals(10f, radius.clamp(50f))
        val priority = FieldRange.of(StreamingFocus::class.java.getDeclaredField("priority"))
        assertTrue(priority.bounded)
        assertEquals(-10, priority.clamp(-99))
        assertEquals(10, priority.clamp(99))
        assertEquals(FieldKind.BoolField, FieldKind.of(StreamingFocus::class.java.getDeclaredField("physics").type))
    }
}

package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.components.imgui
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import imgui.ImGui
import imgui.flag.ImGuiWindowFlags
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import kotlin.math.abs

/** A vector's X, Y and Z sit on one row in the Properties dock of the default layout (1920 px wide). */
class VectorRowLayoutTest {

    private val fields = ArrayList<InspectorLayout.Field>()

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(1600f, 1200f)

    @BeforeEach
    fun setup() {
        InspectorLayout.probe = { fields += it }
        ImGuiStyleManager.uiScale = { 1f }
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.sync("dark")
    }

    @AfterEach
    fun teardown() {
        InspectorLayout.probe = null
        MImGui.strings = null
    }

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        addStrings(Assets.Strings.GAME_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    /** The Properties dock of the default layout in a 1920 px wide editor (~330 px). */
    private fun defaultDock(): Float =
        (1920f - 2f * ToolWindowBarView.width()) * (1f - DefaultDockLayout.LEFT_RATIO) * DefaultDockLayout.RIGHT_RATIO

    /** The widest Transform label plus its spacing, measured in the last frame. */
    private var labelNeed = 0f

    private fun draw(component: Component, strings: StringManager, width: Float) {
        MImGui.strings = strings
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.stringManager } returns strings
            every { it.eventSystem } returns EventSystem()
        }
        GameObject("probe").addComponent(component)
        repeat(3) {
            fields.clear()
            ImGuiTestHarness.frame {
                ImGui.setNextWindowPos(0f, 0f)
                ImGui.setNextWindowSize(width, 1180f)
                ImGui.begin("Properties###vector_rows", ImGuiWindowFlags.NoSavedSettings)
                component.imgui(engine)
                labelNeed = listOf("translation", "rotation", "scale").maxOf {
                    ImGui.calcTextSize(strings.getString("component.Transform.$it")).x
                } + ImGui.getStyle().itemSpacingX
                ImGui.end()
            }
        }
    }

    /** The axis fields grouped by vector, in drawing order (X starts a vector). */
    private fun vectors(): List<List<InspectorLayout.Field>> {
        val out = ArrayList<MutableList<InspectorLayout.Field>>()
        for (f in fields.filter { it.id.startsWith("axis_") }) {
            if (f.id == "axis_X") out += mutableListOf(f) else out.last() += f
        }
        return out
    }

    @Test
    fun Transform_EachVectorOnOneRow_AtTheDefaultWidth_EnAndFr() {
        assertTrue(defaultDock() in 300f..360f, "the default Properties dock is about 330 px: ${defaultDock()}")
        // A few pixels either side: the docked window is not exactly the layout's ratio (borders, splitter).
        val widths = listOf(defaultDock() - 6f, defaultDock(), defaultDock() + 6f)
        for (width in widths) for (locale in listOf("en", "fr")) {
            draw(ComponentType.TRANSFORM.instantiate()!!, strings(locale), width)
            val vectors = vectors()
            assertEquals(3, vectors.size, "$locale @$width: translation, rotation, scale")
            for (v in vectors) {
                assertEquals(3, v.size, locale)
                val rowY = v.map { it.minY }
                assertTrue(v.all { abs(it.minY - v[0].minY) < 0.5f }, "$locale @$width: X, Y and Z on one row: $rowY")
                assertTrue(v.zipWithNext().all { (a, b) -> b.minX > a.maxX }, "$locale @$width: left to right")
                assertTrue(v.all { it.maxX <= it.areaMaxX + 0.5f }, "$locale @$width: inside the window")
            }
            val rows = vectors.map { it[0].minY }
            assertEquals(3, rows.distinct().size, "$locale @$width: three rows")
            assertTrue(vectors.map { it[0].minX }.distinct().size == 1, "$locale @$width: the X fields line up")
            val x = vectors[0][0]
            val column = x.minX - x.areaMinX
            assertTrue(column >= labelNeed, "$locale @$width: the labels are whole: column $column < $labelNeed")
        }
    }

    @Test
    fun DirectionalLightDirection_OnOneRow_AtTheDefaultWidth() {
        draw(ComponentType.DIRECTIONAL_LIGHT.instantiate()!!, strings("en"), defaultDock())
        val v = vectors().single()
        assertTrue(v.all { abs(it.minY - v[0].minY) < 0.5f }, "direction on one row: ${v.map { it.minY }}")
    }

    @Test
    fun Narrow_StacksTheLabel_ThenWrapsTheAxes() {
        draw(ComponentType.TRANSFORM.instantiate()!!, strings("en"), 120f)
        val v = vectors()[0]
        assertEquals(3, v.map { it.minY }.distinct().size, "one axis per line in a very narrow dock")
        assertTrue(v.all { it.maxX <= it.areaMaxX + 0.5f })
    }

    @Test
    fun Row_WithAControlWidth_NarrowsTheLabelBeforeStacking() {
        val font = 13f
        val normal = InspectorLayout.row(313f, font)
        assertEquals(313f * InspectorLayout.LABEL_FRACTION, normal.labelWidth, 0.01f)
        val axes = InspectorLayout.row(313f, font, 227f)
        assertFalse(axes.stacked)
        assertEquals(313f - 227f - 1f, axes.labelWidth, 0.01f)
        val wide = InspectorLayout.row(600f, font)
        assertEquals(wide, InspectorLayout.row(600f, font, 227f), "wide: the usual label column")
        assertTrue(InspectorLayout.row(260f, font, 227f).stacked, "no room for a label: stacked")
        assertEquals(3 * (17f + 50f) + 2 * 4f, InspectorLayout.axesWidth(3, 17f, 4f, 50f))
    }
}

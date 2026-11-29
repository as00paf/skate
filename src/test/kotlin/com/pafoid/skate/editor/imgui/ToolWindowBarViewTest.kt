package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.DefaultDockLayout.Zone
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * EDT-84: real ImGui frames (headless, docking on) with the bars drawn around the dock space as `ImGuiLayer` does.
 * The buttons sit in their bars, the dock space and EDT-88's host area are narrower by the bars, and mouse clicks on a
 * button open, focus and close its window.
 */
class ToolWindowBarViewTest {

    private val strings: StringManager = mockk(relaxed = true)

    private class Probe(name: String, private val strings: StringManager) : EditorWindow(name) {
        // Glyphs whose ink sits far from their advance box's centre (EDT-113 §2): "." low, "'" high.
        override val icon: String = ICONS.getValue(name)
        var visible = false
        override fun imgui() {
            visible = beginWindow(strings)
            ImGui.text(name)
            ImGui.end()
        }
    }

    private companion object {
        val ICONS = mapOf(
            "window.hierarchy" to ".", "window.game_viewport" to "V", "window.properties" to "'",
            "window.console" to "W", "window.profiler" to "|",
        )
    }

    private val zones = linkedMapOf(
        "window.hierarchy" to Zone.LEFT,
        "window.game_viewport" to Zone.CENTER,
        "window.properties" to Zone.RIGHT,
        "window.console" to Zone.BOTTOM,
        "window.profiler" to Zone.BOTTOM,
    )
    private val probes = zones.keys.associateWith { Probe(it, strings) }
    private val pendingFocus = mutableListOf<String>()
    private val controller = ToolWindowBarsController(
        windowOf = { probes[it] }, load = { null }, save = {},
        show = { probes[it]?.isOpen?.set(true) }, focus = { pendingFocus += it },
    )
    private val view = ToolWindowBarView(strings, controller) { probes[it] }
    private val dock = HeadlessDock(zones.mapKeys { (name, _) -> probes.getValue(name).title(strings) })
    private lateinit var layout: ToolWindowBarView.Companion.Frame

    @BeforeEach
    fun setup() {
        dock.create()
        probes.values.forEach { it.isOpen.set(it.name != "window.console") }
    }

    @AfterEach
    fun teardown() {
        ToolWindowStates.reset()
        MaximizeSession.reset()
        dock.destroy()
    }

    private fun frame() {
        dock.frame(
            beforeDockSpace = {
                layout = ToolWindowBarView.frame(
                    ImGui.getCursorScreenPosX(), ImGui.getCursorScreenPosY(), ImGui.getContentRegionAvailX(), ImGui.getContentRegionAvailY(),
                    ToolWindowBarView.width(),
                )
                layout.left?.let { view.render(true, it.x, it.y, it.height) }
                layout.right?.let { view.render(false, it.x, it.y, it.height) }
                MaximizeSession.hostArea = layout.dock
                ImGui.setCursorScreenPos(layout.dock.x, layout.dock.y)
            },
            dockSpaceSize = { layout.dock.width to layout.dock.height },
            windows = { probes.values.filter { it.isOpen.get() }.forEach { it.imgui() } },
            afterWindows = {
                pendingFocus.forEach { name -> ImGui.setWindowFocus(probes.getValue(name).title(strings)) }
                pendingFocus.clear()
                ToolWindowStates.endFrame()
            },
        )
    }

    private fun click(window: String) {
        val b = view.drawn.getValue(window)
        val io = ImGui.getIO()
        io.addMousePosEvent(b.x + b.width / 2f, b.y + b.height / 2f)
        frame()
        io.addMouseButtonEvent(0, true)
        frame()
        io.addMouseButtonEvent(0, false)
        frame()
        frame()
    }

    @Test
    fun ButtonsSitInTheirBars_AndTheDockSpaceIsBetweenThem() {
        repeat(3) { frame() }
        val left = layout.left!!
        val right = layout.right!!
        fun inside(a: MaximizeSession.Area, b: MaximizeSession.Area) =
            a.x >= b.x && a.x + a.width <= b.x + b.width && a.y >= b.y && a.y + a.height <= b.y + b.height
        assertTrue(inside(view.drawn.getValue("window.hierarchy"), left), "Hierarchy: left top")
        assertTrue(inside(view.drawn.getValue("window.properties"), right), "Properties: right top")
        assertTrue(inside(view.drawn.getValue("window.console"), right), "Console: right bottom")
        assertTrue(view.drawn.getValue("window.console").y > view.drawn.getValue("window.properties").y + 100f, "bottom section")
        assertFalse("window.game_viewport" in view.drawn, "no viewport button")
        assertEquals(layout.dock, MaximizeSession.hostArea)
        val node = dock.central()
        assertTrue(node.posX >= left.x + left.width - 0.5f, "the dock space starts after the left bar")
    }

    @Test
    fun Clicks_OpenFocusAndClose() {
        repeat(3) { frame() }
        val console = probes.getValue("window.console")
        click("window.console")
        assertTrue(console.isOpen.get(), "opened")
        assertTrue(console.visible, "in front")
        assertEquals(ToolWindowState.FOCUSED, controller.state("window.console"))

        click("window.console")
        assertFalse(console.isOpen.get(), "the focused window closes")

        // Profiler is open behind Console's tab spot: a click brings it to the front instead of closing it.
        val profiler = probes.getValue("window.profiler")
        assertTrue(profiler.isOpen.get())
        click("window.hierarchy") // focus elsewhere first
        click("window.profiler")
        assertTrue(profiler.isOpen.get() && profiler.visible, "brought to the front")
    }

    @Test
    fun EveryButtonHasEqualPaddingOnAllSides_WithSeparatorsBetween() {
        repeat(3) { frame() }
        val pad = ToolWindowBarView.PADDING
        val size = ToolWindowBarView.buttonSize()
        val left = layout.left!!
        val right = layout.right!!
        view.drawn.values.forEach {
            assertEquals(size, it.width, "square button")
            assertEquals(size, it.height, "square button")
        }
        val hierarchy = view.drawn.getValue("window.hierarchy")
        assertEquals(pad, hierarchy.x - left.x, 0.01f, "left side")
        assertEquals(pad, left.x + left.width - (hierarchy.x + size), 0.01f, "right side")
        // Every drawn button sits in its layout slot (other registered windows take slots around the probes).
        val sections = mapOf(
            BarSection.LEFT_TOP to (left to true), BarSection.LEFT_BOTTOM to (left to true),
            BarSection.RIGHT_TOP to (right to false), BarSection.RIGHT_BOTTOM to (right to false),
        )
        sections.forEach { (section, barAndSide) ->
            val (bar, isLeft) = barAndSide
            val top = if (isLeft) BarSection.LEFT_TOP else BarSection.RIGHT_TOP
            val bottom = if (isLeft) BarSection.LEFT_BOTTOM else BarSection.RIGHT_BOTTOM
            val l = ToolWindowBarView.layout(bar.x, bar.y, bar.height, size, controller.bars.windows(top).size, controller.bars.windows(bottom).size, isLeft)
            val slots = if (section == top) l.top else l.bottom
            controller.bars.windows(section).forEachIndexed { i, w ->
                view.drawn[w]?.let { assertEquals(slots[i], it.y, 0.01f, "$w slot") }
            }
        }

        // Console is followed by another button in its section: a separator line midway, padding on both sides.
        val console = view.drawn.getValue("window.console")
        val below = view.drawnSeparators.filter { it[1] == it[3] }.single { kotlin.math.abs(it[1] - (console.y + size + pad)) < 0.01f }
        assertEquals(console.x, below[0], 0.01f)
        assertEquals(console.x + size, below[2], 0.01f)

        // One vertical line per bar on the edge facing the dock space.
        val edges = view.drawnSeparators.filter { it[0] == it[2] }
        assertEquals(2, edges.size)
        assertTrue(edges.any { it[0] > left.x + left.width - 1f && it[0] <= left.x + left.width }, "left bar inner edge")
        assertTrue(edges.any { it[0] >= right.x && it[0] < right.x + 1f }, "right bar inner edge")
    }

    @Test
    fun IconsAreCentredOnTheirInk() {
        repeat(3) { frame() }
        listOf("window.hierarchy", "window.properties", "window.console", "window.profiler").forEach { name ->
            val button = view.drawn.getValue(name)
            val ink = view.drawnIcons.getValue(name)
            assertTrue(ink.width > 0f && ink.height > 0f, "$name has ink")
            // Pixel snapping moves the ink by at most half a pixel.
            assertEquals(button.x + button.width / 2f, ink.x + ink.width / 2f, 0.51f, "$name horizontal")
            assertEquals(button.y + button.height / 2f, ink.y + ink.height / 2f, 0.51f, "$name vertical")
        }
    }

    @Test
    fun Layout_EmptySectionsAndGap() {
        val pad = ToolWindowBarView.PADDING
        val l = ToolWindowBarView.layout(0f, 0f, 400f, 20f, 2, 0, left = true)
        assertEquals(listOf(pad, pad + 20f + 2f * pad), l.top)
        assertTrue(l.bottom.isEmpty())
        assertEquals(2, l.separators.size, "one between the two top buttons, one on the edge")
        val between = l.separators.first()
        assertEquals(pad, between[1] - (l.top[0] + 20f), 0.01f, "button to separator")
        assertEquals(pad, l.top[1] - between[1], 0.01f, "separator to button")

        val b = ToolWindowBarView.layout(0f, 0f, 400f, 20f, 0, 2, left = false)
        assertEquals(pad, 400f - (b.bottom[1] + 20f), 0.01f, "bottom side")
        assertEquals(2f * pad, b.bottom[1] - (b.bottom[0] + 20f), 0.01f)
        assertEquals(0.5f, b.separators.last()[0], 0.01f, "right bar: edge line on its left")
        assertEquals(l.top[1] + 20f + pad, l.gapTop, 0.01f)
        assertEquals(400f - l.gapTop, l.gapHeight, 0.01f)
        val origin = ToolWindowBarView.centeredOrigin(10f, 10f, 20f, floatArrayOf(1f, 9f, 5f, 13f))
        assertEquals(17f, origin[0]) // ink x 18..22 centred in 10..30
        assertEquals(9f, origin[1]) // ink y 18..22
    }
}

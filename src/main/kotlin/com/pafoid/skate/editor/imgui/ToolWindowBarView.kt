package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.KeyCombo
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiStyleVar
import imgui.flag.ImGuiWindowFlags

/**
 * Draws one side bar (EDT-84 §1): the top section's buttons from the top, the bottom section's from the bottom, each
 * an icon-only button with the window's title and shortcut as a tooltip. Buttons can be dragged within and between
 * sections; the gap between the sections is a drop target for the end of the top section and the start of the bottom
 * one. Right-click: Move to, then the window's own tab-menu items.
 */
class ToolWindowBarView(
    private val strings: StringManager,
    private val controller: ToolWindowBarsController,
    private val windowOf: (String) -> EditorWindow?,
) {
    /**
     * The window's state when its button was pressed. Pressing moves ImGui's focus to the bar before the click lands
     * on release, so the click acts on what the user saw (a focused window closes).
     */
    private val pressedState = HashMap<String, ToolWindowState>()

    /** Last drawn button rectangles by window, for tests. */
    val drawn = LinkedHashMap<String, MaximizeSession.Area>()

    /** Last drawn icon ink boxes (the glyph's visible pixels) by window, for tests (EDT-113). */
    val drawnIcons = LinkedHashMap<String, MaximizeSession.Area>()

    /** Last drawn separator lines of both bars as (x1, y1, x2, y2), for tests (EDT-113). */
    val drawnSeparators = ArrayList<FloatArray>()

    fun render(left: Boolean, x: Float, y: Float, height: Float) {
        val width = width()
        if (left) drawnSeparators.clear()
        val (top, bottom) = if (left) BarSection.LEFT_TOP to BarSection.LEFT_BOTTOM else BarSection.RIGHT_TOP to BarSection.RIGHT_BOTTOM
        ImGui.setCursorScreenPos(x, y)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, PADDING, PADDING)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, PADDING, PADDING)
        val id = if (left) "##tool_window_bar_left" else "##tool_window_bar_right"
        if (ImGui.beginChild(id, width, height, false, ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse)) {
            val topWindows = controller.bars.windows(top)
            val bottomWindows = controller.bars.windows(bottom)
            val l = layout(x, y, height, buttonSize(), topWindows.size, bottomWindows.size, left)
            topWindows.forEachIndexed { i, w -> button(w, top, i, l.x, l.top[i], l.size, left) }
            bottomWindows.forEachIndexed { i, w -> button(w, bottom, i, l.x, l.bottom[i], l.size, left) }
            separators(l)
            // The gap: its upper half appends to the top section, its lower half puts a button first in the bottom one.
            if (l.gapHeight >= 2f) {
                dropZone("${id}_gap_top", x, l.gapTop, width, l.gapHeight / 2f, top, topWindows.size)
                dropZone("${id}_gap_bottom", x, l.gapTop + l.gapHeight / 2f, width, l.gapHeight / 2f, bottom, 0)
            }
        }
        ImGui.endChild()
        ImGui.popStyleVar(2)
    }

    private fun button(window: String, section: BarSection, index: Int, x: Float, y: Float, size: Float, left: Boolean) {
        val editorWindow = windowOf(window) ?: return
        val state = controller.state(window)
        val bg = when {
            state == ToolWindowState.FOCUSED -> ImGui.getColorU32(ImGuiCol.ButtonActive)
            state == ToolWindowState.OPEN && ToolWindowStates.inFront(window) -> ImGui.getColorU32(ImGuiCol.Header)
            state == ToolWindowState.OPEN -> ImGui.getColorU32(ImGuiCol.FrameBg)
            else -> 0
        }
        ImGui.setCursorScreenPos(x, y)
        ImGui.pushStyleColor(ImGuiCol.Button, bg)
        val icon = editorWindow.icon ?: strings.getString(window).take(1)
        // No label: ImGui centers a label by its advance box, which puts the merged icon font's glyphs off-center.
        val clicked = ImGui.button("###tool_window_$window", size, size)
        ImGui.popStyleColor()
        val minX = ImGui.getItemRectMinX()
        val minY = ImGui.getItemRectMinY()
        drawn[window] = MaximizeSession.Area(minX, minY, size, size)
        drawIcon(window, icon, minX, minY, size)
        Tooltips.always(tooltip(window))
        if (state == ToolWindowState.FOCUSED) {
            // The focused window's marker on the bar's outer edge.
            val markerX = if (left) ImGui.getItemRectMinX() - PADDING else ImGui.getItemRectMaxX() + PADDING - MARKER
            ImGui.getWindowDrawList().addRectFilled(markerX, ImGui.getItemRectMinY(), markerX + MARKER, ImGui.getItemRectMaxY(), ImGui.getColorU32(ImGuiCol.CheckMark))
        }
        if (ImGui.isItemActivated()) pressedState[window] = state
        if (clicked) controller.toggle(window, pressedState.remove(window) ?: state)

        if (ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload(PAYLOAD, window)
            ImGui.text("$icon ${strings.getString(window)}")
            ImGui.endDragDropSource()
        }
        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<String>(PAYLOAD)?.let { dragged -> if (dragged != window) controller.move(dragged, section, index) }
            ImGui.endDragDropTarget()
        }
        contextMenu(editorWindow)
    }

    /** [icon] with its ink box centered in the button at ([minX], [minY]) (EDT-113 §2). */
    private fun drawIcon(window: String, icon: String, minX: Float, minY: Float, size: Float) {
        if (icon.isEmpty()) return
        val font = ImGui.getFont()
        val scale = ImGui.getFontSize() / font.fontSize
        val ink = if (icon.codePointCount(0, icon.length) == 1) {
            // findGlyph falls back to the font's fallback glyph, which is also what addText draws for a missing one.
            font.findGlyph(icon.codePointAt(0)).let { floatArrayOf(it.x0 * scale, it.y0 * scale, it.x1 * scale, it.y1 * scale) }
        } else {
            ImGui.calcTextSize(icon).let { floatArrayOf(0f, 0f, it.x, it.y) }
        }
        val origin = centeredOrigin(minX, minY, size, ink)
        ImGui.getWindowDrawList().addText(origin[0], origin[1], ImGui.getColorU32(ImGuiCol.Text), icon)
        drawnIcons[window] = MaximizeSession.Area(origin[0] + ink[0], origin[1] + ink[1], ink[2] - ink[0], ink[3] - ink[1])
    }

    /** The lines between neighbouring buttons and along the bar's inner edge (EDT-113 §1). */
    private fun separators(l: Layout) {
        val drawList = ImGui.getWindowDrawList()
        val color = ImGui.getColorU32(ImGuiCol.Separator)
        l.separators.forEach { line ->
            drawList.addLine(line[0], line[1], line[2], line[3], color, SEPARATOR)
            drawnSeparators += line
        }
    }

    private fun dropZone(id: String, x: Float, y: Float, width: Float, height: Float, section: BarSection, index: Int) {
        ImGui.setCursorScreenPos(x, y)
        ImGui.invisibleButton(id, width, height)
        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<String>(PAYLOAD)?.let { controller.move(it, section, index) }
            ImGui.endDragDropTarget()
        }
    }

    /** Move to (the other sections), then the window's tab-menu items (Maximize, Help, Reset position, Close). */
    private fun contextMenu(window: EditorWindow) {
        if (!ImGui.beginPopupContextItem("##tool_window_menu_${window.name}")) return
        val current = controller.bars.sectionOf(window.name)
        if (ImGui.beginMenu(strings.label("lbl.toolbars.move_to"))) {
            BarSection.entries.filter { it != current }.forEach { section ->
                if (strings.tipped(ImGui.menuItem(strings.getString(section.labelKey)), section.labelKey)) {
                    controller.move(window.name, section, Int.MAX_VALUE)
                }
            }
            ImGui.endMenu()
        }
        val items = TabMenuItem.forWindow(window.isDialog, window.canMaximize, MaximizeSession.isMaximized(window.name))
        if (items.isNotEmpty()) ImGui.separator()
        items.forEach { item ->
            if (item == TabMenuItem.CLOSE && !window.isOpen.get()) return@forEach
            if (strings.tipped(ImGui.menuItem("${item.icon} ${strings.getString(item.labelKey)}"), item.labelKey)) {
                WindowHeader.run(item, window)
            }
        }
        ImGui.endPopup()
    }

    /** The window's title, and its shortcut when it has one (`Console (Alt+4)`). */
    fun tooltip(window: String): String {
        val title = strings.getString(window)
        val shortcut = EditorShortcuts.toolWindow(window)?.display()?.takeIf { it != KeyCombo.UNBOUND }
        return if (shortcut == null) title else "$title ($shortcut)"
    }

    companion object {
        const val PAYLOAD = "TOOL_WINDOW_BUTTON"
        /** Space between a button and every neighbour: the bar's edges, the next button's separator (EDT-113 §3). */
        const val PADDING = 6f
        private const val MARKER = 2f
        private const val SEPARATOR = 1f

        /** A square button: the icon with room around it at the current font size (scales with EDT-57's UI scale). */
        fun buttonSize(): Float = kotlin.math.ceil(ImGui.getFontSize() * 1.9f)

        /** The bar's width: one button and its padding on both sides. */
        fun width(): Float = buttonSize() + PADDING * 2f

        /**
         * One bar's geometry (EDT-113): every button has [PADDING] on all four sides, to the bar's edges or to the
         * separator line centred in the `2 * PADDING` space between two buttons. [top] / [bottom] are the buttons' y.
         */
        class Layout(
            val x: Float,
            val size: Float,
            val top: List<Float>,
            val bottom: List<Float>,
            val gapTop: Float,
            val gapHeight: Float,
            val separators: List<FloatArray>,
        )

        fun layout(x: Float, y: Float, height: Float, size: Float, topCount: Int, bottomCount: Int, left: Boolean): Layout {
            val step = size + 2f * PADDING
            val top = List(topCount) { y + PADDING + it * step }
            val bottomStart = y + height - PADDING - size - (bottomCount - 1).coerceAtLeast(0) * step
            val bottom = List(bottomCount) { bottomStart + it * step }
            val buttonX = x + PADDING
            val lines = ArrayList<FloatArray>()
            listOf(top, bottom).forEach { section ->
                section.zipWithNext { a, _ ->
                    val lineY = a + size + PADDING
                    lines += floatArrayOf(buttonX, lineY, buttonX + size, lineY)
                }
            }
            // The edge facing the dock space.
            val edgeX = if (left) x + size + 2f * PADDING - SEPARATOR / 2f else x + SEPARATOR / 2f
            lines += floatArrayOf(edgeX, y, edgeX, y + height)
            val gapTop = if (topCount == 0) y else top.last() + size + PADDING
            val gapBottom = if (bottomCount == 0) y + height else bottomStart - PADDING
            return Layout(buttonX, size, top, bottom, gapTop, (gapBottom - gapTop).coerceAtLeast(0f), lines)
        }

        /** The pen position that centres a glyph's [ink] box (x0, y0, x1, y1 from the pen) in a [size] square, snapped to pixels. */
        fun centeredOrigin(minX: Float, minY: Float, size: Float, ink: FloatArray): FloatArray = floatArrayOf(
            kotlin.math.round(minX + (size - (ink[2] - ink[0])) / 2f - ink[0]),
            kotlin.math.round(minY + (size - (ink[3] - ink[1])) / 2f - ink[1]),
        )

        /** Where the bars and the dock space go in the host's content rect (§1); [barWidth] 0 when the bars are hidden. */
        data class Frame(val left: MaximizeSession.Area?, val dock: MaximizeSession.Area, val right: MaximizeSession.Area?)

        fun frame(x: Float, y: Float, width: Float, height: Float, barWidth: Float): Frame {
            if (barWidth <= 0f) return Frame(null, MaximizeSession.Area(x, y, width, height), null)
            return Frame(
                left = MaximizeSession.Area(x, y, barWidth, height),
                dock = MaximizeSession.Area(x + barWidth, y, (width - 2f * barWidth).coerceAtLeast(1f), height),
                right = MaximizeSession.Area(x + width - barWidth, y, barWidth, height),
            )
        }
    }
}

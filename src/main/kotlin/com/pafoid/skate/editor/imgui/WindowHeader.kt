package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiStyleVar
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags
import imgui.flag.ImGuiWindowFlags
import kotlin.math.ceil
import kotlin.math.floor

enum class TabMenuItem(val labelKey: String, val icon: String) {
    MAXIMIZE("context.window.maximize", Icons.WINDOW_MAXIMIZE),
    MAXIMIZE_OVER_VIEWPORT("context.window.maximize_over_viewport", Icons.WINDOW_MAXIMIZE),
    RESTORE("context.window.restore", Icons.WINDOW_RESTORE),
    HELP("window.menu.help", Icons.QUESTION_CIRCLE),
    RESET_POSITION("window.menu.reset_position", Icons.ARROW_ROTATE),
    CLOSE("window.menu.close", Icons.WINDOW_CLOSE);

    companion object {
        /**
         * Maximize items first (Maximize and Maximize over Game Viewport, or Restore while maximized), then Help, then
         * Close last; Reset position only for windows that dock and are not maximized.
         */
        fun forWindow(isDialog: Boolean, canMaximize: Boolean = false, maximized: Boolean = false): List<TabMenuItem> {
            val maximize = when {
                isDialog || !canMaximize -> emptyList()
                maximized -> listOf(RESTORE)
                else -> listOf(MAXIMIZE, MAXIMIZE_OVER_VIEWPORT)
            }
            val rest = when {
                isDialog -> listOf(HELP, CLOSE)
                maximized -> listOf(HELP, CLOSE)
                else -> listOf(HELP, RESET_POSITION, CLOSE)
            }
            return maximize + rest
        }
    }
}

/** All values are in pixels at the current font scale. */
object HelpButtonLayout {
    const val MIN_ICON_MARGIN_Y = 2f

    /**
     * Smallest gap between the button and the top of the clip rectangle it is drawn into: room for the anti-aliased
     * border and the focus outline, and for the backend truncating a fractional scissor.
     */
    const val MIN_CLIP_CLEARANCE = 2f

    data class Size(val width: Float, val height: Float)

    /**
     * The button: a full frame (not `smallButton`, whose background is one text line high and cut off the top of the
     * taller icon glyph), at least square, and tall enough for the icon glyph at any font scale or theme padding.
     */
    fun size(iconWidth: Float, fontSize: Float, framePaddingX: Float, framePaddingY: Float): Size {
        val iconHeight = fontSize * ICON_FONT_SIZE / BASE_FONT_SIZE
        val height = maxOf(fontSize + framePaddingY * 2f, iconHeight + MIN_ICON_MARGIN_Y * 2f)
        val width = maxOf(height, iconWidth + framePaddingX * 2f)
        return Size(width, height)
    }

    data class Row(val top: Float, val buttonX: Float, val toolsWidth: Float)

    /**
     * Lays out a header row that starts at ([startX], [startY]) in a window whose content ends at [contentMaxX] and
     * whose clip rectangle starts at [clipTop].
     */
    fun row(
        startX: Float, startY: Float, contentMaxX: Float, clipTop: Float, buttonWidth: Float, itemSpacingX: Float,
        scrollY: Float = 0f,
    ): Row {
        val push = (clipTop + MIN_CLIP_CLEARANCE - (startY + scrollY)).coerceAtLeast(0f)
        val top = ceil(startY + push)
        val buttonX = floor(maxOf(startX, contentMaxX - buttonWidth))
        return Row(top, buttonX, (buttonX - itemSpacingX - startX).coerceAtLeast(0f))
    }

    fun groupWidth(buttonWidth: Float, count: Int, itemSpacingX: Float): Float =
        buttonWidth * count + itemSpacingX * (count - 1).coerceAtLeast(0)

    fun nextLineY(rowTop: Float, buttonHeight: Float, toolsNextLineY: Float, itemSpacingY: Float): Float =
        maxOf(toolsNextLineY, rowTop + buttonHeight + itemSpacingY)

    /**
     * Width a toolbar keeps free after a stretched field (a search box) for its trailing buttons of text widths
     * [labelWidths]: each button with its frame padding, preceded by one item spacing.
     */
    fun trailingWidth(labelWidths: List<Float>, framePaddingX: Float, itemSpacingX: Float): Float =
        labelWidths.sumOf { (it + framePaddingX * 2f + itemSpacingX).toDouble() }.toFloat()
}

/**
 * Where Maximize and `?` go in a title bar: right-aligned, left of the close button, the size and vertical place of
 * ImGui's own close button (one font size, centred in the bar).
 */
object TitleBarLayout {
    data class Bar(val x: Float, val y: Float, val width: Float, val height: Float)
    data class Slot(val x: Float, val y: Float)

    /** ImGui's title bar buttons (collapse, close) are one font size square. */
    fun buttonSize(fontSize: Float): Float = fontSize

    fun bar(x: Float, y: Float, width: Float, fontSize: Float, framePaddingY: Float): Bar =
        Bar(x, y, width, fontSize + framePaddingY * 2f)

    /**
     * [count] button slots, left to right, ending left of the close button when [closeButton] (ImGui draws it at the
     * bar's right end minus the horizontal frame padding), [spacing] apart.
     */
    @Suppress("LongParameterList") // one layout call; the geometry has no natural grouping
    fun slots(
        bar: Bar, size: Float, count: Int, closeButton: Boolean, framePaddingX: Float, spacing: Float,
        contentMaxX: Float = Float.MAX_VALUE, height: Float = size,
    ): List<Slot> {
        var right = bar.x + bar.width - framePaddingX
        if (closeButton) right -= size + spacing
        // Never past the content's right edge (a vertical scrollbar narrows it): the window would count the buttons as
        // content wider than itself.
        right = minOf(right, contentMaxX)
        // On whole pixels, like the content-row buttons: a fractional window position must not blur them.
        val y = floor(bar.y + (bar.height - height) / 2f)
        return (0 until count).map { i -> Slot(floor(right - (count - i) * size - (count - 1 - i) * spacing), y) }
    }
}

object WindowHeader {
    private const val TAB_MENU_ID = "##window_tab_menu"
    private const val TABLE_ID = "##window_header"
    private const val BUTTON_ID = "##window_help"
    private const val MAXIMIZE_BUTTON_ID = "##window_maximize"

    /** The window's header. Call right after `beginWindow`. */
    fun render(strings: StringManager, window: EditorWindow, tools: (() -> Unit)? = null) {
        if (!ImGui.isWindowDocked() && window.hasTitleBar) {
            titleBar(strings, window, closeButton = window.hasCloseButton)
            tools?.let { toolsRow(strings, window, it, withButtons = false) }
        } else if (tools != null) {
            toolsRow(strings, window, tools, withButtons = true)
        } else {
            corner(strings, window)
        }
    }

    /**
     * The tools in a one-column table as wide as the space left of the buttons, then (when [withButtons]) Maximize and
     * `?` at the right end of the same line, then a separator.
     */
    private fun toolsRow(strings: StringManager, window: EditorWindow, tools: () -> Unit, withButtons: Boolean) {
        val style = ImGui.getStyle()
        val size = buttonSize()
        val startX = ImGui.getCursorScreenPosX()
        // The Maximize button sits left of the `?`; the row reserves both.
        val buttons = if (!withButtons) 0 else if (window.canMaximize) 2 else 1
        val row = HelpButtonLayout.row(
            startX, ImGui.getCursorScreenPosY(), ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX(),
            ImGui.getWindowDrawList().clipRectMinY, HelpButtonLayout.groupWidth(size.width, buttons, style.itemSpacingX),
            style.itemSpacingX, ImGui.getScrollY(),
        )
        val clearance = HelpButtonLayout.MIN_CLIP_CLEARANCE
        // The table starts `clearance` above the row with as much cell padding, so the tools have the same margin
        // from the cell's clip top. ImGui reads the vertical cell padding when the row begins.
        ImGui.setCursorScreenPos(startX, row.top - clearance)
        ImGui.pushStyleVar(ImGuiStyleVar.CellPadding, 0f, clearance)
        val table = row.toolsWidth > 0f &&
            ImGui.beginTable(TABLE_ID, 1, ImGuiTableFlags.NoSavedSettings or ImGuiTableFlags.NoPadOuterX, row.toolsWidth, 0f)
        if (table) {
            ImGui.tableSetupColumn("##tools", ImGuiTableColumnFlags.WidthStretch)
            ImGui.tableNextRow()
            ImGui.tableSetColumnIndex(0)
            ImGui.popStyleVar()
            tools()
            ImGui.endTable()
        } else {
            // Hidden, collapsed or too narrow: ImGui skips the items anyway; keep the tools' own logic running.
            ImGui.popStyleVar()
            ImGui.setCursorScreenPos(startX, row.top)
            tools()
        }
        val toolsNextLine = ImGui.getCursorScreenPosY()
        if (withButtons) {
            var buttonX = row.buttonX
            if (window.canMaximize) {
                ImGui.setCursorScreenPos(buttonX, row.top)
                maximizeButton(strings, window, size.width, size.height)
                buttonX += size.width + style.itemSpacingX
            }
            ImGui.setCursorScreenPos(buttonX, row.top)
            button(strings, window, size.width, size.height)
        }
        val buttonsHeight = if (withButtons) size.height else 0f
        ImGui.setCursorScreenPos(startX, HelpButtonLayout.nextLineY(row.top, buttonsHeight, toolsNextLine, style.itemSpacingY))
        ImGui.separator()
    }

    /**
     * Maximize (when the window can) and `?` in the current window's title bar, right-aligned, left of the close button
     * when there is one.
     */
    fun titleBar(strings: StringManager, window: EditorWindow?, closeButton: Boolean, onHelp: () -> Unit = { window?.openHelp() }): Boolean {
        val style = ImGui.getStyle()
        // The same buttons as a docked window's: a maximized window has a title bar instead of a header row.
        val docked = buttonSize()
        val size = docked.width
        val bar = TitleBarLayout.bar(ImGui.getWindowPosX(), ImGui.getWindowPosY(), ImGui.getWindowWidth(), ImGui.getFontSize().toFloat(), style.framePaddingY)
        val buttonHeight = minOf(docked.height, bar.height - HelpButtonLayout.MIN_CLIP_CLEARANCE * 2f)
        val slots = TitleBarLayout.slots(
            bar, size, count = if (window?.canMaximize == true) 2 else 1, closeButton, style.framePaddingX, style.itemInnerSpacingX,
            contentMaxX = ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX(), height = buttonHeight,
        )
        val saved = floatArrayOf(ImGui.getCursorScreenPosX(), ImGui.getCursorScreenPosY())
        ImGui.pushClipRect(bar.x, bar.y, bar.x + bar.width, bar.y + bar.height, false)
        var helpClicked = false
        slots.forEachIndexed { i, slot ->
            ImGui.setCursorScreenPos(slot.x, slot.y)
            val isHelp = i == slots.lastIndex
            if (isHelp) {
                if (clicked(strings, size, buttonHeight)) { helpClicked = true; onHelp() }
            } else {
                maximizeButton(strings, window!!, size, buttonHeight)
            }
        }
        ImGui.popClipRect()
        ImGui.setCursorScreenPos(saved[0], saved[1])
        return helpClicked
    }

    fun helpButton(strings: StringManager, window: EditorWindow, squareSize: Float? = null) {
        val size = buttonSize()
        button(strings, window, squareSize ?: size.width, squareSize ?: size.height)
    }

    /**
     * A docked window without tools gets its buttons over the top-right corner of its content instead of a row of their
     * own.
     */
    private fun corner(strings: StringManager, window: EditorWindow) {
        val style = ImGui.getStyle()
        val size = buttonSize()
        val startX = ImGui.getCursorScreenPosX()
        val startY = ImGui.getCursorScreenPosY()
        val count = if (window.canMaximize) 2 else 1
        val row = HelpButtonLayout.row(
            startX, startY, ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX(),
            ImGui.getWindowDrawList().clipRectMinY, HelpButtonLayout.groupWidth(size.width, count, style.itemSpacingX),
            style.itemSpacingX, ImGui.getScrollY(),
        )
        window.cornerOverlay = CornerOverlay(strings, ImGui.getFrameCount(), row.buttonX, row.top, size.width, size.height, count)
        // The content starts where the header would have: on the same row as the buttons.
        ImGui.setCursorScreenPos(startX, startY)
    }

    /**
     * Where [corner] puts a window's corner buttons this frame: [count] buttons of [width] x [height] from ([x], [y]),
     * with the [strings] of their tooltips.
     */
    class CornerOverlay(val strings: StringManager, val frame: Int, val x: Float, val y: Float, val width: Float, val height: Float, val count: Int)

    private const val CORNER_CHILD_ID = "##window_corner"

    /**
     * Draws [window]'s corner buttons on top of its content: re-opens the window in ImGui's append mode (`begin` with
     * the same title again in the frame) and submits Maximize and `?` in a small child window at the place [corner]
     * recorded.
     */
    fun drawCornerOverlay(window: EditorWindow) {
        val overlay = window.cornerOverlay ?: return
        window.cornerOverlay = null
        val title = window.lastTitle ?: return
        if (overlay.frame != ImGui.getFrameCount()) return
        ImGui.begin(title)
        val style = ImGui.getStyle()
        val margin = HelpButtonLayout.MIN_CLIP_CLEARANCE
        val groupWidth = HelpButtonLayout.groupWidth(overlay.width, overlay.count, style.itemSpacingX)
        ImGui.setCursorScreenPos(overlay.x - margin, overlay.y - margin)
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0f, 0f)
        val flags = ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse or ImGuiWindowFlags.NoBackground or
            ImGuiWindowFlags.NoSavedSettings
        if (ImGui.beginChild(CORNER_CHILD_ID, groupWidth + margin, overlay.height + margin * 2f, false, flags)) {
            // The window's own background under the buttons: the content they cover does not show through them.
            ImGui.getWindowDrawList().addRectFilled(
                overlay.x, overlay.y, overlay.x + groupWidth, overlay.y + overlay.height,
                ImGui.getColorU32(ImGuiCol.WindowBg), style.frameRounding,
            )
            var x = overlay.x
            if (overlay.count > 1) {
                ImGui.setCursorScreenPos(x, overlay.y)
                maximizeButton(overlay.strings, window, overlay.width, overlay.height)
                x += overlay.width + style.itemSpacingX
            }
            ImGui.setCursorScreenPos(x, overlay.y)
            button(overlay.strings, window, overlay.width, overlay.height)
        }
        ImGui.endChild()
        ImGui.popStyleVar()
        ImGui.end()
    }

    fun buttonSize(): HelpButtonLayout.Size {
        val style = ImGui.getStyle()
        return HelpButtonLayout.size(ImGui.calcTextSize(Icons.QUESTION_CIRCLE).x, ImGui.getTextLineHeight(), style.framePaddingX, style.framePaddingY)
    }

    fun trailingWidth(vararg labels: String): Float {
        val style = ImGui.getStyle()
        return HelpButtonLayout.trailingWidth(labels.map { ImGui.calcTextSize(it).x }, style.framePaddingX, style.itemSpacingX)
    }

    private fun maximizeButton(strings: StringManager, window: EditorWindow, width: Float, height: Float) {
        val maximized = MaximizeSession.isMaximized(window.name)
        val (icon, key) = if (maximized) Icons.WINDOW_RESTORE to "btn.window.restore" else Icons.WINDOW_MAXIMIZE to "btn.window.maximize"
        val pressed = strings.tipped(ImGui.button("$icon$MAXIMIZE_BUTTON_ID", width, height), key, EditorShortcuts.MAXIMIZE_WINDOW)
        lastDrawnMaximize = drawnRect()
        if (pressed) MaximizeSession.request(window.name)
    }

    private fun drawnRect(): DrawnButton {
        val list = ImGui.getWindowDrawList()
        return DrawnButton(
            Rect(ImGui.getItemRectMinX(), ImGui.getItemRectMinY(), ImGui.getItemRectMaxX(), ImGui.getItemRectMaxY()),
            Rect(list.clipRectMinX, list.clipRectMinY, list.clipRectMaxX, list.clipRectMaxY),
        )
    }

    private fun button(strings: StringManager, window: EditorWindow, width: Float, height: Float) {
        if (clicked(strings, width, height)) window.openHelp()
    }

    private fun clicked(strings: StringManager, width: Float, height: Float): Boolean {
        val pressed = strings.tippedWith(ImGui.button("${Icons.QUESTION_CIRCLE}$BUTTON_ID", width, height), "window.header.help.tooltip", EditorShortcuts.HELP)
        // The tooltip adds no item to this window: the last item is still the button.
        lastDrawn = drawnRect()
        return pressed
    }

    data class Rect(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float)

    data class DrawnButton(val button: Rect, val clip: Rect)

    @Volatile
    var lastDrawn: DrawnButton? = null
        private set

    @Volatile
    var lastDrawnMaximize: DrawnButton? = null
        private set

    /** Right-click on the tab or title bar; call right after `begin`. */
    fun tabMenu(strings: StringManager, window: EditorWindow) {
        if (!ImGui.beginPopupContextItem(TAB_MENU_ID)) return
        val items = TabMenuItem.forWindow(window.isDialog, window.canMaximize, MaximizeSession.isMaximized(window.name))
        items.forEach { item ->
            if (item == TabMenuItem.CLOSE || (item == TabMenuItem.HELP && items.first() != TabMenuItem.HELP)) ImGui.separator()
            if (strings.tipped(ImGui.menuItem("${item.icon} ${strings.getString(item.labelKey)}"), item.labelKey)) {
                run(item, window)
            }
        }
        ImGui.endPopup()
    }

    internal fun run(item: TabMenuItem, window: EditorWindow) = when (item) {
        TabMenuItem.MAXIMIZE -> MaximizeSession.request(window.name)
        TabMenuItem.MAXIMIZE_OVER_VIEWPORT -> MaximizeSession.request(window.name, MaximizeMode.OVER_VIEWPORT)
        TabMenuItem.RESTORE -> MaximizeSession.requestRestore()
        TabMenuItem.HELP -> window.openHelp()
        TabMenuItem.RESET_POSITION -> window.resetPositionRequested = true
        TabMenuItem.CLOSE -> window.isOpen.set(false)
    }
}

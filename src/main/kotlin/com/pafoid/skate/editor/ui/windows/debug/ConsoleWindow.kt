package com.pafoid.skate.editor.ui.windows.debug

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.CodeEvent
import com.pafoid.skate.editor.imgui.ContextMenu
import com.pafoid.skate.editor.imgui.CopyKey
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.WindowKeys
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.scripting.ScriptLocation
import com.pafoid.skate.editor.scripting.code.CodeErrorRow
import com.pafoid.skate.editor.ui.actions.ConsoleControls
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiHoveredFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiTabItemFlags
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImBoolean
import imgui.type.ImString
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ConsoleWindow(engine: Engine) : EditorWindow("window.console", true) {

    private val logger = engine.logger
    private val stringManager = engine.stringManager
    private val eventSystem = engine.eventSystem

    private val searchText = ImString(256)
    private val selection = ConsoleSelection<LogEntry>()

    private var shownRows: List<LogEntry> = emptyList()

    private var logLevelFilter: LogLevel? = null

    private val autoScroll = ConsoleAutoScroll()
    private val autoScrollCheckbox = ImBoolean(true)

    override val icon = Icons.LIST

    private var codeRows: List<CodeErrorRow> = emptyList()
    private var selectCodeTab = false

    init {
        eventSystem.subscribe<CodeEvent.StateChanged> { codeRows = CodeErrorRow.of(it.state.errors) }
        EditorViews.console = object : ConsoleControls {
            override fun showCodeErrors() {
                selectCodeTab = true
                bringToFront()
            }
        }
    }
    private var activeSource: String? = ConsoleCounts.ENGINE

    override fun titleBadge(): String = ConsoleCounts.errors(logger.logs).let { if (it > 0) " ($it)" else "" }

    override fun tabTint(): FloatArray? = if (ConsoleCounts.errors(logger.logs) > 0) ERROR_TAB else null

    override val relatedWindows = listOf("window.shell", "window.profiler")

    override fun imgui() {
        if (!beginWindow(stringManager)) {
            ImGui.end()
            return
        }

        header(stringManager) { renderSearchRow() }
        renderFilterRow()

        if (ImGui.beginTabBar("ConsoleTabs")) {
            var shown: String? = null
            if (sourceTab("engine", ConsoleCounts.ENGINE, Icons.GEAR)) {
                shown = ConsoleCounts.ENGINE
                renderLogList(logger.logs.filter { it.source == "engine" }.toList(), "Engine")
                ImGui.endTabItem()
            }
            if (sourceTab("game", ConsoleCounts.GAME, Icons.PLAY)) {
                shown = ConsoleCounts.GAME
                renderLogList(logger.logs.filter { it.source == "game" }.toList(), "Game")
                ImGui.endTabItem()
            }
            if (sourceTab("editor", ConsoleCounts.EDITOR, Icons.USER)) {
                shown = ConsoleCounts.EDITOR
                renderLogList(logger.logs.filter { it.source == "editor" }.toList(), "Editor")
                ImGui.endTabItem()
            }
            val codeFlags = if (selectCodeTab) ImGuiTabItemFlags.SetSelected else ImGuiTabItemFlags.None
            selectCodeTab = false
            val codeLabel = stringManager.getString("tab.console.code", codeRows.size)
            if (codeRows.isNotEmpty()) {
                ImGui.pushStyleColor(ImGuiCol.Text, ERROR_COLOR[0], ERROR_COLOR[1], ERROR_COLOR[2], 1f)
            }
            val codeOpen = ImGui.beginTabItem("${Icons.FILE_CODE} $codeLabel###console_code", codeFlags)
            UiProbe.item("tab.console.code", codeLabel, value = if (codeOpen) "selected" else null)
            if (codeRows.isNotEmpty()) ImGui.popStyleColor()
            if (codeOpen) {
                shown = null
                renderCodeErrors()
                ImGui.endTabItem()
            }
            Tooltips.showIfPresent(stringManager, "tab.console.code.tooltip")
            activeSource = shown
            ImGui.endTabBar()
        }

        if (activeSource != null && CopyKey.pressedInWindow()) publishCopySelected()

        ImGui.end()
    }

    private fun sourceTab(key: String, source: String, icon: String): Boolean {
        val errors = ConsoleCounts(logger.logs.toList(), source)[LogLevel.ERROR]
        val label = "$icon ${stringManager.getString("tab.console.$key")} ($errors)###console_$key"
        if (errors > 0) ImGui.pushStyleColor(ImGuiCol.Text, ERROR_COLOR[0], ERROR_COLOR[1], ERROR_COLOR[2], 1f)
        val open = ImGui.beginTabItem(label)
        val tabKey = "tab.console.$key"
        UiProbe.item(tabKey, stringManager.getString(tabKey), value = if (open) "selected" else null)
        if (errors > 0) ImGui.popStyleColor()
        return open
    }

    private fun publishCopySelected() {
        val text = selection.copyText(shownRows, ::consoleRowText) ?: return
        ImGui.setClipboardText(text)
    }

    private fun renderSearchRow() {
        val clearLabel = "${Icons.TRASH} ${stringManager.getString("lbl.clear")}"
        val autoScrollLabel = stringManager.getString("lbl.console.auto_scroll")
        val clearBtnWidth = ImGui.calcTextSize(clearLabel).x + ImGui.getStyle().framePaddingX * 2f
        val autoScrollWidth = ImGui.calcTextSize(autoScrollLabel).x + 20f + ImGui.getStyle().framePaddingX * 2f
        val spacing = ImGui.getStyle().itemSpacingX
        val oneLine = ImGui.getContentRegionAvailX() - clearBtnWidth - autoScrollWidth - spacing * 2f
        val searchWidth = if (oneLine >= ImGui.getFontSize() * MIN_SEARCH_EMS) oneLine else -1f

        ImGui.pushItemWidth(searchWidth)
        ImGui.inputTextWithHint("##ConsoleSearch", "${Icons.SEARCH} ${stringManager.getString("lbl.search")}...", searchText)
        UiProbe.item("lbl.search", stringManager.getString("lbl.search"), value = searchText.get())
        Tooltips.text(stringManager.getString("tooltip.search_console"))
        ImGui.popItemWidth()

        MImGui.sameLineIfFits(clearBtnWidth)
        if (MImGui.fitButton(clearLabel)) {
            EditorActions.runIfEnabled("console.clear")
            selection.clear()
        }
        UiProbe.item("lbl.clear", stringManager.getString("lbl.clear"))
        Tooltips.text(stringManager.getString("tooltip.clear_console"))

        MImGui.sameLineIfFits(autoScrollWidth)
        autoScrollCheckbox.set(autoScroll.enabled)
        if (ImGui.checkbox(autoScrollLabel, autoScrollCheckbox)) {
            autoScroll.setEnabled(autoScrollCheckbox.get())
        }
        UiProbe.item("lbl.console.auto_scroll", autoScrollLabel, value = if (autoScroll.enabled) "on" else "off")
        Tooltips.text(stringManager.getString("tooltip.console.auto_scroll"))
    }

    private fun renderFilterRow() {
        val counts = ConsoleCounts(logger.logs.toList(), activeSource)
        val infoCount = counts[LogLevel.INFO]
        val warnCount = counts[LogLevel.WARN]
        val errorCount = counts[LogLevel.ERROR]
        val actionCount = counts[LogLevel.ACTION]
        val debugCount = counts[LogLevel.DEBUG]

        renderFilterButton(null,
            stringManager.getString("btn.console.filter.all"),
            stringManager.getString("tooltip.console.filter.all"))
        renderFilterButton(LogLevel.INFO,
            stringManager.getString("lbl.console.count.info", infoCount),
            stringManager.getString("tooltip.console.filter.info"))
        renderFilterButton(LogLevel.WARN,
            stringManager.getString("lbl.console.count.warn", warnCount),
            stringManager.getString("tooltip.console.filter.warn"),
            if (warnCount > 0) WARN_COLOR else null)
        renderFilterButton(LogLevel.ERROR,
            stringManager.getString("lbl.console.count.error", errorCount),
            stringManager.getString("tooltip.console.filter.error"),
            if (errorCount > 0) ERROR_COLOR else null)
        renderFilterButton(LogLevel.ACTION,
            stringManager.getString("lbl.console.count.action", actionCount),
            stringManager.getString("tooltip.console.filter.action"))
        renderFilterButton(LogLevel.DEBUG,
            stringManager.getString("lbl.console.count.debug", debugCount),
            stringManager.getString("tooltip.console.filter.debug"))

        ImGui.separator()
    }

    private fun renderFilterButton(level: LogLevel?, label: String, tooltip: String, textColor: FloatArray? = null) {
        if (level != null) MImGui.sameLineIfFits(MImGui.buttonWidth(label))
        val isActive = logLevelFilter == level
        if (isActive) {
            ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.5f, 0.8f, 1f)
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.3f, 0.6f, 0.9f, 1f)
        }
        if (textColor != null) ImGui.pushStyleColor(ImGuiCol.Text, textColor[0], textColor[1], textColor[2], 1f)
        if (MImGui.fitButton(label)) {
            logLevelFilter = level
        }
        val filterKey = "btn.console.filter.${level?.name?.lowercase() ?: "all"}"
        UiProbe.item(filterKey, label, value = if (isActive) "active" else null)
        if (textColor != null) ImGui.popStyleColor()
        if (isActive) {
            ImGui.popStyleColor(2)
        }
        Tooltips.text(tooltip)
    }

    private fun renderCodeErrors() {
        ImGui.beginChild("CodeErrors", 0f, 0f, false, ImGuiWindowFlags.HorizontalScrollbar)
        if (codeRows.isEmpty()) {
            EmptyState.nothingYet(stringManager, Icons.FILE_CODE, "lbl.console.code.empty", "lbl.console.code.empty.hint")
        } else {
            codeRows.forEachIndexed { index, row ->
                ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.35f, 0.35f, 1f)
                val clicked = ImGui.selectable("${Icons.WINDOW_CLOSE} ${row.text}##code_error_$index", false)
                UiProbe.item("row.$index", row.text)
                ImGui.popStyleColor()
                if (row.file != null) Tooltips.showIfPresent(stringManager, "lbl.console.code.open.tooltip")
                if (clicked && row.file != null) {
                    EditorViews.scripts.open(row.file, row.line)
                }
            }
        }
        ImGui.endChild()
    }

    private fun renderLogList(logs: List<LogEntry>, label: String) {
        val searchFilter = searchText.get()

        val levelFiltered = if (logLevelFilter != null) {
            logs.filter { it.level == logLevelFilter }
        } else {
            logs.filter { it.level != LogLevel.DEBUG }
        }
        val filteredLogs = if (searchFilter.isEmpty()) {
            levelFiltered
        } else {
            levelFiltered.filter {
                it.message.contains(searchFilter, ignoreCase = true) ||
                        it.level.name.contains(searchFilter, ignoreCase = true)
            }
        }

        shownRows = filteredLogs
        ImGui.beginChild("LogScrollingRegion$label", 0f, 0f, false)

        if (filteredLogs.isEmpty()) {
            if (logs.isEmpty()) {
                EmptyState.nothingYet(stringManager, Icons.LIST, "lbl.console.empty")
            } else {
                renderNoMatch(stringManager, logLevelFilter, searchFilter.isNotEmpty()) {
                    searchText.set("")
                    logLevelFilter = null
                }
            }
        } else {
            filteredLogs.forEachIndexed { index, entry ->
                val color = when (entry.level) {
                    LogLevel.DEBUG -> floatArrayOf(0.6f, 0.6f, 0.6f, 1f)
                    LogLevel.INFO -> floatArrayOf(1f, 1f, 1f, 1f)
                    LogLevel.WARN -> floatArrayOf(1f, 0.8f, 0f, 1f)
                    LogLevel.ERROR -> floatArrayOf(1f, 0.2f, 0.2f, 1f)
                    LogLevel.ACTION -> floatArrayOf(0.4f, 0.7f, 1f, 1f)
                }

                val isSelected = entry in selection
                val rowId = "##${entry.timestamp}_$index"
                val logText = consoleRowText(entry)
                val wrapWidth = ImGui.getContentRegionAvailX()
                val rowHeight = ImGui.calcTextSize(logText, false, wrapWidth).y
                val rowX = ImGui.getCursorScreenPosX()
                val rowY = ImGui.getCursorScreenPosY()

                ImGui.selectable(rowId, isSelected, 0, 0f, rowHeight)
                val hovered = ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenBlockedByActiveItem)
                val script = if (hovered) ScriptLocation.of(entry.message) else null
                if (script != null) Tooltips.showIfPresent(stringManager, "tooltip.console.open_script")
                val afterRowY = rowY + rowHeight + ImGui.getStyle().itemSpacingY
                ImGui.setCursorScreenPos(rowX, rowY)
                ImGui.pushTextWrapPos(ImGui.getCursorPosX() + wrapWidth)
                ImGui.pushStyleColor(ImGuiCol.Text, color[0], color[1], color[2], color[3])
                ImGui.textUnformatted(logText)
                ImGui.popStyleColor()
                ImGui.popTextWrapPos()
                ImGui.setCursorScreenPos(rowX, afterRowY)
                if (hovered) {
                    val io = ImGui.getIO()
                    when {
                        ImGui.isMouseClicked(0) -> selection.press(filteredLogs, index, io.keyCtrl, io.keyShift)
                        ImGui.isMouseClicked(1) -> selection.contextPress(filteredLogs, index)
                        selection.dragging && ImGui.isMouseDown(0) -> selection.dragTo(filteredLogs, index)
                    }
                }
                if (script != null && ImGui.isMouseDoubleClicked(0)) EditorViews.scripts.open(script.file, script.line)
                if (UiProbe.active) {
                    val state = if (entry in selection) "selected" else null
                    UiProbe.item("row.$index", entry.message, value = state)
                }
            }
        }

        if (!ImGui.isMouseDown(0)) selection.release()
        val selectAll = ImGui.isWindowFocused() && ImGui.getIO().keyCtrl && WindowKeys.pressed(ImGuiKey.A)
        if (selectAll) selection.selectAll(filteredLogs)

        if (ContextMenu.beginWindow("console_output_context")) {
            if (stringManager.tipped(ImGui.menuItem(
                    "${Icons.COPY} ${stringManager.getString("context.console.copy_selected")}",
                    stringManager.getString("shortcut.copy"), false, !selection.isEmpty
                ), "context.console.copy_selected")
            ) {
                publishCopySelected()
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.COPY} ${stringManager.getString("context.console.copy_all")}", "", false, logs.isNotEmpty()), "context.console.copy_all")) {
                val sb = StringBuilder()
                logs.forEach { sb.append(consoleRowText(it)).append('\n') }
                ImGui.setClipboardText(sb.toString())
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.CHECK} ${stringManager.getString("context.console.select_all")}", stringManager.getString("shortcut.select_all"), false, filteredLogs.isNotEmpty()), "context.console.select_all")) {
                selection.selectAll(filteredLogs)
            }
            if (stringManager.tipped(ImGui.menuItem(stringManager.getString("context.console.clear_selection"), "", false, !selection.isEmpty), "context.console.clear_selection")) {
                selection.clear()
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.TRASH} ${stringManager.getString("context.console.clear_all_logs")}"), "context.console.clear_all_logs")) {
                EditorActions.runIfEnabled("console.clear")
                selection.clear()
            }
            ImGui.endPopup()
        }

        if (autoScroll.update(label, ImGui.getScrollY(), ImGui.getScrollMaxY(), hold = !selection.isEmpty)) {
            ImGui.setScrollHereY(1.0f)
        }

        ImGui.endChild()
    }

    private companion object {
        const val MIN_SEARCH_EMS = 8f
        val ERROR_COLOR = floatArrayOf(1f, 0.35f, 0.35f)
        val WARN_COLOR = floatArrayOf(1f, 0.8f, 0f)
        val ERROR_TAB = floatArrayOf(0.55f, 0.15f, 0.15f)
    }
}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

private fun consoleRowText(entry: LogEntry): String =
    "${TIME_FORMAT.format(Instant.ofEpochMilli(entry.timestamp))} [${entry.level}] ${entry.message}"

private fun renderNoMatch(strings: StringManager, level: LogLevel?, searching: Boolean, showAll: () -> Unit) {
    if (level == null) {
        if (searching) {
            EmptyState.noResults(strings, showAll)
        } else {
            EmptyState.nothingYet(strings, Icons.LIST, "lbl.console.empty", "lbl.console.only_debug.hint")
        }
        return
    }
    val name = strings.getString("btn.console.filter.${level.name.lowercase()}")
    val hintKey = if (searching) "lbl.console.no_level.search_hint" else "lbl.console.no_level.hint"
    EmptyState.renderText(
        strings,
        "${Icons.LIST}  ${strings.getString("lbl.console.no_level", name)}",
        strings.getString(hintKey, name),
        listOf(EmptyState.Action("btn.console.show_all", Icons.WINDOW_CLOSE, showAll)),
    )
}

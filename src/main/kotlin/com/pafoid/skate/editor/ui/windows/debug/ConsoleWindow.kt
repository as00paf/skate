package com.pafoid.skate.editor.ui.windows.debug

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.events.CodeEvent
import com.pafoid.skate.editor.events.ConsoleAction
import com.pafoid.skate.editor.events.ScriptEditorAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.scripting.code.CodeErrorRow
import com.pafoid.skate.editor.ui.handlers.ScriptEditorActionHandler
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiTabItemFlags
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImBoolean
import imgui.type.ImString
import org.lwjgl.glfw.GLFW
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ConsoleWindow(engine: Engine) : EditorWindow("window.console", true) {

    private val logger = engine.logger
    private val stringManager = engine.stringManager
    private val eventSystem = engine.eventSystem

    private val searchText = ImString(256)
    private val selectedLogs = mutableSetOf<LogEntry>()
    private var lastSelectedIndex = -1

    private var logLevelFilter: LogLevel? = null

    private val autoScroll = ConsoleAutoScroll()
    private val autoScrollCheckbox = ImBoolean(true)

    override val icon = Icons.LIST

    /** The project module's errors (Code tab); set on the main thread by [CodeEvent.StateChanged]. */
    private var codeRows: List<CodeErrorRow> = emptyList()
    private var selectCodeTab = false

    init {
        eventSystem.subscribe<CodeEvent.StateChanged> { codeRows = CodeErrorRow.of(it.state.errors) }
        eventSystem.subscribe<CodeEvent.ShowErrors> {
            selectCodeTab = true
            isOpen.set(true)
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

        if (ImGui.isWindowFocused()) {
            // Ctrl+C copies log lines here, not the selected object.
            EditorFocus.claim(EditorShortcuts.COPY.combo())
            if (ImGui.getIO().keyCtrl && ImGui.isKeyPressed(GLFW.GLFW_KEY_C)) publishCopySelected()
        }

        ImGui.end()
    }

    /** A source tab labelled with its error count, red above 0. */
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
        if (selectedLogs.isEmpty()) return
        val sb = StringBuilder()
        selectedLogs.sortedBy { it.timestamp }.forEach { entry ->
            sb.append(consoleRowText(entry)).append('\n')
        }
        eventSystem.publish(ConsoleAction.CopyToClipboard(sb.toString()))
    }

    private fun renderSearchRow() {
        val clearLabel = "${Icons.TRASH} ${stringManager.getString("lbl.clear")}"
        val autoScrollLabel = stringManager.getString("lbl.console.auto_scroll")
        val clearBtnWidth = ImGui.calcTextSize(clearLabel).x + ImGui.getStyle().framePaddingX * 2f
        val autoScrollWidth = ImGui.calcTextSize(autoScrollLabel).x + 20f + ImGui.getStyle().framePaddingX * 2f
        val spacing = ImGui.getStyle().itemSpacingX
        // The header column already excludes the `?`.
        val oneLine = ImGui.getContentRegionAvailX() - clearBtnWidth - autoScrollWidth - spacing * 2f
        // In a narrow window the search takes the whole line and the rest wraps below it.
        val searchWidth = if (oneLine >= ImGui.getFontSize() * MIN_SEARCH_EMS) oneLine else -1f

        ImGui.pushItemWidth(searchWidth)
        ImGui.inputTextWithHint("##ConsoleSearch", "${Icons.SEARCH} ${stringManager.getString("lbl.search")}...", searchText)
        UiProbe.item("lbl.search", stringManager.getString("lbl.search"), value = searchText.get())
        Tooltips.text(stringManager.getString("tooltip.search_console"))
        ImGui.popItemWidth()

        MImGui.sameLineIfFits(clearBtnWidth)
        if (MImGui.fitButton(clearLabel)) {
            eventSystem.publish(ConsoleAction.ClearLogs)
            selectedLogs.clear()
            lastSelectedIndex = -1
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
        // The buttons flow onto the next line in a narrow window ("All" is always first on its line).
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

    /** The Code tab: the module's compile and runtime errors; a click opens the file at the line. */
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
                    eventSystem.publish(ScriptEditorAction.Open(row.file, row.line))
                    eventSystem.publish(WindowAction.Show(ScriptEditorActionHandler.WINDOW))
                }
            }
        }
        ImGui.endChild()
    }

    private fun renderLogList(logs: List<LogEntry>, label: String) {
        val searchFilter = searchText.get()

        // Apply level filter first, then text search filter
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

        ImGui.beginChild("LogScrollingRegion$label", 0f, 0f, false)

        if (filteredLogs.isEmpty()) {
            if (logs.isEmpty()) {
                EmptyState.nothingYet(stringManager, Icons.LIST, "lbl.console.empty")
            } else {
                EmptyState.noResults(stringManager) {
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

                ImGui.pushStyleColor(ImGuiCol.Text, color[0], color[1], color[2], color[3])

                val isSelected = selectedLogs.contains(entry)
                // Unique ID per entry to avoid selection conflicts with identical messages
                val rowId = "##${entry.timestamp}_$index"
                val logText = consoleRowText(entry)
                val wrapWidth = ImGui.getContentRegionAvailX()
                val rowHeight = ImGui.calcTextSize(logText, false, wrapWidth).y
                val rowX = ImGui.getCursorScreenPosX()
                val rowY = ImGui.getCursorScreenPosY()

                val clicked = ImGui.selectable(rowId, isSelected, 0, 0f, rowHeight)
                val afterRowY = rowY + rowHeight + ImGui.getStyle().itemSpacingY
                ImGui.setCursorScreenPos(rowX, rowY)
                ImGui.pushTextWrapPos(ImGui.getCursorPosX() + wrapWidth)
                ImGui.textUnformatted(logText)
                ImGui.popTextWrapPos()
                ImGui.setCursorScreenPos(rowX, afterRowY)
                if (clicked) {
                    val io = ImGui.getIO()
                    when {
                        io.keyCtrl -> {
                            if (isSelected) selectedLogs.remove(entry) else selectedLogs.add(entry)
                        }
                        io.keyShift && lastSelectedIndex != -1 && lastSelectedIndex < filteredLogs.size -> {
                            selectedLogs.clear()
                            val start = minOf(lastSelectedIndex, index)
                            val end = maxOf(lastSelectedIndex, index)
                            for (i in start..end) {
                                selectedLogs.add(filteredLogs[i])
                            }
                        }
                        else -> {
                            selectedLogs.clear()
                            selectedLogs.add(entry)
                        }
                    }
                    lastSelectedIndex = index
                }
                if (UiProbe.active) {
                    val state = if (selectedLogs.contains(entry)) "selected" else null
                    UiProbe.item("row.$index", entry.message, value = state)
                }

                ImGui.popStyleColor()
            }
        }

        // Right-click context menu
        if (ImGui.beginPopupContextWindow()) {
            if (stringManager.tipped(ImGui.menuItem(
                    "${Icons.COPY} ${stringManager.getString("context.console.copy_selected")}",
                    stringManager.getString("shortcut.copy"), false, selectedLogs.isNotEmpty()
                ), "context.console.copy_selected")
            ) {
                publishCopySelected()
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.COPY} ${stringManager.getString("context.console.copy_all")}", "", false, logs.isNotEmpty()), "context.console.copy_all")) {
                val sb = StringBuilder()
                logs.forEach { sb.append(consoleRowText(it)).append('\n') }
                eventSystem.publish(ConsoleAction.CopyToClipboard(sb.toString()))
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem(stringManager.getString("context.console.clear_selection"), "", false, selectedLogs.isNotEmpty()), "context.console.clear_selection")) {
                selectedLogs.clear()
                lastSelectedIndex = -1
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.TRASH} ${stringManager.getString("context.console.clear_all_logs")}"), "context.console.clear_all_logs")) {
                eventSystem.publish(ConsoleAction.ClearLogs)
                selectedLogs.clear()
                lastSelectedIndex = -1
            }
            ImGui.endPopup()
        }

        // Auto-scroll: scrolling up turns it off, scrolling back to the bottom turns it on. Pinning pauses while lines
        // are selected so the selection does not move away.
        if (autoScroll.update(label, ImGui.getScrollY(), ImGui.getScrollMaxY(), hold = selectedLogs.isNotEmpty())) {
            ImGui.setScrollHereY(1.0f)
        }

        ImGui.endChild()
    }

    private companion object {
        /** Below this width (in font sizes) the search box gets a line of its own. */
        const val MIN_SEARCH_EMS = 8f
        val ERROR_COLOR = floatArrayOf(1f, 0.35f, 0.35f)
        val WARN_COLOR = floatArrayOf(1f, 0.8f, 0f)
        val ERROR_TAB = floatArrayOf(0.55f, 0.15f, 0.15f)
    }
}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

private fun consoleRowText(entry: LogEntry): String =
    "${TIME_FORMAT.format(Instant.ofEpochMilli(entry.timestamp))} [${entry.level}] ${entry.message}"

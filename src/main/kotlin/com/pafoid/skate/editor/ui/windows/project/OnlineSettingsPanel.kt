package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.net.online.BoardDisplay
import com.pafoid.skate.engine.net.online.BoardOrder
import com.pafoid.skate.engine.net.online.LeaderboardBackend
import com.pafoid.skate.engine.net.online.OnlineBoard
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.net.online.OnlineSettingsIssue
import com.pafoid.skate.engine.net.online.isValidOnlineId
import com.pafoid.skate.engine.project.Project
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags
import imgui.type.ImString

/**
 * Project Settings > Online: the Skate online service's URL, the game's id on it, the leaderboard backend and the
 * declared leaderboards. Every change runs `project.setOnlineSettings` (through
 * [ProjectEvent.SetOnlineSettingsRequested]), which refuses settings with problems, so edits that leave a problem stay
 * in an unsaved draft until it is fixed.
 */
class OnlineSettingsPanel(
    private val strings: StringManager,
    private val eventSystem: EventSystem,
    private val project: () -> Project?,
) {
    private val draft = OnlineSettingsDraft { eventSystem.publish(ProjectEvent.SetOnlineSettingsRequested(it)) }
    private var draftProject: Project? = null
    private val urlBuffer = ImString("", URL_CAPACITY)
    private val gameIdBuffer = ImString("", ID_CAPACITY)
    private val boardIdBuffers = ArrayList<ImString>()
    private val minBuffers = ArrayList<ImString>()
    private val maxBuffers = ArrayList<ImString>()

    /** Field being typed in ("url", "id3", "min3"...); its buffer is not overwritten from the settings meanwhile. */
    private var editingField: String? = null

    fun render() {
        val open = project() ?: return
        if (open !== draftProject) { draft.discard(); draftProject = open; editingField = null }
        val saved = open.online
        val shown = draft.shown(saved)
        val edit = { next: OnlineSettings -> draft.edit(saved, next) }
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.online.description"))
        ImGui.popTextWrapPos()
        ImGui.spacing()
        MImGui.labeledSeparator(strings.getString("settings.project.online.service"))
        renderService(shown, edit)
        MImGui.labeledSeparator(strings.getString("settings.project.online.boards"))
        renderBoards(shown, edit)
        renderIssues(shown)
    }

    private fun renderService(shown: OnlineSettings, edit: (OnlineSettings) -> Unit) {
        val urlKey = "settings.project.online.service_url"
        MImGui.propertyRow(strings.getString(urlKey), strings.getString("$urlKey.desc"), key = urlKey) {
            textField("url", urlBuffer, shown.serviceUrl, FieldLook(hint = strings.getString("$urlKey.hint"))) {
                edit(shown.copy(serviceUrl = it.trim()))
            }
        }
        val gameKey = "settings.project.online.game_id"
        MImGui.propertyRow(strings.getString(gameKey), strings.getString("$gameKey.desc"), key = gameKey) {
            textField("game", gameIdBuffer, shown.gameId, FieldLook(hint = strings.getString("$gameKey.hint"))) {
                edit(shown.copy(gameId = it.trim()))
            }
        }
        val backendKey = "settings.project.online.backend"
        MImGui.propertyRow(strings.getString(backendKey), strings.getString("$backendKey.desc"), key = backendKey) {
            if (ImGui.beginCombo("##online_backend", strings.getString(backendKey(shown.leaderboardBackend)))) {
                LeaderboardBackend.entries.forEach { backend ->
                    val key = backendKey(backend)
                    val picked = MImGui.comboItem(strings.getString(key), backend == shown.leaderboardBackend)
                    if (strings.tipped(picked, key)) edit(shown.copy(leaderboardBackend = backend))
                }
                ImGui.endCombo()
            }
        }
    }

    private fun renderBoards(shown: OnlineSettings, edit: (OnlineSettings) -> Unit) {
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.online.boards.desc"))
        ImGui.popTextWrapPos()
        val boards = shown.leaderboards
        while (boardIdBuffers.size < boards.size) {
            boardIdBuffers += ImString("", ID_CAPACITY)
            minBuffers += ImString("", NUMBER_CAPACITY)
            maxBuffers += ImString("", NUMBER_CAPACITY)
        }
        if (boards.isNotEmpty()) {
            val flags = ImGuiTableFlags.BordersInnerH or ImGuiTableFlags.SizingStretchProp
            if (ImGui.beginTable("##online_boards", 6, flags)) {
                val stretch = ImGuiTableColumnFlags.WidthStretch
                ImGui.tableSetupColumn(strings.getString("settings.project.online.board.id"), stretch, 1f)
                ImGui.tableSetupColumn(strings.getString("settings.project.online.board.order"), stretch, 1.7f)
                ImGui.tableSetupColumn(strings.getString("settings.project.online.board.display"), stretch, 1f)
                ImGui.tableSetupColumn(strings.getString("settings.project.online.board.min"), stretch, 0.8f)
                ImGui.tableSetupColumn(strings.getString("settings.project.online.board.max"), stretch, 1.2f)
                ImGui.tableSetupColumn("##remove", ImGuiTableColumnFlags.WidthFixed)
                ImGui.tableHeadersRow()
                boards.forEachIndexed { index, board -> renderBoardRow(shown, index, board, edit) }
                ImGui.endTable()
            }
        }
        val addKey = "settings.project.online.board.add"
        if (strings.tipped(ImGui.button(strings.label(addKey)), addKey)) {
            edit(shown.withBoardAdded())
        }
    }

    private fun renderBoardRow(
        shown: OnlineSettings,
        index: Int,
        board: OnlineBoard,
        edit: (OnlineSettings) -> Unit,
    ) {
        val set = { next: OnlineBoard -> edit(shown.withBoard(index, next)) }
        ImGui.tableNextRow()
        ImGui.tableSetColumnIndex(0)
        val idLook = FieldLook(tooltipKey = "settings.project.online.board.id.tooltip")
        textField("id$index", boardIdBuffers[index], board.id, idLook) { set(board.copy(id = it.trim())) }
        if (!isValidOnlineId(board.id)) MImGui.warningText(strings.getString("settings.project.online.id_invalid"))
        ImGui.tableSetColumnIndex(1)
        choice("order$index", BoardOrder.entries, board.order, ::orderKey) { set(board.copy(order = it)) }
        ImGui.tableSetColumnIndex(2)
        choice("display$index", BoardDisplay.entries, board.display, ::displayKey) { set(board.copy(display = it)) }
        ImGui.tableSetColumnIndex(3)
        val minLook = FieldLook(tooltipKey = "settings.project.online.board.min.tooltip", numeric = true)
        textField("min$index", minBuffers[index], board.minScore.toString(), minLook) { text ->
            scoreEdit(text)?.let { set(board.copy(minScore = it)) }
        }
        ImGui.tableSetColumnIndex(4)
        val maxLook = FieldLook(tooltipKey = "settings.project.online.board.max.tooltip", numeric = true)
        textField("max$index", maxBuffers[index], board.maxScore.toString(), maxLook) { text ->
            scoreEdit(text)?.let { set(board.copy(maxScore = it)) }
        }
        ImGui.tableSetColumnIndex(5)
        val removed = ImGui.button("${Icons.TRASH}##remove_board$index")
        if (strings.tippedWith(removed, "settings.project.online.board.remove.tooltip")) {
            editingField = null
            edit(shown.withoutBoard(index))
        }
    }

    private fun <E> choice(id: String, entries: List<E>, current: E, key: (E) -> String, pick: (E) -> Unit) {
        ImGui.setNextItemWidth(-1f)
        if (ImGui.beginCombo("##online_$id", strings.getString(key(current)))) {
            entries.forEach { entry ->
                val picked = MImGui.comboItem(strings.getString(key(entry)), entry == current)
                if (strings.tipped(picked, key(entry))) pick(entry)
            }
            ImGui.endCombo()
        }
    }

    private fun textField(field: String, buffer: ImString, shown: String, look: FieldLook, commit: (String) -> Unit) {
        if (editingField != field && buffer.get() != shown) buffer.set(shown)
        ImGui.setNextItemWidth(-1f)
        val flags = if (look.numeric) ImGuiInputTextFlags.CharsDecimal else ImGuiInputTextFlags.None
        ImGui.inputTextWithHint("##online_$field", look.hint, buffer, flags)
        look.tooltipKey?.let { strings.tippedWith(false, it) }
        if (ImGui.isItemActive()) editingField = field else if (editingField == field) editingField = null
        if (ImGui.isItemDeactivatedAfterEdit() && buffer.get() != shown) commit(buffer.get())
    }

    private fun renderIssues(shown: OnlineSettings) {
        val issues = shown.issues()
        if (issues.isEmpty() && draft.pending == null) return
        ImGui.spacing()
        ImGui.pushTextWrapPos(0f)
        issues.forEach { MImGui.warningText(strings.getString(onlineIssueKey(it))) }
        if (draft.pending != null) {
            MImGui.warningText(strings.getString("settings.project.online.draft"))
            ImGui.popTextWrapPos()
            val discardKey = "settings.project.online.draft.discard"
            if (strings.tipped(ImGui.button(strings.label(discardKey)), discardKey)) {
                editingField = null
                draft.discard()
            }
        } else {
            ImGui.popTextWrapPos()
        }
    }
}

private data class FieldLook(val hint: String = "", val tooltipKey: String? = null, val numeric: Boolean = false)

/**
 * The panel's unsaved edits. An edit with no problem is published (and clears the draft); one with a problem is kept
 * here, shown instead of the saved settings, because `project.setOnlineSettings` would refuse it.
 */
internal class OnlineSettingsDraft(private val publish: (OnlineSettings) -> Unit) {
    var pending: OnlineSettings? = null
        private set

    fun shown(saved: OnlineSettings): OnlineSettings = pending ?: saved

    fun edit(saved: OnlineSettings, next: OnlineSettings) {
        if (next.issues().isEmpty()) {
            pending = null
            if (next != saved) publish(next)
        } else {
            pending = next
        }
    }

    fun discard() {
        pending = null
    }
}

/** Adds a board with the first free id `board1`, `board2`..., so the settings stay usable. */
internal fun OnlineSettings.withBoardAdded(): OnlineSettings {
    val taken = leaderboards.map { it.id }.toSet()
    val id = generateSequence(1) { it + 1 }.map { "board$it" }.first { it !in taken }
    return copy(leaderboards = leaderboards + OnlineBoard(id = id))
}

internal fun OnlineSettings.withBoard(index: Int, board: OnlineBoard): OnlineSettings =
    copy(leaderboards = leaderboards.mapIndexed { i, b -> if (i == index) board else b })

internal fun OnlineSettings.withoutBoard(index: Int): OnlineSettings =
    copy(leaderboards = leaderboards.filterIndexed { i, _ -> i != index })

/** A score bound typed in a field: a whole number (negative allowed), or null to keep the saved one. */
internal fun scoreEdit(text: String): Long? = text.trim().takeIf { Regex("-?\\d+").matches(it) }?.toLongOrNull()

fun onlineIssueKey(issue: OnlineSettingsIssue): String = when (issue) {
    OnlineSettingsIssue.SERVICE_URL_INVALID -> "settings.project.online.issue.service_url_invalid"
    OnlineSettingsIssue.GAME_ID_INVALID -> "settings.project.online.issue.game_id_invalid"
    OnlineSettingsIssue.BOARD_ID_INVALID -> "settings.project.online.issue.board_id_invalid"
    OnlineSettingsIssue.BOARD_ID_DUPLICATE -> "settings.project.online.issue.board_id_duplicate"
    OnlineSettingsIssue.BOARD_BOUNDS_INVALID -> "settings.project.online.issue.board_bounds_invalid"
}

internal fun backendKey(backend: LeaderboardBackend): String = when (backend) {
    LeaderboardBackend.SERVICE -> "settings.project.online.backend.service"
    LeaderboardBackend.STEAM -> "settings.project.online.backend.steam"
}

internal fun orderKey(order: BoardOrder): String = when (order) {
    BoardOrder.ASCENDING -> "settings.project.online.board.order.ascending"
    BoardOrder.DESCENDING -> "settings.project.online.board.order.descending"
}

internal fun displayKey(display: BoardDisplay): String = when (display) {
    BoardDisplay.NUMBER -> "settings.project.online.board.display.number"
    BoardDisplay.TIME_MS -> "settings.project.online.board.display.time_ms"
}

private const val URL_CAPACITY = 512
private const val ID_CAPACITY = 128
private const val NUMBER_CAPACITY = 24

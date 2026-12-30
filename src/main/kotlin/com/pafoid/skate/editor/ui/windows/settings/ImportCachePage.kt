package com.pafoid.skate.editor.ui.windows.settings

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.ui.actions.ImportCacheActions
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.internal.ImGui.button
import java.io.File

internal class ImportCachePage(
    private val strings: StringManager,
    private val cache: ImportCacheActions,
    private val onEdited: () -> Unit,
) {
    private enum class State { MEASURING, MEASURED, CLEARING, CLEARED, CLEAR_FAILED }

    var budgetGb = EditorSettings.DEFAULT_IMPORT_CACHE_GB

    private var state = State.MEASURING
    private var bytes = 0L
    private var shownProject: File? = null
    private var lastFrame = Int.MIN_VALUE / 2

    fun render() {
        renderBudget()
        ImGui.spacing()
        renderUsage()
    }

    private fun renderBudget() {
        MImGui.propertyRow(
            label = strings.getString("settings.editor.import_cache.budget"),
            helpTooltip = strings.getString("settings.editor.import_cache.budget.desc"),
            onReset = { edit(EditorSettings.DEFAULT_IMPORT_CACHE_GB) },
        ) {
            val gb = floatArrayOf(budgetGb)
            val min = EditorSettings.MIN_IMPORT_CACHE_GB
            val max = EditorSettings.MAX_IMPORT_CACHE_GB
            val format = strings.getString("settings.editor.import_cache.budget.format")
            if (ImGui.dragFloat("##import_cache_budget", gb, DRAG_SPEED, min, max, format)) edit(gb[0])
        }
    }

    private fun edit(gb: Float) {
        budgetGb = EditorSettings.clampImportCacheGb(gb)
        onEdited()
    }

    private fun renderUsage() {
        val project = cache.projectDir
        val frame = ImGui.getFrameCount()
        if (frame > lastFrame + 1 || project != shownProject) open(project)
        lastFrame = frame
        if (project == null) {
            MImGui.textDisabled(strings.getString("settings.editor.import_cache.no_project"))
            return
        }
        ImGui.textWrapped(sizeText())
        val busy = state == State.MEASURING || state == State.CLEARING
        ImGui.beginDisabled(busy || bytes == 0L)
        if (strings.tipped(button(strings.label(CLEAR, "${Icons.TRASH} ")), CLEAR)) clear(project)
        ImGui.endDisabled()
        if (state == State.CLEARED) MImGui.textDisabled(strings.getString("settings.editor.import_cache.cleared"))
        if (state == State.CLEAR_FAILED) {
            MImGui.warningText("${Icons.INFO} " + strings.getString("settings.editor.import_cache.clear_failed"))
        }
    }

    fun refresh() {
        lastFrame = Int.MIN_VALUE / 2
    }

    private fun sizeText(): String = when {
        state == State.MEASURING -> strings.getString("settings.editor.import_cache.measuring")
        state == State.CLEARING -> strings.getString("settings.editor.import_cache.clearing")
        bytes == 0L -> strings.getString("settings.editor.import_cache.empty")
        else -> strings.getString("settings.editor.import_cache.size", bytes / BYTES_PER_MB)
    }

    private fun open(project: File?) {
        shownProject = project
        measure(project, State.MEASURED)
    }

    private fun measure(project: File?, then: State) {
        state = State.MEASURING
        bytes = 0L
        cache.measure { size ->
            if (project == shownProject) {
                bytes = size
                state = then
            }
        }
    }

    private fun clear(project: File) {
        state = State.CLEARING
        cache.clear { cleared ->
            if (project == shownProject) measure(project, if (cleared) State.CLEARED else State.CLEAR_FAILED)
        }
    }

    companion object {
        val SEARCH_TERMS = listOf(
            "import", "cache", "disk", "space", "size", "budget", "limit", "clear", "storage", "gb",
        )

        private const val BYTES_PER_MB = 1024.0 * 1024.0
        private const val DRAG_SPEED = 0.05f
        private const val CLEAR = "btn.settings.import_cache.clear"
    }
}

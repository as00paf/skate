package com.pafoid.skate.editor.ui.windows.tests

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui
import imgui.flag.ImGuiCol
import java.io.File

class ScenarioTestsWindow(
    private val engine: Engine,
    private val tests: ScenarioTests,
    private val hasProject: () -> Boolean,
    private val hasUnsavedChanges: () -> Boolean,
) : EditorWindow("window.scenario_tests") {
    private val strings = engine.stringManager

    private var selected: String? = null
    private var wasRunning = false
    private var listed = false
    private var sheetPath: String? = null
    private var sheetTexture: Texture? = null
    private var sheetEntry: ScenarioEntry? = null
    private var sheetFile: File? = null

    override val icon = Icons.FLASK
    override val relatedWindows = listOf("window.console", "window.project")

    override fun onClosed() {
        dropSheet()
        listed = false
    }

    override fun imgui() {
        if (!beginWindow(strings)) {
            ImGui.end()
            return
        }
        header(strings) { toolbar() }
        if (!hasProject()) {
            EmptyState.nothingYet(
                strings, Icons.FLASK, "lbl.scenario_tests.no_project", "lbl.scenario_tests.no_project_hint",
            )
            ImGui.end()
            return
        }
        if (!listed) {
            tests.refresh()
            listed = true
        }
        tests.followProject()
        val running = tests.running
        if (running && !wasRunning) dropSheet()
        wasRunning = running

        val entries = tests.entries
        if (entries.isEmpty()) {
            EmptyState.nothingYet(strings, Icons.FLASK, "lbl.scenario_tests.empty", "lbl.scenario_tests.empty_hint")
        } else {
            summary(entries)
            if (hasUnsavedChanges()) {
                MImGui.warningText("${Icons.WARNING} ${strings.getString("lbl.scenario_tests.unsaved")}")
            }
            val shown = entries.firstOrNull { it.path == selected }
            list(entries, if (shown == null) 0f else ImGui.getContentRegionAvailY() * LIST_SHARE)
            shown?.let { details(it) }
        }
        ImGui.end()
    }

    private fun toolbar() {
        ImGui.beginDisabled(!hasProject() || tests.running || tests.entries.isEmpty())
        val runAll = ImGui.button(strings.label("btn.scenario_tests.run_all", "${Icons.PLAY} "))
        if (strings.tipped(runAll, "btn.scenario_tests.run_all")) tests.runAll()
        ImGui.endDisabled()
        ImGui.sameLine()
        ImGui.beginDisabled(!tests.running)
        val stop = ImGui.button(strings.label("btn.scenario_tests.stop", "${Icons.STOP} "))
        if (strings.tipped(stop, "btn.scenario_tests.stop")) tests.stop()
        ImGui.endDisabled()
        ImGui.sameLine()
        ImGui.beginDisabled(!hasProject() || tests.running)
        if (strings.tipped(ImGui.button(strings.label("btn.scenario_tests.refresh")), "btn.scenario_tests.refresh")) {
            tests.refresh()
        }
        ImGui.endDisabled()
    }

    private fun summary(entries: List<ScenarioEntry>) {
        val passed = entries.count { it.status == ScenarioStatus.PASS }
        val failed = entries.count { it.status == ScenarioStatus.FAIL }
        val skipped = entries.count { it.status == ScenarioStatus.SKIPPED }
        ImGui.textDisabled(strings.getString("lbl.scenario_tests.summary", entries.size, passed, failed, skipped))
    }

    private fun list(entries: List<ScenarioEntry>, height: Float) {
        ImGui.beginChild("##scenario_list", 0f, height, true)
        entries.forEachIndexed { index, entry ->
            val color = colorOf(entry.status)
            ImGui.pushStyleColor(ImGuiCol.Text, color[0], color[1], color[2], 1f)
            val label = "${statusLabel(entry.status)}  ${entry.name}##${entry.path}"
            if (ImGui.selectable(label, selected == entry.path)) selected = entry.path
            ImGui.popStyleColor()
            UiProbe.item("row.$index", entry.name, value = entry.status.name.lowercase())
            Tooltips.text(listOfNotNull(entry.path, entry.note).joinToString("\n"))
        }
        ImGui.endChild()
    }

    private fun details(entry: ScenarioEntry) {
        ImGui.separator()
        ImGui.text(entry.name)
        ImGui.sameLine()
        ImGui.beginDisabled(tests.running)
        val run = ImGui.button(strings.label("btn.scenario_tests.run", "${Icons.PLAY} "))
        if (strings.tipped(run, "btn.scenario_tests.run")) tests.runOne(entry.path)
        ImGui.endDisabled()
        ImGui.textDisabled(entry.path)
        if (entry.status == ScenarioStatus.NOT_RUN) {
            ImGui.textDisabled(strings.getString("lbl.scenario_tests.not_run"))
            return
        }
        entry.note?.let { ImGui.textWrapped(it) }
        entry.error?.let { ImGui.textColored(FAIL[0], FAIL[1], FAIL[2], 1f, it) }
        entry.checks.forEach { check ->
            val color = when (check.status) {
                "fail" -> FAIL
                "pass" -> PASS
                else -> SKIP
            }
            ImGui.textColored(color[0], color[1], color[2], 1f, check.status.uppercase())
            ImGui.sameLine()
            val line = strings.getString("lbl.scenario_tests.line", check.line)
            ImGui.textWrapped("$line ${check.expect}: ${check.detail}")
        }
        if (sheetEntry != entry) {
            sheetEntry = entry
            sheetFile = tests.sheet(entry)
        }
        sheetFile?.let { sheet(it) }
    }

    private fun sheet(file: File) {
        ImGui.separator()
        ImGui.textDisabled(strings.getString("lbl.scenario_tests.sheet"))
        val path = file.absolutePath
        if (sheetPath != path) {
            dropSheet()
            sheetTexture = runCatching { engine.assetsManager.getTexture(path) }.getOrNull()
            sheetPath = path
        }
        val texture = sheetTexture?.takeIf { it.texId >= 0 && it.width > 0 } ?: return
        val width = ImGui.getContentRegionAvailX()
        ImGui.image(texture.texId.toLong(), width, width * texture.height / texture.width, 0f, 0f, 1f, 1f)
    }

    private fun dropSheet() {
        sheetPath?.let { engine.assetsManager.unloadTexture(it) }
        sheetPath = null
        sheetTexture = null
    }

    private fun statusLabel(status: ScenarioStatus) =
        strings.getString("lbl.scenario_tests.status.${status.name.lowercase()}")

    private fun colorOf(status: ScenarioStatus) = when (status) {
        ScenarioStatus.PASS -> PASS
        ScenarioStatus.FAIL -> FAIL
        ScenarioStatus.RUNNING -> RUN
        else -> SKIP
    }

    private companion object {
        const val LIST_SHARE = 0.4f
        val PASS = floatArrayOf(0.4f, 0.85f, 0.4f)
        val FAIL = floatArrayOf(0.95f, 0.35f, 0.35f)
        val RUN = floatArrayOf(0.95f, 0.8f, 0.3f)
        val SKIP = floatArrayOf(0.6f, 0.6f, 0.6f)
    }
}

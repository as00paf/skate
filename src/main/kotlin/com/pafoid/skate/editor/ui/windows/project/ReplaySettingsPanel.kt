package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.ReplaySettingsOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.video.DesktopVideoStore
import com.pafoid.skate.engine.assets.video.replayVideosDirectory
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.replay.REPLAY_EXPORT_SECONDS_RANGE
import com.pafoid.skate.engine.gameplay.replay.REPLAY_RECORD_RATE_RANGE
import com.pafoid.skate.engine.gameplay.replay.REPLAY_SECONDS_RANGE
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.video.VideoPreset
import imgui.ImGui
import imgui.type.ImString
import javax.swing.JFileChooser

class ReplaySettingsPanel(private val strings: StringManager, private val project: () -> Project?) {
    private enum class Slider(
        val key: String,
        val range: ClosedFloatingPointRange<Float>,
        val format: String,
        val get: (ReplayOptions) -> Float,
        val set: (ReplayOptions, Float) -> ReplayOptions,
    ) {
        SECONDS("seconds", REPLAY_SECONDS_RANGE, "%.0f s", { it.seconds }, { o, v -> o.copy(seconds = v) }),
        RATE("record_rate", REPLAY_RECORD_RATE_RANGE, "%.0f", { it.recordRate }, { o, v -> o.copy(recordRate = v) }),
        EXPORT(
            "export_seconds", REPLAY_EXPORT_SECONDS_RANGE, "%.0f s",
            { it.exportSeconds }, { o, v -> o.copy(exportSeconds = v) },
        ),
    }

    private val sliderValue = FloatArray(1)
    private var editingSlider: Slider? = null
    private val folderText = ImString("", FOLDER_LIMIT)
    private var editingFolder = false

    fun render() {
        val project = project() ?: return
        val options = project.replay
        wrappedNote("settings.project.replay.description")
        ImGui.spacing()
        MImGui.labeledSeparator(strings.getString("settings.project.replay.recording"))
        slider(options, Slider.SECONDS)
        slider(options, Slider.RATE)
        MImGui.labeledSeparator(strings.getString("settings.project.replay.videos"))
        preset(options)
        if (MImGui.checkboxWide(strings.getString(HUD), options.hud, "replay.hud", HUD)) {
            publish(options.copy(hud = !options.hud))
        }
        Tooltips.show(strings, "$HUD.tooltip")
        slider(options, Slider.EXPORT)
        outputFolder(project)
        IncludeVideoExportCheckbox.render(strings, project)
    }

    private fun publish(next: ReplayOptions) {
        EditorViews.project.edit(ReplaySettingsOps.setReplaySettings, next)
    }

    private fun wrappedNote(key: String, vararg args: Any) {
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString(key, *args))
        ImGui.popTextWrapPos()
    }

    private fun slider(options: ReplayOptions, row: Slider) {
        val key = "settings.project.replay.${row.key}"
        val reset = { publish(row.set(options, row.get(ReplayOptions()))) }
        MImGui.helpedRow(strings.getString(key), strings.getString("$key.tooltip"), onReset = reset, key = key) {
            val value = if (editingSlider == row) sliderValue else floatArrayOf(row.get(options))
            ImGui.sliderFloat("##replay_${row.key}", value, row.range.start, row.range.endInclusive, row.format)
            if (ImGui.isItemActive()) {
                editingSlider = row
                sliderValue[0] = value[0]
            } else if (editingSlider == row) {
                editingSlider = null
            }
            if (ImGui.isItemDeactivatedAfterEdit()) publish(row.set(options, Math.round(value[0]).toFloat()))
        }
    }

    private fun preset(options: ReplayOptions) {
        val key = "settings.project.replay.preset"
        val label = { preset: VideoPreset -> strings.getString("$key.${preset.name.lowercase()}") }
        val reset = { publish(options.copy(preset = ReplayOptions().preset)) }
        MImGui.helpedRow(strings.getString(key), strings.getString("$key.tooltip"), onReset = reset, key = key) {
            if (ImGui.beginCombo("##replay_preset", label(options.preset))) {
                VideoPreset.entries.forEach { preset ->
                    val picked = MImGui.comboItem(label(preset), preset == options.preset)
                    if (picked) publish(options.copy(preset = preset))
                }
                ImGui.endCombo()
            }
        }
    }

    private fun outputFolder(project: Project) {
        val options = project.replay
        val key = "settings.project.replay.output_folder"
        val browse = strings.label("btn.replay.browse")
        MImGui.helpedRow(strings.getString(key), strings.getString("$key.tooltip"), key = key) {
            if (!editingFolder) folderText.set(options.outputFolder)
            val row = TrailingButtons.begin(browse)
            ImGui.inputTextWithHint("##replay_output_folder", strings.getString("$key.hint"), folderText)
            editingFolder = ImGui.isItemActive()
            if (ImGui.isItemDeactivatedAfterEdit()) publish(options.copy(outputFolder = folderText.get()))
            row.next()
            if (strings.tipped(ImGui.button(browse), "btn.replay.browse")) browse(options)
        }
        wrappedNote("settings.project.replay.output_folder.resolved", resolvedFolder(project))
    }

    private var resolvedFrom: Pair<String, String>? = null
    private var resolved = ""

    private fun resolvedFolder(project: Project): String {
        val from = project.name to project.replay.outputFolder
        if (from != resolvedFrom) {
            resolvedFrom = from
            resolved = DesktopVideoStore(from.first, replayVideosDirectory(from.second)).folder.path
        }
        return resolved
    }

    private fun browse(options: ReplayOptions) {
        val chooser = JFileChooser(replayVideosDirectory(options.outputFolder))
        chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            publish(options.copy(outputFolder = chooser.selectedFile.absolutePath))
        }
    }

    private companion object {
        const val HUD = "settings.project.replay.hud"
        const val FOLDER_LIMIT = 512
    }
}

object IncludeVideoExportCheckbox {
    private const val KEY = "lbl.export.include_video"

    fun render(strings: StringManager, project: Project) {
        if (MImGui.checkboxWide(strings.getString(KEY), project.includeVideoExport, "include_video_export", KEY)) {
            EditorViews.project.edit(ReplaySettingsOps.setIncludeVideoExport, !project.includeVideoExport)
        }
        Tooltips.show(strings, "$KEY.tooltip")
    }
}

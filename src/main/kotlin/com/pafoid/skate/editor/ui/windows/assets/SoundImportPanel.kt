package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.project.SaveSoundImportSettingsCommand
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.isSoundFile
import com.pafoid.skate.engine.audio.readSoundImportSettings
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImInt
import java.io.File

/**
 * Edits of one sound's import settings until Apply or Revert (AUD-14). Reloads the stored value when another file is
 * shown, or when the sidecar changes on disk while nothing is being edited. Pure.
 */
class SoundSettingsDraft {
    var file: File? = null
        private set
    var saved = SoundImportSettings()
        private set
    var value = SoundImportSettings()

    val dirty: Boolean get() = value != saved

    fun show(file: File, stored: SoundImportSettings) {
        if (file != this.file || !dirty) {
            this.file = file
            saved = stored
            value = stored
        }
    }

    fun revert() {
        value = saved
    }

    fun applied() {
        saved = value
    }
}

/**
 * The Properties window section for a selected sound file (AUD-14, from the EDT-106 audit): stream vs. load, default
 * bus and loop points. Apply runs the undoable command [newCommand] makes (a [SaveSoundImportSettingsCommand], AUD-16)
 * through [execute], which writes the sidecar; the settings apply from the sound's next play.
 */
class SoundImportPanel(
    private val strings: StringManager,
    private val execute: (Command) -> Unit,
    private val newCommand: (File, SoundImportSettings) -> Command,
) : FileInspector {
    private val draft = SoundSettingsDraft()
    private var cachedFor: Pair<File, Long>? = null
    private var cachedSettings = SoundImportSettings()

    override fun handles(file: File): Boolean = isSoundFile(file)

    override fun render(file: File) {
        draft.show(file, stored(file))
        ImGui.text("${Icons.MUSIC} ${file.name}")
        ImGui.separator()
        ImGui.spacing()

        var v = draft.value
        val modes = EnumLabels.all(strings, StreamMode.entries)
        val mode = ImInt(v.streamMode.ordinal)
        MImGui.propertyRow(s("lbl.sound_import.stream_mode"), s("lbl.sound_import.stream_mode.desc")) {
            if (ImGui.combo("##sound_stream_mode", mode, modes, modes.size)) v = v.copy(streamMode = StreamMode.entries[mode.get()])
        }
        if (file.extension.equals("wav", ignoreCase = true)) MImGui.textDisabled(s("lbl.sound_import.wav_never_streamed"))

        val buses = arrayOf(s("lbl.sound_import.default_bus.none")) + EnumLabels.all(strings, BusId.entries)
        val bus = ImInt(v.defaultBus?.let { it.ordinal + 1 } ?: 0)
        MImGui.propertyRow(s("lbl.sound_import.default_bus"), s("lbl.sound_import.default_bus.desc")) {
            if (ImGui.combo("##sound_default_bus", bus, buses, buses.size)) {
                v = v.copy(defaultBus = if (bus.get() == 0) null else BusId.entries[bus.get() - 1])
            }
        }

        v = secondsRow("lbl.sound_import.loop_start", v.loopStart) { v.copy(loopStart = it) } ?: v
        v = secondsRow("lbl.sound_import.loop_end", v.loopEnd) { v.copy(loopEnd = it) } ?: v
        if (v.invalidLoopRegion) MImGui.warningText("${Icons.INFO} ${s("lbl.sound_import.loop_invalid")}")
        draft.value = v

        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.sound_import.revert", "${Icons.UNDO} ")), "btn.sound_import.revert")) draft.revert()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.sound_import.apply", "${Icons.CHECK} ")), "btn.sound_import.apply")) apply(file)
        ImGui.endDisabled()
    }

    /** Runs the save command for the draft; public for the outcome test (the Apply button calls it). */
    fun apply(file: File): Boolean {
        val value = draft.value.sanitized()
        val command = newCommand(file, value)
        execute(command)
        if ((command as? ExecutionTrackedCommand)?.wasSuccessful() == false) return false
        draft.value = value
        draft.applied()
        cachedFor = null
        return true
    }

    /** The draft being edited, for tests. */
    internal val editing: SoundSettingsDraft get() = draft

    /** The sidecar's settings, read again only when the sidecar changes on disk. */
    private fun stored(file: File): SoundImportSettings {
        val key = file to AssetMeta.sidecarOf(file).lastModified()
        if (key != cachedFor) {
            cachedFor = key
            cachedSettings = readSoundImportSettings(file)
        }
        return cachedSettings
    }

    /** A seconds field (0 or more); returns the changed settings, or null when untouched. */
    private fun secondsRow(key: String, value: Float, change: (Float) -> SoundImportSettings): SoundImportSettings? {
        var result: SoundImportSettings? = null
        MImGui.propertyRow(s(key), s("$key.desc")) {
            val a = floatArrayOf(value)
            if (ImGui.dragFloat("##$key", a, 0.01f, 0f, 36_000f, "%.3f s")) result = change(a[0].coerceAtLeast(0f))
        }
        return result
    }

    private fun s(key: String) = strings.getString(key)
}

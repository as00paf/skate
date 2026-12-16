package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.audio.isSoundFile
import com.pafoid.skate.engine.audio.readSoundImportSettings
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImInt
import java.io.File

class SoundImportPanel(
    strings: StringManager,
    /** Writes the settings (the editor runs the import settings operation); true when they were saved. */
    save: (File, SoundImportSettings) -> Boolean,
) : ImportSettingsPanel<SoundImportSettings>(
    strings, Icons.MUSIC, "btn.sound_import", SoundImportSettings(), ::readSoundImportSettings, save, SoundImportSettings::sanitized,
) {
    override fun handles(file: File): Boolean = isSoundFile(file)

    override fun rows(file: File, value: SoundImportSettings): SoundImportSettings {
        var v = value
        v = enumRow("lbl.sound_import.stream_mode", StreamMode.entries, v.streamMode) { v.copy(streamMode = it) } ?: v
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
        return v
    }

    private fun secondsRow(key: String, value: Float, change: (Float) -> SoundImportSettings): SoundImportSettings? {
        var result: SoundImportSettings? = null
        MImGui.propertyRow(s(key), s("$key.desc")) {
            val a = floatArrayOf(value)
            if (ImGui.dragFloat("##$key", a, 0.01f, 0f, 36_000f, "%.3f s")) result = change(a[0].coerceAtLeast(0f))
        }
        return result
    }
}

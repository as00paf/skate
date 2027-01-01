package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.AudioComponentSettings
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberFields
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.textBuffer
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.AudioOps
import com.pafoid.skate.editor.operations.ComponentEdit
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.audio.AttenuationModel
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.PausePlayback
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.audio.readSoundImportSettings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.AudioComponent
import imgui.ImGui
import imgui.type.ImInt
import java.io.File
import java.util.IdentityHashMap

private class AudioDraft(var settings: AudioComponentSettings, var frame: Int)

private val working = IdentityHashMap<AudioComponent, AudioDraft>()

internal fun trackAudioDraft(component: AudioComponent, settings: AudioComponentSettings, frame: Int) {
    working[component] = AudioDraft(settings, frame)
}

fun flushAudioDrafts(frame: Int) {
    val it = working.entries.iterator()
    while (it.hasNext()) {
        val (component, draft) = it.next()
        if (draft.frame == frame) continue
        if (draft.settings != AudioComponentSettings.of(component)) component.edit(draft.settings)
        it.remove()
    }
}

private const val SOUND_PAYLOAD = "SOUND"

fun AudioComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    fun s(key: String) = strings.getString("component.AudioComponent.$key")
    fun tip(key: String) { Tooltips.text(strings.getString("tooltip.audio.component.$key")) }
    ImGui.pushID(System.identityHashCode(this))

    val frame = ImGui.getFrameCount()
    working[this]?.frame = frame
    val draft0 = working[this]?.settings ?: AudioComponentSettings.of(this)
    var draft = draft0
    var changed = false
    var commit = false
    var publishNow: AudioComponentSettings? = null

    fun after() { if (ImGui.isItemDeactivatedAfterEdit()) commit = true }
    fun preview(next: AudioComponentSettings) {
        draft = next
        changed = true
    }

    fun <E : Enum<E>> enumField(key: String, entries: List<E>, value: E, apply: (E) -> AudioComponentSettings) {
        val names = EnumLabels.all(strings, entries)
        val index = ImInt(value.ordinal)
        MImGui.row(s(key), key) {
            if (ImGui.combo("##value", index, names, names.size)) publishNow = apply(entries[index.get()])
            tip(key)
        }
    }

    fun boolField(key: String, value: Boolean, apply: (Boolean) -> AudioComponentSettings) {
        MImGui.row(s(key), key) {
            if (ImGui.checkbox("##value", value)) publishNow = apply(!value)
            tip(key)
        }
    }

    fun floatField(key: String, value: Float, speed: Float, min: Float, max: Float, apply: (Float) -> AudioComponentSettings) {
        val a = floatArrayOf(value)
        MImGui.row(s(key), key) {
            if (NumberFields.dragFloat("##value", a, speed, min, max)) preview(apply(a[0]))
            after()
            tip(key)
        }
    }

    fun pickSound(sound: String) {
        val bus = readSoundImportSettings(File(engine.assetsManager.paths.absolute(sound))).defaultBus
        publishNow = draft.copy(soundFilePath = sound, bus = bus ?: draft.bus)
    }

    val path = textBuffer(draft.soundFilePath)
    MImGui.row(s("soundFilePath"), "soundFilePath") {
        if (ImGui.inputText("##value", path)) preview(draft.copy(soundFilePath = path.get()))
        after()
        tip("soundFilePath")
        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<String>(SOUND_PAYLOAD)?.let(::pickSound)
            ImGui.endDragDropTarget()
        }
    }
    AssetRefPicker.combo(engine, "soundFilePath", draft.soundFilePath, AssetFolder.SOUNDS) { sound ->
        if (sound == null) publishNow = draft.copy(soundFilePath = "") else pickSound(sound)
    }
    AssetRefPicker.flag(engine, draft.soundFilePath, AssetFolder.SOUNDS)

    if (MImGui.treeHeader("${s("clips")} (${draft.clips.size})", "clips")) {
        draft.clips.forEachIndexed { i, clip ->
            if (ImGui.smallButton("X##clip$i")) publishNow = draft.copy(clips = draft.clips.filterIndexed { j, _ -> j != i })
            ImGui.sameLine()
            MImGui.wrappedText(File(clip).name)
            Tooltips.always(clip)
            if (AssetRefPicker.problem(strings, engine.assetsManager.paths, clip, AssetFolder.SOUNDS) != null) {
                AssetRefPicker.combo(engine, "clip.$i", clip, AssetFolder.SOUNDS) { picked ->
                    val clips = draft.clips.toMutableList()
                    if (picked == null) clips.removeAt(i) else clips[i] = picked
                    publishNow = draft.copy(clips = clips)
                }
                AssetRefPicker.flag(engine, clip, AssetFolder.SOUNDS)
            }
        }
        strings.tipped(MImGui.fitButton("${s("clips.drop")}##clips_drop"), "component.AudioComponent.clips.drop")
        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<String>(SOUND_PAYLOAD)?.let { publishNow = draft.copy(clips = draft.clips + it) }
            ImGui.endDragDropTarget()
        }
        tip("clips")
        ImGui.treePop()
    }

    ImGui.separator()
    enumField("bus", BusId.entries, draft.bus) { draft.copy(bus = it) }
    val volume = floatArrayOf(draft.volume)
    MImGui.row(s("volume"), "volume") {
        if (NumberFields.sliderFloat("##value", volume, 0f, 1f)) preview(draft.copy(volume = volume[0]))
        after()
    }
    floatField("pitch", draft.pitch, 0.01f, AudioComponent.MIN_PITCH, AudioComponent.MAX_PITCH) {
        draft.copy(pitch = it)
    }
    boolField("loops", draft.loops) { draft.copy(loops = it) }
    boolField("playOnAwake", draft.playOnAwake) { draft.copy(playOnAwake = it) }
    boolField("keepAcrossScenes", draft.keepAcrossScenes) { draft.copy(keepAcrossScenes = it) }
    enumField("whenPaused", PausePlayback.entries, draft.whenPaused) { draft.copy(whenPaused = it) }
    if (draft.bus != BusId.UI && draft.whenPaused != PausePlayback.HOLD) {
        floatField("pausedVolume", draft.pausedVolume, 0.01f, 0f, 1f) { draft.copy(pausedVolume = it) }
    }
    enumField("streamMode", StreamMode.entries, draft.streamMode) { draft.copy(streamMode = it) }
    val priority = intArrayOf(draft.priority)
    MImGui.row(s("priority"), "priority") {
        if (NumberFields.dragInt("##value", priority, 0.5f, 0, AudioComponentSettings.MAX_PRIORITY)) {
            preview(draft.copy(priority = priority[0]))
        }
        after()
        tip("priority")
    }

    ImGui.separator()
    boolField("is3D", draft.is3D) { draft.copy(is3D = it) }
    if (draft.is3D) {
        enumField("attenuationModel", AttenuationModel.entries, draft.attenuationModel) { draft.copy(attenuationModel = it) }
        floatField("minDistance", draft.minDistance, 0.05f, 0f, 10_000f) { draft.copy(minDistance = it) }
        floatField("maxDistance", draft.maxDistance, 0.1f, 0f, 10_000f) { draft.copy(maxDistance = it) }
        floatField("rolloff", draft.rolloff, 0.01f, 0f, 100f) { draft.copy(rolloff = it) }
        floatField("dopplerFactor", draft.dopplerFactor, 0.01f, 0f, 10f) { draft.copy(dopplerFactor = it) }
        if (draft.bus == BusId.MUSIC && draft.dopplerFactor > 0f) {
            ImGui.pushTextWrapPos(0f)
            ImGui.textDisabled(s("dopplerFactor.music"))
            ImGui.popTextWrapPos()
        }
    }

    ImGui.separator()
    if (!isPlaying) {
        if (strings.tipped(MImGui.fitButton("${strings.getString("btn.audio.play")}##preview_play"), "btn.audio.play")) play()
    } else if (strings.tipped(MImGui.fitButton("${strings.getString("btn.audio.stop")}##preview_stop"), "btn.audio.stop")) {
        stopPlayback()
    }

    val pending = publishNow
    when {
        pending != null -> {
            working.remove(this)
            edit(pending)
        }
        commit -> {
            working.remove(this)
            edit(draft)
        }
        changed -> trackAudioDraft(this, draft, frame)
        draft0 === draft && !ImGui.isAnyItemActive() -> working.remove(this)
    }
    ImGui.popID()
}

internal fun AudioComponent.edit(settings: AudioComponentSettings) =
    EditorViews.run(AudioOps.editComponent, ComponentEdit(Ref.live(this)) { _, _ -> settings })

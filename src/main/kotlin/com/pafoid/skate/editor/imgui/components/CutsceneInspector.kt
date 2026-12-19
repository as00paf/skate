package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.animation.cutscene.Cutscene
import com.pafoid.skate.engine.animation.cutscene.CutsceneKey
import com.pafoid.skate.engine.animation.cutscene.CutsceneTrack
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.CutsceneComponent
import imgui.ImGui
import imgui.type.ImString

object CutsceneEdit {
    enum class Kind(val track: String) { CAMERA("Camera"), ANIMATION("Animation"), AUDIO("Audio"), EVENT("Events") }

    fun kindOf(key: CutsceneKey): Kind = when (key) {
        is CutsceneKey.Camera -> Kind.CAMERA
        is CutsceneKey.Animation -> Kind.ANIMATION
        is CutsceneKey.Audio -> Kind.AUDIO
        is CutsceneKey.Event -> Kind.EVENT
    }

    fun newKey(kind: Kind, time: Float): CutsceneKey = when (kind) {
        Kind.CAMERA -> CutsceneKey.Camera(time)
        Kind.ANIMATION -> CutsceneKey.Animation(time, "", "")
        Kind.AUDIO -> CutsceneKey.Audio(time, "", "")
        Kind.EVENT -> CutsceneKey.Event(time, "")
    }

    fun addKey(cutscene: Cutscene, kind: Kind, time: Float): Cutscene {
        val key = newKey(kind, time)
        val index = cutscene.tracks.indexOfFirst { t -> t.keys.any { kindOf(it) == kind } || (t.keys.isEmpty() && t.name == kind.track) }
        val tracks = if (index < 0) cutscene.tracks + CutsceneTrack(kind.track, listOf(key))
        else cutscene.tracks.mapIndexed { i, t -> if (i == index) t.copy(keys = t.keys + key) else t }
        return cutscene.copy(tracks = tracks)
    }

    fun removeKey(cutscene: Cutscene, track: Int, key: Int): Cutscene =
        cutscene.copy(tracks = cutscene.tracks.mapIndexed { i, t -> if (i == track) t.copy(keys = t.keys.filterIndexed { k, _ -> k != key }) else t })

    fun replaceKey(cutscene: Cutscene, track: Int, key: Int, new: CutsceneKey): Cutscene =
        cutscene.copy(tracks = cutscene.tracks.mapIndexed { i, t -> if (i == track) t.copy(keys = t.keys.mapIndexed { k, old -> if (k == key) new else old }) else t })

    fun withTime(key: CutsceneKey, time: Float): CutsceneKey = when (key) {
        is CutsceneKey.Camera -> key.copy(time = time)
        is CutsceneKey.Animation -> key.copy(time = time)
        is CutsceneKey.Audio -> key.copy(time = time)
        is CutsceneKey.Event -> key.copy(time = time)
    }
}

private const val CUTSCENE = "component.CutsceneComponent"

/**
 * CutsceneComponent inspector: the cutscene's name and duration, then its keys per track (time, then the fields of the
 * key's kind), each edit one undoable change of the `cutscene` field; Play and Skip act while the game runs.
 */
fun CutsceneComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    var edited: Cutscene? = null
    val name = ImString(cutscene.name, 128)
    if (ImGui.inputText("${strings.getString("$CUTSCENE.name")}##name", name)) edited = cutscene.copy(name = name.get())
    Tooltips.showIfPresent(strings, "$CUTSCENE.name.tooltip")
    val duration = floatArrayOf(cutscene.duration)
    if (ImGui.dragFloat("${strings.getString("$CUTSCENE.duration")}##duration", duration, 0.05f, 0f, 3600f)) {
        edited = cutscene.copy(duration = duration[0].coerceAtLeast(0f))
    }
    Tooltips.showIfPresent(strings, "$CUTSCENE.duration.tooltip")
    cutscene.tracks.forEachIndexed { ti, track ->
        ImGui.pushID(ti)
        if (ImGui.treeNode("${track.name} (${track.keys.size})###track.$ti")) {
            track.keys.forEachIndexed { ki, key ->
                ImGui.pushID(ki)
                val time = floatArrayOf(key.time)
                ImGui.setNextItemWidth(80f)
                if (ImGui.dragFloat("##time", time, 0.05f, 0f, cutscene.duration)) {
                    edited = CutsceneEdit.replaceKey(cutscene, ti, ki, CutsceneEdit.withTime(key, time[0].coerceAtLeast(0f)))
                }
                Tooltips.showIfPresent(strings, "$CUTSCENE.key.time.tooltip")
                ImGui.sameLine()
                keyFields(engine, key)?.let { edited = CutsceneEdit.replaceKey(cutscene, ti, ki, it) }
                ImGui.sameLine()
                if (strings.tippedWith(ImGui.button("-##remove"), "$CUTSCENE.key.remove.tooltip")) edited = CutsceneEdit.removeKey(cutscene, ti, ki)
                ImGui.popID()
            }
            ImGui.treePop()
        }
        ImGui.popID()
    }
    CutsceneEdit.Kind.entries.forEach { kind ->
        val key = "$CUTSCENE.add.${kind.name.lowercase()}"
        if (strings.tippedWith(ImGui.button("${strings.getString(key)}##add.${kind.name}"), "$key.tooltip")) {
            edited = CutsceneEdit.addKey(cutscene, kind, time.coerceAtMost(cutscene.duration))
        }
        ImGui.sameLine()
    }
    ImGui.newLine()
    if (strings.tippedWith(ImGui.button("${strings.getString("$CUTSCENE.play")}##play"), "$CUTSCENE.play.tooltip")) play()
    ImGui.sameLine()
    if (strings.tippedWith(ImGui.button("${strings.getString("$CUTSCENE.skip")}##skip"), "$CUTSCENE.skip.tooltip")) skip()
    edited?.let { engine.eventSystem.publish(ComponentFieldAction.Set(this, CutsceneComponent::class.java.getDeclaredField("cutscene"), it)) }
    reflectedImgui(engine, skip = setOf("cutscene"))
}

private fun keyFields(engine: Engine, key: CutsceneKey): CutsceneKey? {
    val strings = engine.stringManager
    fun edit(id: String, value: String, width: Float): String? {
        val draft = ImString(value, 256)
        ImGui.setNextItemWidth(width)
        val changed = ImGui.inputText("##$id", draft)
        Tooltips.showIfPresent(strings, "$CUTSCENE.key.$id.tooltip")
        ImGui.sameLine()
        return draft.get().takeIf { changed }
    }
    fun number(id: String, value: Float, speed: Float = 0.05f): Float? {
        val v = floatArrayOf(value)
        ImGui.setNextItemWidth(60f)
        val changed = ImGui.dragFloat("##$id", v, speed)
        Tooltips.showIfPresent(strings, "$CUTSCENE.key.$id.tooltip")
        ImGui.sameLine()
        return v[0].takeIf { changed }
    }
    return when (key) {
        is CutsceneKey.Camera -> number("x", key.x)?.let { key.copy(x = it) }
            ?: number("y", key.y)?.let { key.copy(y = it) }
            ?: number("z", key.z)?.let { key.copy(z = it) }
            ?: number("rx", key.rx, 0.5f)?.let { key.copy(rx = it) }
            ?: number("ry", key.ry, 0.5f)?.let { key.copy(ry = it) }
            ?: number("rz", key.rz, 0.5f)?.let { key.copy(rz = it) }
            ?: number("fov", key.fov, 0.5f)?.let { key.copy(fov = it.coerceIn(1f, 170f)) }
        is CutsceneKey.Animation -> edit("object", key.objectId, 110f)?.let { key.copy(objectId = it) }
            ?: edit("clip", key.clip, 110f)?.let { key.copy(clip = it) }
        is CutsceneKey.Audio -> edit("object", key.objectId, 110f)?.let { key.copy(objectId = it) }
            ?: edit("sound", key.clip, 140f)?.let { key.copy(clip = it) }
            ?: number("volume", key.volume)?.let { key.copy(volume = it.coerceIn(0f, 1f)) }
        is CutsceneKey.Event -> edit("event", key.name, 110f)?.let { key.copy(name = it) }
            ?: edit("payload", key.payload, 110f)?.let { key.copy(payload = it) }
    }
}

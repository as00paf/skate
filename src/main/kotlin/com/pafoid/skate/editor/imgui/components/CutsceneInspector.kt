package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.animation.cutscene.Cutscene
import com.pafoid.skate.engine.animation.cutscene.CutsceneKey
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.CutsceneComponent
import imgui.ImGui
import imgui.type.ImString

private const val CUTSCENE = "component.CutsceneComponent"
private const val MAX_SECONDS = 3600f

/**
 * CutsceneComponent inspector: the cutscene's name and duration, then its keys per track (time, then the fields of the
 * key's kind), each edit one undoable change of the `cutscene` field; Play and Skip act while the game runs.
 */
fun CutsceneComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    var edited = headerFields(engine)
    cutscene.tracks.forEachIndexed { ti, track ->
        ImGui.pushID(ti)
        if (ImGui.treeNode("${track.name} (${track.keys.size})###track.$ti")) {
            track.keys.forEachIndexed { ki, key ->
                ImGui.pushID(ki)
                keyRow(engine, ti, ki, key)?.let { edited = it }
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
    }
    if (strings.tippedWith(ImGui.button(strings.getString("$CUTSCENE.play") + "##play"), "$CUTSCENE.play.tooltip")) {
        play()
    }
    ImGui.sameLine()
    if (strings.tippedWith(ImGui.button(strings.getString("$CUTSCENE.skip") + "##skip"), "$CUTSCENE.skip.tooltip")) {
        skip()
    }
    edited?.let { publish(engine, it) }
    reflectedImgui(engine, skip = setOf("cutscene"))
}

private fun CutsceneComponent.publish(engine: Engine, edited: Cutscene) {
    val field = CutsceneComponent::class.java.getDeclaredField("cutscene")
    engine.eventSystem.publish(ComponentFieldAction.Set(this, field, edited))
}

private fun CutsceneComponent.headerFields(engine: Engine): Cutscene? {
    val strings = engine.stringManager
    var edited: Cutscene? = null
    val name = ImString(cutscene.name, 128)
    MImGui.row(strings.getString("$CUTSCENE.name"), "name") {
        if (ImGui.inputText("##name", name)) edited = cutscene.copy(name = name.get())
    }
    Tooltips.showIfPresent(strings, "$CUTSCENE.name.tooltip")
    val duration = floatArrayOf(cutscene.duration)
    MImGui.row(strings.getString("$CUTSCENE.duration"), "duration") {
        if (ImGui.dragFloat("##duration", duration, 0.05f, 0f, MAX_SECONDS)) {
            edited = cutscene.copy(duration = duration[0].coerceAtLeast(0f))
        }
    }
    Tooltips.showIfPresent(strings, "$CUTSCENE.duration.tooltip")
    return edited
}

private fun CutsceneComponent.keyRow(engine: Engine, track: Int, index: Int, key: CutsceneKey): Cutscene? {
    val strings = engine.stringManager
    var edited: Cutscene? = null
    val time = floatArrayOf(key.time)
    ImGui.setNextItemWidth(80f)
    if (ImGui.dragFloat("##time", time, 0.05f, 0f, cutscene.duration)) {
        edited = CutsceneEdit.replaceKey(cutscene, track, index, CutsceneEdit.withTime(key, time[0].coerceAtLeast(0f)))
    }
    Tooltips.showIfPresent(strings, "$CUTSCENE.key.time.tooltip")
    ImGui.sameLine()
    keyFields(engine, key)?.let { edited = CutsceneEdit.replaceKey(cutscene, track, index, it) }
    ImGui.sameLine()
    if (ImGui.getContentRegionAvailX() < MImGui.buttonWidth("-")) ImGui.newLine()
    if (strings.tippedWith(ImGui.button("-##remove"), "$CUTSCENE.key.remove.tooltip")) {
        edited = CutsceneEdit.removeKey(cutscene, track, index)
    }
    return edited
}

private class KeyWidgets(engine: Engine) {
    private val strings = engine.stringManager

    fun edit(id: String, value: String, width: Float): String? {
        val draft = ImString(value, 256)
        ImGui.setNextItemWidth(fit(width))
        val changed = ImGui.inputText("##$id", draft)
        Tooltips.showIfPresent(strings, "$CUTSCENE.key.$id.tooltip")
        ImGui.sameLine()
        return draft.get().takeIf { changed }
    }

    fun number(id: String, value: Float, speed: Float = 0.05f): Float? {
        val v = floatArrayOf(value)
        ImGui.setNextItemWidth(fit(60f))
        val changed = ImGui.dragFloat("##$id", v, speed)
        Tooltips.showIfPresent(strings, "$CUTSCENE.key.$id.tooltip")
        ImGui.sameLine()
        return v[0].takeIf { changed }
    }

    private fun fit(width: Float): Float {
        if (ImGui.getContentRegionAvailX() < width) ImGui.newLine()
        return width.coerceAtMost(ImGui.getContentRegionAvailX())
    }
}

private fun keyFields(engine: Engine, key: CutsceneKey): CutsceneKey? {
    val w = KeyWidgets(engine)
    return when (key) {
        is CutsceneKey.Camera -> cameraFields(w, key)
        is CutsceneKey.Animation -> animationFields(w, key)
        is CutsceneKey.Audio -> audioFields(w, key)
        is CutsceneKey.Event -> eventFields(w, key)
    }
}

private fun animationFields(w: KeyWidgets, key: CutsceneKey.Animation): CutsceneKey? =
    w.edit("object", key.objectId, 110f)?.let { key.copy(objectId = it) }
        ?: w.edit("clip", key.clip, 110f)?.let { key.copy(clip = it) }

private fun audioFields(w: KeyWidgets, key: CutsceneKey.Audio): CutsceneKey? =
    w.edit("object", key.objectId, 110f)?.let { key.copy(objectId = it) }
        ?: w.edit("sound", key.clip, 140f)?.let { key.copy(clip = it) }
        ?: w.number("volume", key.volume)?.let { key.copy(volume = it.coerceIn(0f, 1f)) }

private fun eventFields(w: KeyWidgets, key: CutsceneKey.Event): CutsceneKey? =
    w.edit("event", key.name, 110f)?.let { key.copy(name = it) }
        ?: w.edit("payload", key.payload, 110f)?.let { key.copy(payload = it) }

private fun cameraFields(w: KeyWidgets, key: CutsceneKey.Camera): CutsceneKey? {
    val x = w.number("x", key.x)
    val y = w.number("y", key.y)
    val z = w.number("z", key.z)
    val rx = w.number("rx", key.rx, 0.5f)
    val ry = w.number("ry", key.ry, 0.5f)
    val rz = w.number("rz", key.rz, 0.5f)
    val fov = w.number("fov", key.fov, 0.5f)
    if (listOf(x, y, z, rx, ry, rz, fov).all { it == null }) return null
    return key.copy(
        x = x ?: key.x, y = y ?: key.y, z = z ?: key.z,
        rx = rx ?: key.rx, ry = ry ?: key.ry, rz = rz ?: key.rz,
        fov = fov?.coerceIn(1f, 170f) ?: key.fov,
    )
}

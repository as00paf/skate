package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.ComponentOps
import com.pafoid.skate.editor.operations.PrefabOps
import com.pafoid.skate.editor.systems.CommandClock
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabLibrary
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import imgui.ImGui
import java.io.File

/**
 * The prefab instance inspector: the prefab id, then the properties this object changes from its prefab (`overrides`),
 * each with Apply (write it into the prefab) and Revert (back to the prefab's value), and Apply all / Revert all above
 * the list.
 */
private const val APPLY = "inspector.prefab.apply"
private const val REVERT = "inspector.prefab.revert"
private const val APPLY_ALL = "inspector.prefab.apply_all"
private const val REVERT_ALL = "inspector.prefab.revert_all"

fun PrefabInstance.imgui(engine: Engine) {
    reflectedImgui(engine, skip = setOf("overrides", "templateHash"))
    val owner = gameObject ?: return
    val strings = engine.stringManager
    val state = overridesView.state(engine.serializer, owner, this)

    MImGui.labeledSeparator(strings.getString("component.PrefabInstance.overrides"))
    Tooltips.showIfPresent(strings, "component.PrefabInstance.overrides.tooltip")
    if (state.asset == null) wrapped { MImGui.warningText(strings.getString("inspector.prefab.missing", prefabId)) }
    if (state.rows.isEmpty()) {
        wrapped { MImGui.textDisabled(strings.getString("inspector.prefab.overrides.none")) }
        return
    }
    val asset = state.asset
    // Stable ids and the shared tooltip helper; the pair wraps in a narrow dock instead of widening it.
    ImGui.beginDisabled(asset == null)
    val applyAll = strings.tipped(MImGui.fitButton(strings.label(APPLY_ALL)), APPLY_ALL)
    MImGui.sameLineIfFits(MImGui.buttonWidth(strings.label(REVERT_ALL)))
    val revertAll = strings.tipped(MImGui.fitButton(strings.label(REVERT_ALL)), REVERT_ALL)
    ImGui.endDisabled()
    if (asset != null && applyAll) PrefabOverrideEdits.apply(owner, state.rows.map { it.key }, asset)
    if (asset != null && revertAll) PrefabOverrideEdits.revert(owner, null, asset)

    state.rows.forEach { row ->
        MImGui.row(row.label, row.key) {
            ImGui.beginGroup()
            ImGui.beginDisabled(asset == null)
            val applied = strings.tipped(MImGui.fitButton(strings.label(APPLY)), APPLY)
            MImGui.sameLineIfFits(MImGui.buttonWidth(strings.label(REVERT)))
            val clicked = strings.tipped(MImGui.fitButton(strings.label(REVERT)), REVERT)
            ImGui.endDisabled()
            if (applied && asset != null) {
                PrefabOverrideEdits.apply(owner, listOf(row.key), asset)
            }
            if (clicked && asset != null) {
                PrefabOverrideEdits.revert(owner, listOf(row.key), asset)
            }
            MImGui.sameLineIfFits(ImGui.calcTextSize(row.value).x)
            wrapped { ImGui.textDisabled(row.value) }
            ImGui.endGroup()
        }
    }
}

private fun wrapped(text: () -> Unit) {
    ImGui.pushTextWrapPos(0f)
    text()
    ImGui.popTextWrapPos()
}

class PrefabOverridesView(
    private val projectRoot: (Serializer) -> File? = { it.assetPaths.projectRoot },
    private val clock: () -> Long = { CommandClock.value },
) {
    class Row(val key: String, val label: String, val value: String)
    class State(val asset: PrefabAsset?, val rows: List<Row>)

    private var library: PrefabLibrary? = null
    private var service: PrefabService? = null
    private var librarySerializer: Serializer? = null
    private var cachedOwner: GameObject? = null
    private var cachedMarker: PrefabInstance? = null
    private var cachedFor: List<Any?>? = null
    private var cached = State(null, emptyList())

    fun state(serializer: Serializer, owner: GameObject, marker: PrefabInstance): State {
        val root = projectRoot(serializer)
        val key = listOf(marker.prefabId, root, clock(), EcsChanges.version)
        if (owner === cachedOwner && marker === cachedMarker && key == cachedFor && serializer === librarySerializer) return cached
        if (serializer !== librarySerializer) {
            library = PrefabLibrary(serializer)
            service = PrefabService(serializer)
            librarySerializer = serializer
        }
        val asset = library!!.find(root, marker.prefabId)
        val overrides = if (asset != null) service!!.liveOverrides(owner, asset) else marker.overrides
        cached = State(asset, overrides.map { (k, v) -> Row(k, PrefabOverrideKey.label(k), shorten(v.toString())) })
        cachedOwner = owner
        cachedMarker = marker
        cachedFor = key
        return cached
    }

    private fun shorten(text: String) = if (text.length <= MAX_VALUE) text else text.take(MAX_VALUE - 1) + "…"
}

private const val MAX_VALUE = 48

private val overridesView = PrefabOverridesView()

internal object PrefabOverrideEdits {
    fun apply(instance: GameObject, keys: List<String>, asset: PrefabAsset) =
        EditorViews.run(PrefabOps.applyOverrides, PrefabOps.Overrides(ComponentOps.LiveOwner(instance), keys, asset))

    fun revert(instance: GameObject, keys: List<String>?, asset: PrefabAsset) =
        EditorViews.run(PrefabOps.revertOverrides, PrefabOps.Overrides(ComponentOps.LiveOwner(instance), keys, asset))
}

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
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabLibrary
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import imgui.ImGui
import java.io.File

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
    ImGui.beginDisabled(asset == null || state.rows.all { PrefabOps.isInstancesOwn(it.key) })
    val applyAll = strings.tipped(MImGui.fitButton(strings.label(APPLY_ALL)), APPLY_ALL)
    MImGui.sameLineIfFits(MImGui.buttonWidth(strings.label(REVERT_ALL)))
    val revertAll = strings.tipped(MImGui.fitButton(strings.label(REVERT_ALL)), REVERT_ALL)
    ImGui.endDisabled()
    if (asset != null && applyAll) PrefabOverrideEdits.apply(owner, null, asset)
    if (asset != null && revertAll) PrefabOverrideEdits.revert(owner, null, asset)

    state.rows.forEach { row ->
        MImGui.nextLabelShares(Int.MAX_VALUE)
        MImGui.row(InspectorLabels.override(strings, row.key, row.label), row.key) {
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
            val shown = shownValue(strings, row)
            MImGui.sameLineIfFits(ImGui.calcTextSize(shown).x)
            wrapped { ImGui.textDisabled(shown) }
            ImGui.endGroup()
        }
    }
}

private fun shownValue(strings: StringManager, row: PrefabOverridesView.Row): String = when (row.change) {
    PrefabOverrideKey.Change.VALUE -> row.value
    PrefabOverrideKey.Change.ADDED -> strings.getString("inspector.prefab.added")
    PrefabOverrideKey.Change.REMOVED -> strings.getString("inspector.prefab.removed")
    PrefabOverrideKey.Change.REORDERED -> strings.getString("inspector.prefab.reordered")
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
    class Row(val key: String, val label: String, val value: String) {
        val change = PrefabOverrideKey.changeOf(key)
    }

    class State(val asset: PrefabAsset?, val rows: List<Row>)

    private class Readers(val serializer: Serializer) {
        val library = PrefabLibrary(serializer)
        val service = PrefabService(serializer)
    }

    private var lastReaders: Readers? = null
    private var cachedOwner: GameObject? = null
    private var cachedMarker: PrefabInstance? = null
    private var cachedFor: List<Any?>? = null
    private var cached = State(null, emptyList())

    fun state(serializer: Serializer, owner: GameObject, marker: PrefabInstance): State {
        val root = projectRoot(serializer)
        val key = listOf(marker.prefabId, root, clock(), EcsChanges.version)
        val known = lastReaders?.takeIf { it.serializer === serializer }
        val sameObject = owner === cachedOwner && marker === cachedMarker
        if (known != null && sameObject && key == cachedFor) return cached
        val readers = known ?: Readers(serializer).also { lastReaders = it }
        val asset = readers.library.find(root, marker.prefabId)
        val overrides = if (asset != null) readers.service.liveOverrides(owner, asset) else marker.overrides
        val rows = overrides.map { (k, v) -> Row(k, PrefabOverrideKey.label(k, v), shorten(InspectorLabels.json(v))) }
        cached = State(asset, rows)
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
    fun apply(instance: GameObject, keys: List<String>?, asset: PrefabAsset) =
        EditorViews.run(PrefabOps.applyOverrides, PrefabOps.Overrides(ComponentOps.LiveOwner(instance), keys, asset))

    fun revert(instance: GameObject, keys: List<String>?, asset: PrefabAsset) =
        EditorViews.run(PrefabOps.revertOverrides, PrefabOps.Overrides(ComponentOps.LiveOwner(instance), keys, asset))
}

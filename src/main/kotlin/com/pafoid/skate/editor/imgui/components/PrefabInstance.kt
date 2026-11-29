package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.PrefabAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.systems.CommandClock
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
 * The prefab instance inspector (ECS-28): the prefab id, then the properties this object changes from its prefab
 * (`overrides`), each with a Revert button that sets it back to the prefab's value through an undoable command.
 */
fun PrefabInstance.imgui(engine: Engine) {
    reflectedImgui(engine, skip = setOf("overrides"))
    val owner = gameObject ?: return
    val strings = engine.stringManager
    val state = PrefabOverridesView.shared.state(engine.serializer, owner, this)

    MImGui.labeledSeparator(strings.getString("component.PrefabInstance.overrides"))
    Tooltips.showIfPresent(strings, "component.PrefabInstance.overrides.tooltip")
    if (state.asset == null) MImGui.warningText(strings.getString("inspector.prefab.missing", prefabId))
    if (state.rows.isEmpty()) {
        MImGui.textDisabled(strings.getString("inspector.prefab.overrides.none"))
        return
    }
    val revert = strings.getString("inspector.prefab.revert")
    state.rows.forEach { row ->
        MImGui.row(row.label, row.key) {
            ImGui.beginDisabled(state.asset == null)
            val clicked = MImGui.fitButton("$revert##revert")
            ImGui.endDisabled()
            Tooltips.show(strings, "inspector.prefab.revert.tooltip")
            if (clicked && state.asset != null) {
                engine.eventSystem.publish(PrefabAction.RevertOverride(owner, row.key, state.asset))
            }
            ImGui.sameLine()
            ImGui.textDisabled(row.value)
        }
    }
}

/**
 * What the overrides list shows, free of ImGui so it can be tested. The prefab is looked up in the open project
 * ([PrefabLibrary]); found, the rows are the instance's live changes ([PrefabService.liveOverrides]), so an edit
 * made in the inspector appears as soon as its command ran; not found, the stored overrides show and cannot be
 * reverted. Diffing encodes the whole instance, so the result is kept until a command runs, the ECS structure
 * changes or another instance is shown.
 */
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

    companion object {
        private const val MAX_VALUE = 48

        /** The view the editor's inspector uses. */
        val shared = PrefabOverridesView()
    }
}

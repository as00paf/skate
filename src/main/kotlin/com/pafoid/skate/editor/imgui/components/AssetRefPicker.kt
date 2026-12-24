package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.ui.windows.assetBrowser.AssetBrowserListing
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.audio.WeaponSounds
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImString

/**
 * The picker half of an asset reference: a combo listing the project's and the engine defaults' files of one
 * [AssetFolder] with a filter box, a drop target for files dragged from the Asset Browser or Project window, and the
 * "file not found" flag.
 */
object AssetRefPicker {
    private const val CACHE_MS = 2000L

    private val listing = AssetBrowserListing()
    private val cache = HashMap<AssetFolder, Pair<Long, List<String>>>()
    private val filters = HashMap<String, ImString>()

    private fun candidates(engine: Engine, kind: AssetFolder): List<String> {
        val now = System.currentTimeMillis()
        cache[kind]?.takeIf { now - it.first < CACHE_MS }?.let { return it.second }
        val list = AssetRefs.candidates(listing, engine.assetsManager.paths.projectRoot, kind)
        cache[kind] = now to list
        return list
    }

    /** Draws the combo on the current line; [id] must be unique in the window. */
    fun combo(engine: Engine, id: String, current: String?, kind: AssetFolder, onPick: (String?) -> Unit) =
        combo(engine, id, current, kind, { true }, onPick)

    fun combo(engine: Engine, id: String, current: String?, kind: AssetFolder, accept: (String) -> Boolean, onPick: (String?) -> Unit) {
        val strings = engine.stringManager
        ImGui.setNextItemWidth(-1f)
        if (!ImGui.beginCombo("##pick.$id", strings.getString("inspector.asset_ref.pick"))) return
        val filter = filters.getOrPut(id) { ImString(64) }
        ImGui.setNextItemWidth(-1f)
        ImGui.inputTextWithHint("##filter.$id", strings.getString("inspector.asset_ref.filter"), filter)
        if (ImGui.selectable("${strings.getString("inspector.asset_ref.none")}##none.$id", current.isNullOrEmpty())) onPick(null)
        val all = candidates(engine, kind).filter(accept)
        if (all.isEmpty()) ImGui.textDisabled(strings.getString("inspector.asset_ref.empty", kind.dirName))
        AssetRefs.filter(all, filter.get()).forEach { path ->
            if (ImGui.selectable("$path##$id.$path", path == current)) onPick(path)
        }
        ImGui.endCombo()
    }

    fun dropTarget(kind: AssetFolder, onPick: (String) -> Unit) = dropTarget(kind, { true }, onPick)

    fun dropTarget(kind: AssetFolder, accept: (String) -> Boolean, onPick: (String) -> Unit) {
        if (!ImGui.beginDragDropTarget()) return
        for (payload in AssetRefs.DROP_PAYLOADS) {
            val path = ImGui.acceptDragDropPayload<String>(payload) ?: continue
            AssetRefs.dropValue(kind, path)?.takeIf(accept)?.let(onPick)
        }
        ImGui.endDragDropTarget()
    }

    fun dropTarget(payloads: List<String>, accept: (String) -> Boolean, onPick: (String) -> Unit) {
        if (!ImGui.beginDragDropTarget()) return
        for (payload in payloads) {
            val path = ImGui.acceptDragDropPayload<String>(payload) ?: continue
            path.takeIf(accept)?.let(onPick)
        }
        ImGui.endDragDropTarget()
    }

    fun flag(engine: Engine, current: String?, kind: AssetFolder) {
        if (current.isNullOrEmpty()) return
        val message = problem(engine.stringManager, engine.assetsManager.paths, current, kind) ?: return
        ImGui.pushTextWrapPos(0f)
        ImGui.textColored(1f, 0.6f, 0.2f, 1f, message)
        UiProbe.item("asset_ref.problem", message)
        ImGui.popTextWrapPos()
    }

    internal fun problem(strings: StringManager, paths: AssetPaths, value: String, kind: AssetFolder): String? {
        val path = GuidAssetValues.shown(paths, value)
        return when {
            kind == AssetFolder.SOUNDS && WeaponSounds.isMuted(path) -> null
            AssetId.parseOrNull(path) != null -> strings.getString("inspector.asset_ref.missing_guid", path)
            !AssetRefs.exists(paths, path) -> strings.getString("inspector.asset_ref.missing", path)
            !AssetRefs.accepts(kind, path) -> strings.getString("inspector.asset_ref.wrong_kind", kind.dirName, path)
            else -> null
        }
    }
}

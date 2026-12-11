package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.vegetation.FoliageType
import imgui.ImGui
import java.io.File

/**
 * The picker of a `.skfoliage` reference (a Foliage layer's type, a terrain scatter rule's foliage type): the built-in
 * grass and the project's `.skfoliage` files, with a drop target for files dragged from the Asset Browser or Project
 * window.
 */
object FoliageTypePicker {
    private const val CACHE_MS = 2000L

    internal var probe: ((id: String, value: String, set: (String) -> Unit) -> Unit)? = null
    private var cache: Triple<File?, Long, List<String>>? = null

    fun accepts(path: String): Boolean =
        path == FoliageType.DEFAULT_GRASS_ID || path.lowercase().endsWith(".${FoliageType.EXTENSION}")

    fun projectFiles(projectRoot: File?): List<String> {
        val root = projectRoot ?: return emptyList()
        val assets = ProjectLayout.assetsDir(root).takeIf { it.isDirectory } ?: return emptyList()
        return assets.walkTopDown()
            .filter { it.isFile && it.extension.equals(FoliageType.EXTENSION, ignoreCase = true) }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sorted()
            .toList()
    }

    fun candidates(projectRoot: File?): List<String> = listOf(FoliageType.DEFAULT_GRASS_ID) + projectFiles(projectRoot)

    private fun cachedCandidates(projectRoot: File?): List<String> {
        val now = System.currentTimeMillis()
        cache?.takeIf { it.first == projectRoot && now - it.second < CACHE_MS }?.let { return it.third }
        return candidates(projectRoot).also { cache = Triple(projectRoot, now, it) }
    }

    fun displayName(engine: Engine, value: String, blankIsGrass: Boolean): String = when {
        value == FoliageType.DEFAULT_GRASS_ID || (value.isBlank() && blankIsGrass) -> engine.stringManager.getString("component.FoliageLayer.foliageType.grass")
        value.isBlank() -> engine.stringManager.getString("inspector.asset_ref.none")
        else -> File(value).nameWithoutExtension
    }

    fun missing(engine: Engine, value: String): Boolean =
        value.isNotBlank() && value != FoliageType.DEFAULT_GRASS_ID && !AssetRefs.exists(engine.assetsManager.paths, value)

    fun combo(engine: Engine, id: String, value: String, allowNone: Boolean, set: (String) -> Unit) {
        probe?.invoke(id, value, set)
        val strings = engine.stringManager
        val preview = displayName(engine, value, blankIsGrass = !allowNone)
        ImGui.setNextItemWidth(-1f)
        val width = ImGui.calcItemWidth() - ImGui.getFrameHeight() - ImGui.getStyle().framePaddingX * 2f
        if (ImGui.beginCombo("##foliage.$id", InspectorLayout.fit(preview, width) { ImGui.calcTextSize(it).x })) {
            if (allowNone && ImGui.selectable("${strings.getString("inspector.asset_ref.none")}##none", value.isBlank())) set("")
            val all = cachedCandidates(engine.assetsManager.paths.projectRoot)
            all.forEach { path ->
                val selected = path == value || (!allowNone && value.isBlank() && path == FoliageType.DEFAULT_GRASS_ID)
                val label = if (path == FoliageType.DEFAULT_GRASS_ID) displayName(engine, path, true) else path
                if (ImGui.selectable("$label##$path", selected)) set(path)
            }
            if (all.size == 1) {
                ImGui.pushTextWrapPos(0f)
                ImGui.textDisabled(strings.getString("component.FoliageLayer.foliageType.empty"))
                ImGui.popTextWrapPos()
            }
            ImGui.endCombo()
        }
        AssetRefPicker.dropTarget(AssetRefs.DROP_PAYLOADS, ::accepts) { set(it) }
    }

    fun flag(engine: Engine, value: String) {
        if (!missing(engine, value)) return
        ImGui.pushTextWrapPos(0f)
        ImGui.textColored(1f, 0.6f, 0.2f, 1f, engine.stringManager.getString("inspector.asset_ref.missing", value))
        ImGui.popTextWrapPos()
    }
}

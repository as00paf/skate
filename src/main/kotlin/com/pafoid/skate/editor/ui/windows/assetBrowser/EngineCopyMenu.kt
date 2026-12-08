package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.events.EngineAssetAction
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import java.io.File

/**
 * EDT-93 (AST-26 §8): the engine-default entries of every Asset Browser tab's context menu. An engine default that is
 * not copied offers Copy into Project; a copy that differs from the engine's file (edited, or the engine changed)
 * offers Replace with Engine Version. Both are undoable [EngineAssetAction]s.
 */
object EngineCopyMenu {
    enum class Offer { NONE, COPY, REPLACE }

    fun offer(entry: BrowserEntry): Offer = when {
        entry.isEngineOnly && entry.reference != null -> Offer.COPY
        EngineBadge.ENGINE_COPY in entry.badges &&
            (EngineBadge.MODIFIED in entry.badges || EngineBadge.UPDATE_AVAILABLE in entry.badges) -> Offer.REPLACE
        else -> Offer.NONE
    }

    /**
     * The unchanged copies whose engine file is newer: what the banner's Update replaces (AST-26 §4.5). Modified
     * copies are never in it (they are replaced one by one, on purpose), nor shaders (they follow the engine).
     */
    fun updatable(entries: Collection<BrowserEntry>): List<File> = entries
        .filter {
            EngineBadge.ENGINE_COPY in it.badges && EngineBadge.UPDATE_AVAILABLE in it.badges &&
                EngineBadge.MODIFIED !in it.badges && it.folder != AssetFolder.SHADERS
        }
        .map { it.file }.distinct()

    /** Draws the entry's item (after a separator) inside an open context menu; nothing when it has none. */
    fun items(strings: StringManager, eventSystem: EventSystem?, entry: BrowserEntry) {
        if (eventSystem == null) return
        when (offer(entry)) {
            Offer.NONE -> Unit
            Offer.COPY -> {
                ImGui.separator()
                if (strings.tipped(ImGui.menuItem("${Icons.COPY} ${strings.getString("context.asset_browser.copy_into_project")}"), "context.asset_browser.copy_into_project")) {
                    eventSystem.publish(EngineAssetAction.CopyIntoProject(entry.reference!!))
                }
            }
            Offer.REPLACE -> {
                ImGui.separator()
                // A modified copy says what is lost (until undo): the user's edits
                val tooltip = if (EngineBadge.MODIFIED in entry.badges) "context.asset_browser.replace_with_engine.modified_tooltip" else "context.asset_browser.replace_with_engine.tooltip"
                if (strings.tippedWith(ImGui.menuItem("${Icons.UNDO} ${strings.getString("context.asset_browser.replace_with_engine")}"), tooltip)) {
                    eventSystem.publish(EngineAssetAction.ReplaceWithEngine(listOf(entry.file)))
                }
            }
        }
    }
}

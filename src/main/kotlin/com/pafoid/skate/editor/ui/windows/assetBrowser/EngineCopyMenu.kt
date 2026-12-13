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

object EngineCopyMenu {
    enum class Offer { NONE, COPY, REPLACE }

    fun offer(entry: BrowserEntry): Offer = when {
        entry.isEngineOnly && entry.reference != null -> Offer.COPY
        EngineBadge.ENGINE_COPY in entry.badges &&
            (EngineBadge.MODIFIED in entry.badges || EngineBadge.UPDATE_AVAILABLE in entry.badges) -> Offer.REPLACE
        else -> Offer.NONE
    }

    fun updatable(entries: Collection<BrowserEntry>): List<File> = entries
        .filter {
            EngineBadge.ENGINE_COPY in it.badges && EngineBadge.UPDATE_AVAILABLE in it.badges &&
                EngineBadge.MODIFIED !in it.badges && it.folder != AssetFolder.SHADERS
        }
        .map { it.file }.distinct()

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

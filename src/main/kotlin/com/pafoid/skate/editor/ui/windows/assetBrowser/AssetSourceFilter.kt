package com.pafoid.skate.editor.ui.windows.assetBrowser

enum class AssetSource(val labelKey: String) {
    PROJECT("lbl.asset_browser.source.project"),
    ENGINE("lbl.asset_browser.source.engine");

    val tooltipKey: String get() = "$labelKey.tooltip"
}

/** What the Asset Browser's Project / Engine switch shows; shared by the window and its tabs. */
class AssetSourceState {
    @Volatile
    var source: AssetSource = AssetSource.PROJECT
}

object AssetSourceFilter {
    /**
     * Project: the project's own files, engine copies included. Engine: every engine default, copied or not. With no
     * project open there is only the engine's folder, so nothing is filtered.
     */
    fun apply(entries: List<BrowserEntry>, source: AssetSource, hasProject: Boolean): List<BrowserEntry> = when {
        !hasProject -> entries
        source == AssetSource.PROJECT -> entries.filterNot { it.isEngineOnly }
        else -> entries.filter { it.reference != null }
    }
}

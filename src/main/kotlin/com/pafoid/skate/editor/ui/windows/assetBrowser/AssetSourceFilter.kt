package com.pafoid.skate.editor.ui.windows.assetBrowser

enum class AssetSource(val labelKey: String) {
    PROJECT("lbl.asset_browser.source.project"),
    ENGINE("lbl.asset_browser.source.engine");

    val tooltipKey: String get() = "$labelKey.tooltip"
}

class AssetSourceState {
    @Volatile
    var source: AssetSource = AssetSource.PROJECT
}

object AssetSourceFilter {
    fun apply(entries: List<BrowserEntry>, source: AssetSource, hasProject: Boolean): List<BrowserEntry> = when {
        !hasProject -> entries
        source == AssetSource.PROJECT -> entries.filterNot { it.isEngineOnly }
        else -> entries.filter { it.reference != null }
    }
}

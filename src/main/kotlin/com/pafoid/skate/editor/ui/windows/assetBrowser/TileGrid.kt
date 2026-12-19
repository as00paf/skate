package com.pafoid.skate.editor.ui.windows.assetBrowser

import kotlin.math.max

object TileGrid {
    fun columns(available: Float, cell: Float): Int = max(1, (available / cell).toInt())
}

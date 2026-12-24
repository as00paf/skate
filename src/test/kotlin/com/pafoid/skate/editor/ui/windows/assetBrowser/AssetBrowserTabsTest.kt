package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.project.AssetFolder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AssetBrowserTabsTest {

    @Test
    fun EveryTypeFolder_HasATab_InFolderOrder() {
        assertEquals(AssetFolder.entries, AssetBrowserTabs.ORDER)
    }
}

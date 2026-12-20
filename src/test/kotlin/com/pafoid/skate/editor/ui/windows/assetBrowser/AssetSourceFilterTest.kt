package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.project.AssetFolder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class AssetSourceFilterTest {
    private val own = BrowserEntry(File("own.glb"), AssetFolder.MODELS)
    private val copy = BrowserEntry(
        File("copy.glb"), AssetFolder.MODELS, listOf(EngineBadge.ENGINE_COPY), "engine:Models/copy.glb",
    )
    private val engineOnly = BrowserEntry(
        File("engine.glb"), AssetFolder.MODELS, listOf(EngineBadge.ENGINE), "engine:Models/engine.glb",
    )
    private val all = listOf(own, copy, engineOnly)

    @Test
    fun AssetSourceFilter_ProjectKeepsOwnFilesAndCopies() {
        assertEquals(listOf(own, copy), AssetSourceFilter.apply(all, AssetSource.PROJECT, hasProject = true))
    }

    @Test
    fun AssetSourceFilter_EngineKeepsEveryEngineDefault() {
        assertEquals(listOf(copy, engineOnly), AssetSourceFilter.apply(all, AssetSource.ENGINE, hasProject = true))
    }

    @Test
    fun AssetSourceFilter_WithoutProjectShowsEverything() {
        assertEquals(all, AssetSourceFilter.apply(all, AssetSource.ENGINE, hasProject = false))
    }
}

package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.core.Engine
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ModelThumbnailsTest {
    @TempDir
    lateinit var project: File

    @Test
    fun DeletedModel_StillListed_IsNotAskedFor() {
        val assets = mockk<AssetsManager>(relaxed = true) { every { paths.projectRoot } returns project }
        val engine = mockk<Engine>(relaxed = true) { every { assetsManager } returns assets }
        val thumbnails = ModelThumbnails(engine)
        val deleted = File(project, "Assets/Models/chair.glb")

        thumbnails.beginFrame()
        assertNull(thumbnails.get(deleted))

        verify(exactly = 0) { assets.requestModel(any()) }
        assertFalse(thumbnails.hasFailed(deleted))
    }
}

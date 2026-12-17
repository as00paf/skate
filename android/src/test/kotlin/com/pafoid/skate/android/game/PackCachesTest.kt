package com.pafoid.skate.android.game

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PackCachesTest {
    private val root = Files.createTempDirectory("pack-caches").toFile()

    @After
    fun tearDown() {
        PackCaches.clear()
        root.deleteRecursively()
    }

    /** ProjectSurfaces keeps its last source (a pack's resolver in a game) until it is cleared, and with it the game. */
    @Test
    fun clear_forgetsTheSurfacesSource() {
        val paths = AssetPaths().apply { projectRoot = root }
        assertTrue("a new source loads", ProjectSurfaces.sync(paths))
        assertFalse("the same source is kept", ProjectSurfaces.sync(paths))

        PackCaches.clear()

        assertTrue("the source was forgotten: it loads again", ProjectSurfaces.sync(paths))
    }
}

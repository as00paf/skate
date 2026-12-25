package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.lwjgl.system.MemoryUtil
import java.io.File

class ModelThumbnailDiskCacheTest {
    @TempDir
    lateinit var dir: File

    private fun model(text: String = "mesh") = File(dir, "Car.glb").apply { writeText(text) }

    private val car by lazy { model() }

    private fun cache() = ModelThumbnailDiskCache(File(dir, "cache"))

    @Test
    fun ModelThumbnailCache_StoredThumbnailIsFoundAgain() {
        val cache = cache()
        val pixels = MemoryUtil.memAlloc(2 * 2 * 4)
        repeat(16) { pixels.put(it, 200.toByte()) }
        assertNull(cache.cached(car))
        assertTrue(cache.store(cache.fileFor(car), pixels, 2, 2))
        MemoryUtil.memFree(pixels)
        assertEquals(cache.fileFor(car), cache.cached(car))
        assertEquals(0, File(dir, "cache").listFiles { f -> f.name.endsWith(".tmp") }.orFail().size)
    }

    @Test
    fun ModelThumbnailCache_ChangedModelGetsANewFile() {
        val cache = cache()
        val before = cache.fileFor(model("a"))
        val after = cache.fileFor(model("a longer mesh"))
        assertNotEquals(before, after)
    }

    @Test
    fun ModelThumbnailCache_FlipRowsReversesRowOrder() {
        val src = MemoryUtil.memAlloc(2 * 2 * 4)
        for (i in 0 until 8) src.put(i, 1)
        for (i in 8 until 16) src.put(i, 2)
        val out = ModelThumbnailDiskCache.flipRows(src, 2, 2)
        assertEquals(2, out.get(0).toInt())
        assertEquals(1, out.get(8).toInt())
        MemoryUtil.memFree(src)
        MemoryUtil.memFree(out)
    }
}

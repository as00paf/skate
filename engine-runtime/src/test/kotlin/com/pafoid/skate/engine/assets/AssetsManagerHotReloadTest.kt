package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.loading.AssetCodec
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.utils.Atlas
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AssetsManagerHotReloadTest {
    @TempDir
    lateinit var folder: File

    private val codec = mockk<AssetCodec>(relaxed = true) { every { uploadTexture(any()) } answers { Texture() } }
    private val assets = AssetsManager(Serializer(AssetPaths()), mockk(relaxed = true), codec)

    private fun reloadedAfterAnEdit(): List<String> {
        val file = File(folder, "suit.png").apply { writeText("one") }
        assets.getTexture(file.path)
        var now = System.nanoTime()
        fun poll(): List<String> {
            now += 1_000_000_000
            return assets.pollHotReload(nowNanos = now)
        }
        val before = poll()
        file.writeText("a longer one")
        return before + poll() + poll()
    }

    @Test
    fun `HotReload reloads an edited texture of a project`() {
        assertEquals(listOf(File(folder, "suit.png").absolutePath), reloadedAfterAnEdit())
    }

    @Test
    fun `HotReload does not look at the loaded files of an exported game`() {
        assets.initAssetsResolver(Atlas(), ByteArrayPackSource(ByteArray(0)), 0)

        assertEquals(emptyList<String>(), reloadedAfterAnEdit())
    }
}

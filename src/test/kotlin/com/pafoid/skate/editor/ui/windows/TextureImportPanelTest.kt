package com.pafoid.skate.editor.ui.windows

import com.pafoid.skate.engine.assets.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.ProjectLayout
import com.pafoid.skate.engine.assets.TextureFilter
import com.pafoid.skate.engine.assets.TextureImportSettings
import com.pafoid.skate.engine.assets.TextureWrap
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.Wrap
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** AST-45: the texture section of the Properties window, from Apply to the texture on screen. */
class TextureImportPanelTest {
    @TempDir
    lateinit var dir: File

    private val previous = RhiContext.device
    private val device = FakeRhiDevice()
    private val jobs by lazy { JobSystem() }
    private val pixelArt = TextureImportSettings(filter = TextureFilter.POINT, mipmaps = false, wrap = TextureWrap.CLAMP)

    @BeforeEach
    fun setUp() { RhiContext.device = device }

    @AfterEach
    fun tearDown() {
        RhiContext.device = previous
        jobs.destroy()
    }

    private fun projectTexture(): File {
        val project = File(dir, "Game").also { ProjectLayout.create(it) }
        return File(ProjectLayout.assetsDir(project), "Textures/grid.png").apply {
            parentFile.mkdirs()
            File("src/main/resources/textures/lightbulb.png").copyTo(this)
        }
    }

    @Test
    fun Apply_SavesTheSidecarAndTheLoadedTextureUsesTheSettings() {
        // The editor path: the texture is on screen (loaded through AssetsManager with async loading), the user
        // selects it in the Project window, changes the settings and presses Apply.
        val png = projectTexture()
        val registry = AssetRegistry(png.parentFile.parentFile.parentFile)
        val assets = AssetsManager(Serializer(), LoggerService()).apply { attachAsyncLoading(jobs, null) }
        val texture = assets.getTexture(png.absolutePath)
        assertEquals(Filter.LINEAR_MIPMAP_LINEAR, texture.rhi!!.sampler.minFilter)

        val panel = TextureImportPanel(mockk(relaxed = true)) { file, value -> applyTextureImportSettings(registry, assets::reimportTexture, file, value) }
        panel.editing.show(png, TextureImportSettings.read(png))
        panel.editing.value = pixelArt
        assertTrue(panel.apply(png))

        assertEquals(pixelArt, TextureImportSettings.read(png))
        assertNotNull(AssetMeta.read(png)!!.guid)
        val deadline = System.currentTimeMillis() + 10_000
        while (texture.rhi!!.sampler.minFilter != Filter.NEAREST && System.currentTimeMillis() < deadline) {
            jobs.update()
            Thread.sleep(5)
        }
        val rhi = texture.rhi!!
        assertSame(texture, assets.getTexture(png.absolutePath), "the same object: every material sees the change")
        assertEquals(Filter.NEAREST, rhi.sampler.minFilter)
        assertEquals(Filter.NEAREST, rhi.sampler.magFilter)
        assertEquals(Wrap.CLAMP_TO_EDGE, rhi.sampler.wrap)
        assertEquals(1, rhi.desc.mipLevels)
        assertFalse(panel.editing.dirty)
    }

    @Test
    fun Apply_WithoutAProjectSavesNothing() {
        val png = projectTexture()
        var reimported = false
        val panel = TextureImportPanel(mockk(relaxed = true)) { file, value -> applyTextureImportSettings(null, { reimported = true; true }, file, value) }
        panel.editing.show(png, TextureImportSettings())
        panel.editing.value = pixelArt

        assertFalse(panel.apply(png))
        assertFalse(reimported)
        assertTrue(panel.editing.dirty, "the edit is kept")
    }

    @Test
    fun Reimport_OfATextureNotLoadedDoesNothing() {
        val assets = AssetsManager(Serializer(), LoggerService())
        assertFalse(assets.reimportTexture(File(dir, "never-loaded.png")))
    }

    @Test
    fun Draft_KeepsAnEditUntilApplyOrRevert() {
        val draft = TextureSettingsDraft()
        val png = File(dir, "a.png")
        draft.show(png, TextureImportSettings())
        draft.value = pixelArt
        draft.show(png, TextureImportSettings(wrap = TextureWrap.CLAMP)) // a sidecar change does not overwrite the edit
        assertEquals(pixelArt, draft.value)
        draft.revert()
        assertEquals(TextureImportSettings(), draft.value)
        draft.show(File(dir, "b.png"), pixelArt)
        assertEquals(pixelArt, draft.value)
    }

    @Test
    fun Handles_ImageFilesOnly() {
        val panel = TextureImportPanel(mockk(relaxed = true)) { _, _ -> true }
        assertTrue(panel.handles(File("a.png")))
        assertFalse(panel.handles(File("a.ogg")))
        assertFalse(panel.handles(File("a.png.meta")))
    }
}

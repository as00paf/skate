package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.CommandNames
import com.pafoid.skate.editor.commands.project.SaveTextureImportSettingsCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.meta.TextureFilter
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.assets.meta.TextureWrap
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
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

    private fun pump(until: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!until() && System.currentTimeMillis() < deadline) {
            jobs.update()
            Thread.sleep(5)
        }
    }

    @Test
    fun Apply_SavesTheSidecarAndTheLoadedTextureUsesTheSettings_UndoAndRedoPutThemBackAndForth() {
        // The editor path: the texture is on screen (loaded through AssetsManager with async loading), the user
        // selects it in the Project window, changes the settings, presses Apply, then Ctrl+Z / Ctrl+Y.
        val png = projectTexture()
        val registry = AssetRegistry(png.parentFile.parentFile.parentFile)
        val assets = AssetsManager(Serializer(), LoggerService()).apply { attachAsyncLoading(jobs, null) }
        val texture = assets.getTexture(png.absolutePath)
        assertEquals(Filter.LINEAR_MIPMAP_LINEAR, texture.rhi!!.sampler.minFilter)
        val history = UndoRedoManager(EventSystem(), LoggerService())
        val panel = TextureImportPanel(mockk(relaxed = true), history::executeCommand) { file, value ->
            SaveTextureImportSettingsCommand(file, value, registry, assets::reimportTexture)
        }

        panel.editing.show(png, TextureImportSettings.read(png))
        panel.editing.value = pixelArt
        assertTrue(panel.apply(png))

        assertEquals(pixelArt, TextureImportSettings.read(png))
        val guid = AssetMeta.read(png)!!.guid
        pump { texture.rhi!!.sampler.minFilter == Filter.NEAREST }
        assertSame(texture, assets.getTexture(png.absolutePath), "the same object: every material sees the change")
        assertEquals(Filter.NEAREST, texture.rhi!!.sampler.magFilter)
        assertEquals(Wrap.CLAMP_TO_EDGE, texture.rhi!!.sampler.wrap)
        assertEquals(1, texture.rhi!!.desc.mipLevels)
        assertFalse(panel.editing.dirty)
        assertEquals(1, history.getUndoCount())
        assertEquals("command.SaveTextureImportSettingsCommand", CommandNames.key(history.getUndoHistory().single()))

        history.undo()
        assertEquals(TextureImportSettings(), TextureImportSettings.read(png))
        assertEquals(guid, AssetMeta.read(png)!!.guid, "the GUID made on the first Apply stays")
        pump { texture.rhi!!.sampler.minFilter == Filter.LINEAR_MIPMAP_LINEAR }
        assertEquals(Wrap.REPEAT, texture.rhi!!.sampler.wrap)
        assertTrue(texture.rhi!!.desc.mipLevels > 1)

        history.redo()
        assertEquals(pixelArt, TextureImportSettings.read(png))
        pump { texture.rhi!!.sampler.minFilter == Filter.NEAREST }
        assertEquals(Wrap.CLAMP_TO_EDGE, texture.rhi!!.sampler.wrap)
    }

    @Test
    fun Apply_WithoutAProjectSavesNothingAndKeepsNoHistory() {
        val png = projectTexture()
        var reimported = false
        val history = UndoRedoManager(EventSystem(), LoggerService())
        val panel = TextureImportPanel(mockk(relaxed = true), history::executeCommand) { file, value ->
            SaveTextureImportSettingsCommand(file, value, null) { reimported = true; true }
        }
        panel.editing.show(png, TextureImportSettings())
        panel.editing.value = pixelArt

        assertFalse(panel.apply(png))
        assertFalse(reimported)
        assertEquals(0, history.getUndoCount())
        assertTrue(panel.editing.dirty, "the edit is kept")
        assertEquals(null, AssetMeta.read(png))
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
        val panel = TextureImportPanel(mockk(relaxed = true), {}) { file, value -> SaveTextureImportSettingsCommand(file, value, null) { true } }
        assertTrue(panel.handles(File("a.png")))
        assertFalse(panel.handles(File("a.ogg")))
        assertFalse(panel.handles(File("a.png.meta")))
    }
}

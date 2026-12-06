package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.CommandNames
import com.pafoid.skate.editor.commands.project.SaveFontImportSettingsCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.pack.PackedImportSettings
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.ui.FontCharset
import com.pafoid.skate.engine.ui.FontImportSettings
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory
import com.pafoid.skate.engine.ui.fontImportSettingsFrom
import com.pafoid.skate.engine.ui.readFontImportSettings

/** GUI-22: the font import settings section of the Properties window, their sidecar and their effect on the atlas. */
class FontImportPanelTest {

    private val dir = createTempDirectory("gui22").toFile()
    private val font = File(dir, "title.ttf").apply { writeBytes(ByteArray(1)) }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun panel(history: UndoRedoManager, registry: AssetRegistry?) =
        FontImportPanel(mockk(relaxed = true), history::executeCommand) { file, value -> SaveFontImportSettingsCommand(file, value, registry) }

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    @Test
    fun `Apply saves the settings, they survive a reload, and undo and redo take them out and back`() {
        val history = UndoRedoManager(EventSystem(), LoggerService())
        val panel = panel(history, AssetRegistry(dir))
        panel.editing.show(font, readFontImportSettings(font))
        panel.editing.value = FontImportSettings(basePx = 64, spread = 12, atlasWidth = 2048, charset = FontCharset.ASCII)
        assertTrue(panel.apply(font))
        assertFalse(panel.editing.dirty)
        assertEquals(FontImportSettings(64, 12, 2048, FontCharset.ASCII), readFontImportSettings(font))
        assertEquals("command.SaveFontImportSettingsCommand", CommandNames.key(history.getUndoHistory().single()))
        val guid = AssetMeta.read(font)!!.guid

        history.undo()
        assertEquals(FontImportSettings(), readFontImportSettings(font))
        assertEquals(guid, AssetMeta.read(font)!!.guid)
        history.redo()
        assertEquals(64, readFontImportSettings(font).basePx)
    }

    @Test
    fun `Apply without a project saves nothing and keeps the edit`() {
        val history = UndoRedoManager(EventSystem(), LoggerService())
        val panel = panel(history, null)
        panel.editing.show(font, FontImportSettings())
        panel.editing.value = FontImportSettings(basePx = 64)
        assertFalse(panel.apply(font))
        assertEquals(0, history.getUndoCount())
        assertTrue(panel.editing.dirty)
        assertNull(AssetMeta.read(font))
    }

    @Test
    fun `out of range and unreadable values fall back, and the panel handles font files only`() {
        assertEquals(FontImportSettings(128, 2, 4096), FontImportSettings(basePx = 999, spread = 0, atlasWidth = 9000).sanitized())
        assertEquals(FontImportSettings(), fontImportSettingsFrom(mapOf("font.basePx" to "x", "font.charset" to "nope")))
        val panel = panel(UndoRedoManager(EventSystem(), LoggerService()), null)
        assertTrue(panel.handles(font))
        assertTrue(panel.handles(File(dir, "a.OTF")))
        assertFalse(panel.handles(File(dir, "a.png")))
    }

    @Test
    fun `the settings change the atlas the font gets`() {
        val base = FontAtlasInfo.of(null, FontImportSettings())!!
        val ascii = FontAtlasInfo.of(null, FontImportSettings(charset = FontCharset.ASCII))!!
        val small = FontAtlasInfo.of(null, FontImportSettings(basePx = 24, spread = 4))!!
        assertTrue(ascii.glyphs < base.glyphs)
        assertTrue(small.kilobytes < base.kilobytes)
        assertEquals(2048, FontAtlasInfo.of(null, FontImportSettings(atlasWidth = 2048))!!.width)
        assertNotNull(SdfFont.generate(null, FontImportSettings(basePx = 24, spread = 4, charset = FontCharset.ASCII)).glyphs['A'.code])
    }

    @Test
    fun `an exported game gets non-default font settings only`() {
        val registry = AssetRegistry(dir).also { it.register(font) }
        assertNull(PackedImportSettings.input(font, "Fonts/title.ttf"))
        AssetMeta.write(font, FontImportSettings(basePx = 64).applyTo(AssetMeta.read(font)!!))
        assertNotNull(PackedImportSettings.input(font, "Fonts/title.ttf"))
        assertNotNull(registry)
    }

    @Test
    fun `the command name is translated in English and French`() {
        val command = SaveFontImportSettingsCommand(font, FontImportSettings(), null)
        assertEquals("Font Import Settings", CommandNames.displayName(command, strings("en")))
        assertEquals("Réglages d'import de la police", CommandNames.displayName(command, strings("fr")))
    }
}

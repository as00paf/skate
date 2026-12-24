package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.help.HelpArticleSource
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.strings.StringTables
import imgui.ImFont
import imgui.ImGui
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class EditorFontGlyphsTest {

    @Test
    fun EditorFont_HasEveryCharacterOfTheStringTablesAndTheHelp() {
        val texts = tableTexts() + helpTexts()
        assertTrue(texts.keys.any { it.startsWith("core_fr.properties") })
        assertTrue(texts.keys.any { it.startsWith("help/fr") })
        withFont { font ->
            val missing = texts.mapNotNull { (place, text) ->
                missingCharacters(font, text).takeIf { it.isNotEmpty() }?.let { "$place: ${it.joinToString(" ")}" }
            }
            assertEquals(emptyList<String>(), missing, "shown as question marks: load them in loadFonts")
        }
    }

    @Test
    fun MissingCharacters_NamesTheOnesTheFontLacks() = withFont { font ->
        assertEquals(listOf("滑 (U+6ED1)"), missingCharacters(font, "Œil → 滑 ?\n"))
    }

    private fun withFont(body: (ImFont) -> Unit) = ImGuiTestHarness.use(themes = false) {
        ImGui.newFrame()
        body(ImGui.getFont())
        ImGui.render()
    }

    private fun missingCharacters(font: ImFont, text: String): List<String> =
        text.codePoints().distinct().toArray()
            .filter { !Character.isISOControl(it) && font.findGlyph(it).codepoint != it }
            .map { "${Character.toString(it)} (U+%04X)".format(it) }

    private fun tableTexts(): Map<String, String> =
        listOf(Assets.Strings.EDITOR_STRINGS, Assets.Strings.GAME_STRINGS)
            .flatMap { StringTables.baseTables(File(it)) }
            .flatMap { listOf(it, StringTables.localized(it, "fr")) }
            .flatMap { file -> StringTables.read(file).map { (key, value) -> "${file.name} $key" to value.toString() } }
            .toMap()

    private fun helpTexts(): Map<String, String> {
        val source = HelpArticleSource.default()
        return listOf("en", "fr").flatMap { locale ->
            source.topics(locale).map { "help/$locale/$it" to source.read(locale, it).orEmpty() }
        }.toMap()
    }
}

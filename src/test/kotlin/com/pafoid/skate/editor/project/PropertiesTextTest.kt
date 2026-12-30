package com.pafoid.skate.editor.project

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PropertiesTextTest {
    private val source = "# Texts\r\nhud.score=Score  %s\r\n\r\nhint = one \\\r\n  two\r\n#hint=old\r\nlast=1\r\n"

    @Test
    fun WithEntry_ReplacesOneEntry_AndKeepsTheRestOfTheFile() {
        val changed = source.replace("hint = one \\\r\n  two", "hint=new")
        assertEquals(changed, PropertiesText.withEntry(source, "hint", "new"))
        assertEquals("${source}coins=Coins\r\n", PropertiesText.withEntry(source, "coins", "Coins"))
        assertEquals(source.replace("last=1\r\n", ""), PropertiesText.withEntry(source, "last", null))
        assertEquals("a=1\nb=2\n", PropertiesText.withEntry("a=1", "b", "2"))
    }

    @Test
    fun WithEntry_WritesWhatIsReadBack() {
        val texts = mapOf(
            "plain" to "Pièces",
            "a key:with=marks" to "  C:\\new\ttab\nline #2 = !",
            "#hash" to "ends with \\",
        )
        val written = texts.entries.fold("") { text, (key, value) -> PropertiesText.withEntry(text, key, value) }
        assertEquals(texts, PropertiesText.read(written))
        assertEquals(texts - "#hash", PropertiesText.read(PropertiesText.withEntry(written, "#hash", null)))
    }
}

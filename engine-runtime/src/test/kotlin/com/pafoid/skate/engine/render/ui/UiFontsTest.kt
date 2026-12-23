package com.pafoid.skate.engine.render.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class UiFontsTest {
    private class StubFont : UiFont {
        override fun measure(text: String, size: Float) = 0f
        override fun draw(
            list: UiDrawList, text: String, x: Float, y: Float, size: Float,
            r: Float, g: Float, b: Float, a: Float,
        ) = 0f
    }

    private val loaded = mutableListOf<String?>()
    private val created = mutableListOf<SdfFontData>()
    private val warnings = mutableListOf<String>()
    private val fonts = UiFonts(
        load = { path ->
            loaded += path
            check(path != "gone.ttf") { "file not found" }
            SdfFontData(1, 1, ByteArray(1), emptyMap(), 1f, 1f, 1)
        },
        create = { created += it; StubFont() },
        warn = { warnings += it },
    )

    @Test
    fun UiFonts_AtlasIsLoadedOnceForTheUiAndTheScene() {
        val atlas = fonts.dataFor("a.ttf")
        assertEquals(emptyList<SdfFontData>(), created, "reading an atlas uploads nothing")
        assertSame(fonts.fontFor("a.ttf"), fonts.fontFor("a.ttf"))
        assertSame(atlas, created.single())

        assertSame(fonts.default, fonts.default)
        assertSame(fonts.dataFor(null), created.last())
        assertSame(fonts.dataFor(null), fonts.dataFor(" "))
        assertEquals(listOf("a.ttf", null), loaded)
    }

    @Test
    fun UiFonts_BrokenFontWarnsOnceAndFallsBack() {
        repeat(2) { assertNull(fonts.fontFor("gone.ttf")) }
        assertSame(fonts.dataFor(null), fonts.dataFor("gone.ttf"))
        assertNotNull(fonts.default)
        assertEquals(1, loaded.count { it == "gone.ttf" })
        assertEquals(listOf("UI font gone.ttf failed to load: file not found"), warnings)
    }
}

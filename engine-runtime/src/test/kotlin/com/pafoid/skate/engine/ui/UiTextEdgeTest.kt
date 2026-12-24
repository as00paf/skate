package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.render.text.testFont
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiRect
import com.pafoid.skate.engine.utils.RenderConsts2D.VERTEX_SIZE
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The text is at 100, 50 on a canvas scaled by 2; its font has a spread of 2 for a line height of 20. */
class UiTextEdgeTest {
    private data class Glyph(val x: Float, val y: Float, val red: Float, val alpha: Float, val edge: Float)

    private val font = SdfFont(Texture(100, 50, 1, 4), testFont())
    private val strings = mockk<StringManager>().also { every { it.getString(any()) } answers { firstArg() } }

    private fun draw(text: UITextComponent, opacity: Float = 1f): UiDrawList {
        val canvas = GameObject("Canvas").addComponent(UICanvasComponent()).apply {
            addChild(
                GameObject("Text").addComponent(text)
                    .addComponent(UIElementComponent(opacity = opacity).placed(0f, 0f, 50f, 25f, 100f, 40f)),
            )
        }
        val size = UiScreenSize(3840, 2160)
        UiLayoutSystem(screen = { size }).layoutCanvas(canvas, size)
        val list = UiDrawList()
        UiRenderSystem({ null }, strings, { font }, { null }).draw(list, listOf(canvas))
        return list
    }

    private fun glyphs(list: UiDrawList): List<Glyph> = List(list.quadCount) {
        val v = list.vertexData
        val at = it * 4 * VERTEX_SIZE
        Glyph(v[at], v[at + 1], v[at + 2], v[at + 5], UiDrawList.SDF_MODE + UiDrawList.SDF_EDGE - v[at + 9])
    }

    private fun text(key: String = "a\na") =
        UITextComponent(key, color = Vector4f(1f, 1f, 1f, 1f), fontSize = 20f, alignY = 0f)

    @Test
    fun Text_LaysTheShadowThenTheOutlineOfEveryLineUnderItsLetters() {
        val list = draw(text().apply {
            outlineColor.set(0.5f, 0f, 0f, 1f)
            outlineWidth = 1f
            shadowColor.set(0.25f, 0f, 0f, 0.5f)
            shadowX = 3f
            shadowY = 4f
        })

        val left = 100f - 4f
        val top = 50f - 4f
        val expected = listOf(
            Glyph(left + 6f, top + 8f, 0.25f, 0.5f, 0.25f), Glyph(left + 6f, top + 48f, 0.25f, 0.5f, 0.25f),
            Glyph(left, top, 0.5f, 1f, 0.25f), Glyph(left, top + 40f, 0.5f, 1f, 0.25f),
            Glyph(left, top, 1f, 1f, 0.5f), Glyph(left, top + 40f, 1f, 1f, 0.5f),
        )
        assertEquals(expected, glyphs(list))
        assertEquals(listOf(UiRect(90, 40, 220, 100)), list.batches.map { it.scissor }, "room for the edge, one batch")
    }

    @Test
    fun Text_WithoutOutlineOrShadow_RecordsOnlyItsLetters() {
        val plain = draw(text())
        val off = draw(text().apply {
            outlineWidth = 4f
            outlineColor.w = 0f
            shadowX = 3f
            shadowColor.w = 0f
        })

        assertEquals(2, plain.quadCount)
        assertEquals(UiDrawList.SDF_MODE, plain.vertexData[9])
        assertEquals(listOf(UiRect(100, 50, 200, 80)), plain.batches.map { it.scissor })
        assertEquals(plain.quadCount, off.quadCount)
        assertArrayEquals(plain.vertexData, off.vertexData)
        assertEquals(plain.batches.map { it.scissor }, off.batches.map { it.scissor })
    }

    @Test
    fun Outline_FadesWithTheText_AndStopsBeforeTheEndOfTheGlyphCell() {
        val list = draw(text("a").apply { color.w = 0.5f; outlineWidth = 50f }, opacity = 0.5f)

        assertEquals(listOf(0.25f, 0.25f), glyphs(list).map { it.alpha })
        assertEquals(0.1f, glyphs(list).first().edge, 1e-6f)
    }
}

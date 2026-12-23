package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.render.text.WorldTextBlock
import com.pafoid.skate.engine.render.text.WorldTextLayout
import com.pafoid.skate.engine.render.text.testFont
import com.pafoid.skate.engine.render.ui.GridFont
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.utils.RenderConsts2D.VERTEX_SIZE
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** In the SDF test font at size 20, `a` is 10 wide, `b` and `?` are 20, with 2 of padding around the glyphs. */
class UiMultilineTextTest {

    private data class Line(val text: String, val x: Float, val y: Float, val size: Float)

    private val sdf = SdfFont(Texture(100, 50, 1, 4), testFont())
    private val grid = GridFont(Texture(256, 96, 1, 4), 16, 6)
    private val strings = mockk<StringManager>().also { every { it.getString(any()) } answers { firstArg() } }
    private val lines = mutableListOf<Line>()
    private val recorder = object : UiFont {
        override fun measure(text: String, size: Float) = grid.measure(text, size)
        override fun draw(
            list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float,
        ): Float {
            lines += Line(text, x, y, size)
            return measure(text, size)
        }
    }

    private fun corners(list: UiDrawList): List<Pair<Float, Float>> = List(list.quadCount) {
        val at = it * 4 * VERTEX_SIZE
        list.vertexData[at] to list.vertexData[at + 1]
    }

    private fun draw(widget: Component, height: Float = 100f) {
        lines.clear()
        val canvas = GameObject("Canvas").apply {
            addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
            addChild(
                GameObject("Widget").apply {
                    addComponent(widget)
                    addComponent(UIElementComponent().placed(0f, 0f, 100f, 50f, 200f, height))
                },
            )
        }
        val size = UiScreenSize(1280, 720)
        UiLayoutSystem(screen = { size }).layoutCanvas(canvas, size)
        UiRenderSystem({ null }, strings, { recorder }, { null }).draw(UiDrawList(), listOf(canvas))
    }

    @Test
    fun Font_MeasuresTheWidestLineAndTheHeightOfAllLines() {
        for (text in listOf("a\nbb\na", "a\r\nbb\r\na")) {
            assertEquals(40f, sdf.measure(text, 20f), EPS)
            assertEquals(60f, sdf.height(text, 20f), EPS)
            assertEquals(20f, grid.measure(text, 20f), EPS)
        }
        assertEquals(20f, sdf.height("a", 20f), EPS)
        assertEquals(60f, sdf.height("a\n\nb", 20f), EPS, "an empty line keeps its height")
    }

    @Test
    fun Font_DrawsEachLineBelowTheOther_WithNoGlyphForTheBreak() {
        for (text in listOf("ab\nb", "ab\r\nb")) {
            val list = UiDrawList()
            assertEquals(30f, sdf.draw(list, text, 100f, 50f, 20f), EPS)
            assertEquals(listOf(98f to 48f, 108f to 48f, 98f to 68f), corners(list))

            val cells = UiDrawList()
            assertEquals(20f, grid.draw(cells, text, 100f, 50f, 20f), EPS)
            assertEquals(listOf(100f to 50f, 110f to 50f, 100f to 70f), corners(cells))
        }
    }

    @Test
    fun Text_AlignsEachLineOnItsOwn_AndTheBlockVertically() {
        fun xs(alignX: Float): List<Float> {
            draw(UITextComponent("aaaa\r\nbb\nc", fontSize = 20f, alignX = alignX, alignY = 0.5f))
            assertEquals(listOf("aaaa", "bb", "c"), lines.map { it.text })
            assertEquals(listOf(70f, 90f, 110f), lines.map { it.y })
            return lines.map { it.x }
        }
        assertEquals(listOf(100f, 100f, 100f), xs(0f))
        assertEquals(listOf(180f, 190f, 195f), xs(0.5f))
        assertEquals(listOf(260f, 280f, 290f), xs(1f))

        draw(UITextComponent("a\nb", fontSize = 20f, alignY = 0f))
        assertEquals(listOf(50f, 70f), lines.map { it.y })
        draw(UITextComponent("a\nb", fontSize = 20f, alignY = 1f))
        assertEquals(listOf(110f, 130f), lines.map { it.y })
    }

    @Test
    fun Stepper_ShrinksItsLabelUntilEveryLineFits() {
        draw(UIButtonComponent("one\ntwo", fontSize = 40f).also { it.onStep = {} }, height = 50f)
        val label = lines.filter { it.text == "one" || it.text == "two" }
        assertEquals(listOf(25f, 25f), label.map { it.size })
        assertEquals(listOf(50f, 75f), label.map { it.y })
    }

    @Test
    fun ListRow_ShrinksUntilEveryLineFitsTheRow() {
        draw(UIListComponent(items = listOf(UiListItem("one\ntwo"), UiListItem("three")), itemHeight = 40f))
        assertEquals(listOf("one", "two", "three"), lines.map { it.text })
        assertEquals(20f, lines[0].size, EPS)
        assertEquals(listOf(50f, 70f), lines.take(2).map { it.y })
        assertEquals(28f, lines[2].size, EPS)
    }

    @Test
    fun TextInput_StaysOnOneLine() {
        assertEquals("abc", UiTextEditing.clip("a\r\nb\nc", 8))
        val field = UITextInputComponent()
        field.setTextFromUser("a\nb")
        assertEquals("ab", field.text)

        draw(UITextInputComponent(text = "one\ntwo"))
        assertEquals(listOf("onetwo"), lines.map { it.text })
    }

    @Test
    fun WorldText_BreaksLinesWhereTheUiDoes() {
        for (text in listOf("ab\nb", "ab\r\nb", "ab\rb")) {
            val list = UiDrawList()
            sdf.draw(list, text, 0f, 0f, 1f)
            val block = WorldTextLayout.layout(testFont(), text, 0f, 0f)
            assertEquals(3, block.glyphCount)
            val world = List(block.glyphCount) { it * WorldTextBlock.FLOATS_PER_GLYPH }
                .flatMap { listOf(block.glyphs[it], block.glyphs[it + 3]) }.toFloatArray()
            val ui = corners(list).flatMap { listOf(it.first, -it.second) }.toFloatArray()
            assertArrayEquals(ui, world, EPS)
        }
        assertTrue(WorldTextLayout.layout(testFont(), "\r\n", 0f, 0f).glyphs.isEmpty())
    }

    private companion object {
        const val EPS = 1e-4f
    }
}

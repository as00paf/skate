package com.pafoid.skate.editor.ui.windows.assetBrowser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TileNameTest {
    private val measure: (String) -> Float = { it.length.toFloat() }

    @Test
    fun TileName_Pieces_BreakAtSeparatorsAndCase_DropExtension() {
        assertEquals(listOf("Showcase", "Imported", "Bank"), TileName.pieces("ShowcaseImportedBank.obj"))
        assertEquals(listOf("chunk_", "-", "1_", "0_", "road"), TileName.pieces("chunk_-1_0_road.glb"))
    }

    @Test
    fun TileName_Lines_BreakBetweenPiecesNotInsideWords() {
        assertEquals(listOf("quarter_", "pipe"), TileName.lines("quarter_pipe.obj", 10f, measure))
        assertEquals(listOf("ShowcaseBlock"), TileName.lines("ShowcaseBlock.obj", 13f, measure))
    }

    @Test
    fun TileName_Lines_AtMostTwo_WithMiddleEllipsis() {
        val lines = TileName.lines("chunk_-1_0_road_surface_extra.glb", 10f, measure)
        assertEquals(2, lines.size)
        assertTrue(lines.all { measure(it) <= 10f })
        assertTrue(lines.last().contains("…"))
    }

    @Test
    fun TileGrid_Columns_UseTheDrawnCellWidth() {
        assertEquals(13, TileGrid.columns(1150f, 88f))
        assertEquals(1, TileGrid.columns(10f, 88f))
    }
}

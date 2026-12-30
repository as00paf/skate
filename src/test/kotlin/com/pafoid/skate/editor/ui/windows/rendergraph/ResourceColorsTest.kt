package com.pafoid.skate.editor.ui.windows.rendergraph

import com.pafoid.skate.editor.imgui.data.Theme
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ResourceColorsTest {
    @Test
    fun ResourceColors_EveryResourceHasItsOwn_InDarkAndLight() {
        val themes = listOf(0.1f, 0.95f).map { Theme(background = Vector4f(it, it, it, 1f)) }
        val colors = themes.map { theme -> RenderResourceIds.ALL.map { ResourceColors.of(it, theme) } }

        colors.forEach { assertEquals(RenderResourceIds.ALL.size, it.distinct().size) }
        assertEquals(2, colors.distinct().size)
    }
}

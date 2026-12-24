package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class SkillBarWidgetTest {
    @ParameterizedTest
    @CsvSource("1920,1080", "1440,1080", "1024,768")
    fun Layout_IsCentredAtTheBottomOfWideAndFourByThreeScreens(width: Int, height: Int) {
        val size = UiScreenSize(width, height)
        val bar = SkillBarWidget.create()
        UiLayoutSystem(screen = { size }).layoutCanvas(bar, size)
        val canvas = bar.getComponent<UICanvasComponent>().orFail()
        val cells = bar.part(SkillBarWidget.ROW).children.map { it.element().rect }
        assertEquals(4, cells.size)
        assertEquals(canvas.width, cells.first().x + cells.last().right, 0.1f)
        assertTrue(cells.all { it.bottom < canvas.height && it.y > canvas.height * 0.75f })
        cells.zipWithNext().forEach { (a, b) -> assertTrue(a.right < b.x) }
    }
}

package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent

private const val ROW = 44f
private const val WIDE = 1000f

internal object RacingHud {
    private fun row(name: String, element: UIElementComponent, size: Float): GameObject {
        val row = racingPanel(name, element)
        row.addChild(racingText("${name}_Name", RacingLabel("racing.row", size, listOf("-", "-")), 0f, 20f, 4f))
        return row
    }

    fun hud(): GameObject {
        val hud = GameObject("Hud").addComponent(UICanvasComponent())
        corners().forEach(hud::addChild)
        places().forEach(hud::addChild)
        middle().forEach(hud::addChild)
        return hud
    }

    private val lap get() = RacingLabel("racing.lap", 44f, listOf("0", "${RacingTemplate.LAPS}"), RACING_YELLOW)

    private fun corners() = listOf(
        racingPanel("LapPanel", racingElement(0f, 20f, 16f, 400f, 226f)),
        racingPanel("SpeedPanel", racingElement(1f, -20f, 16f, 270f, 90f)),
        racingText("LapText", lap, 0f, 40f, 30f),
        racingText("TimeText", RacingLabel("racing.time", 36f, listOf("0:00.0")), 0f, 40f, 90f),
        racingText("LastLapText", RacingLabel("racing.last", 30f, listOf("-")), 0f, 40f, 140f),
        racingText("BestText", RacingLabel("racing.best", 30f, listOf("-")), 0f, 40f, 185f),
        racingText("SpeedText", RacingLabel("racing.speed", 44f, listOf("0"), RACING_YELLOW), 1f, -40f, 30f),
    )

    private fun places(): List<GameObject> {
        val title = racingPanel("PlacePanel", racingElement(0f, 20f, 258f, 400f, 72f).hidden())
        val place = RacingLabel("racing.place", 40f, listOf("-", "-"), RACING_YELLOW)
        title.addChild(racingText("PlaceText", place, 0f, 20f, 8f))
        return listOf(title) + (0..RacingRival.entries.size).map { i ->
            row("Rank_${i + 1}", racingElement(0f, 20f, 330f + i * ROW, 400f, ROW).hidden(), 28f)
        }
    }

    private fun middle(): List<GameObject> {
        val again = racingPanel("AgainPanel", racingElement(0.5f, 0f, 312f, WIDE, 62f).hidden())
        again.addChild(racingText("AgainText", RacingLabel("racing.again", 30f, color = RACING_PALE), 0.5f, 0f, 10f))
        val results = (0..RacingRival.entries.size).map { i ->
            val place = racingElement(0.5f, 0f, 390f + i * (ROW + 12f), 620f, ROW + 8f).hidden()
            row("Result_${i + 1}", place, 34f).also {
                val time = RacingLabel("racing.row.time", 34f, listOf("-"))
                it.addChild(racingText("Result_${i + 1}_Time", time, 1f, -20f, 4f))
            }
        }
        val three = RacingLabel("racing.count", 200f, listOf("3"), RACING_YELLOW)
        val count = racingText("CountText", three, 0.5f, 0f, 330f)
        count.requireComponent<UIElementComponent>().visible = false
        count.requireComponent<UITextComponent>().outlineWidth = 8f
        return listOf(
            racingPanel("HintPanel", racingElement(0.5f, 0f, 238f, WIDE, 74f).hidden()),
            racingPanel("NextPanel", racingElement(0.5f, 0f, 238f, 560f, 74f).hidden()),
            racingText("HintText", RacingLabel("racing.ready", 36f, color = RACING_PALE), 0.5f, 0f, 250f),
            again, count,
        ) + results
    }
}

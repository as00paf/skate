package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent

private const val BUTTON_ROW = 96f

internal object RacingChoice {
    private const val CANVAS = "Choice"
    const val TRIAL_BUTTON = "TrialButton"
    val RACES = 3..RacingRival.entries.size

    fun raceButton(cars: Int) = "Race${cars}Button"

    fun canvas(): GameObject {
        val height = 120f + BUTTON_ROW * (RACES.count() + 1)
        val panel = racingPanel("ChoicePanel", racingElement(0.5f, 0f, 260f, 620f, height))
        val title = RacingLabel("racing.choice", 42f, color = RACING_YELLOW)
        panel.addChild(racingText("ChoiceTitle", title, 0.5f, 0f, 24f))
        panel.addChild(button(TRIAL_BUTTON, "racing.choice.trial", 0))
        RACES.forEachIndexed { i, cars ->
            panel.addChild(button(raceButton(cars), "racing.choice.race", i + 1, listOf("$cars")))
        }
        return GameObject(CANVAS).addComponent(UICanvasComponent(sortOrder = 1, modal = true))
            .also { it.addChild(panel) }
    }

    private fun button(name: String, key: String, row: Int, args: List<String> = emptyList()) = GameObject(name)
        .addComponent(racingElement(0.5f, 0f, 104f + row * BUTTON_ROW, 540f, 80f).also { it.initialFocus = row == 0 })
        .addComponent(UIButtonComponent(key, fontSize = 36f).also { it.labelArgs = args })
}

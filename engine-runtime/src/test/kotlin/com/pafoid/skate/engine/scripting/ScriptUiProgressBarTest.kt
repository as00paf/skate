package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.scripting.api.ScriptUiProgressBar
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptFacadeEnv
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import kotlin.test.Test
import kotlin.test.assertEquals

/** `ScriptPreloadHostsTest` fills a bar in every language, with the loading screen of the docs. */
class ScriptUiProgressBarTest {
    @Test
    fun Value_StaysBetweenEmptyAndFull_AndIgnoresNaN() {
        val bar = UIProgressBarComponent(0.25f)
        val entity = ScriptEntityImpl(GameObject("Health").addComponent(bar), ScriptFacadeEnv())
        val facade = checkNotNull(entity.getComponent(ScriptUiProgressBar::class))

        val shown = listOf(0.5f, Float.NaN, 7f, -1f).map {
            facade.value = it
            bar.value
        }

        assertEquals(listOf(0.5f, 0.5f, 1f, 0f), shown)
    }
}

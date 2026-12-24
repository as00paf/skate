package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The pause menu panel holds every row it shows: built-in rows plus the Display, Frame rate and game options. */
class PauseMenuPanelFitTest {
    private val options = GameOptions().apply {
        register(FullscreenOption.option(false, { false }, {}))
        register(FrameRateOption.option(FrameLimiter(), 60))
        register(GameOption("demo.mode", listOf("a", "b"), "a", { "mode.$it" }, {}))
    }

    private fun openMenu(authoredPanelHeight: Float? = null): GameObject {
        val scene = playingLevel()
        authoredPanelHeight?.let { h ->
            scene.children.forEach {
                PauseMenu.find(it, PauseMenu.PANEL)?.getComponent<UIElementComponent>()?.height = h
            }
        }
        val system = PauseMenuSystem(setFrozen = {}, options = options).also { it.init(scene) }
        system.open()
        val menu = system.menu.orFail()
        UiLayoutSystem(screen = { UiScreenSize(1920, 1080) }).layoutCanvas(menu, UiScreenSize(1920, 1080))
        return menu
    }

    private fun assertRowsInside(menu: GameObject) {
        val panel = PauseMenu.find(menu, PauseMenu.PANEL).orFail()
        val box = panel.requireComponent<UIElementComponent>().rect
        val names = panel.children.map { it.name }
        assertTrue(PauseMenu.OPTION_PREFIX + FullscreenOption.OPTION_ID in names, "Display row shown")
        assertTrue(PauseMenu.OPTION_PREFIX + FrameRateOption.OPTION_ID in names, "Frame rate row shown")
        assertTrue(PauseMenu.VOLUME in names, "Volume row shown")
        panel.children.forEach { row ->
            val r = row.requireComponent<UIElementComponent>().rect
            assertTrue(r.y >= box.y && r.bottom <= box.bottom + 0.01f, "${row.name} $r outside the panel $box")
        }
    }

    @Test
    fun stockPanel_WithEveryRowShown_HoldsAllRows() = assertRowsInside(openMenu())

    @Test
    fun panelSavedTooShort_GrowsToItsRows() = assertRowsInside(openMenu(authoredPanelHeight = 600f))
}

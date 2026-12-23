package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ui.PauseMenuActions
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.ReaderUiInputSource
import com.pafoid.skate.engine.ui.UiActions
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiPointer
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.playingLevel
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The engine's `ui.*` actions are built in to every input system, so a scenario or `project.play` timeline
 * may press them. The CLI checks timelines against an input system that only has its built-ins (no UI systems).
 */
class UiPauseTimelineTest {

    private fun newInputSystem(): InputSystem {
        val provider = InputProvider(mockk<LoggerService>(relaxed = true), FakeInputBackend()).also { it.attach() }
        return InputSystem(provider, EventSystem())
    }

    @Test
    fun BuiltIns_DefineEveryUiAction_TheUiInputReads() {
        val map = UiNavigationActions.register(ActionMap())
        val uiReads = listOf(
            UiActions.UP, UiActions.DOWN, UiActions.LEFT, UiActions.RIGHT, UiActions.CONFIRM, UiActions.CANCEL,
            UiActions.NEXT, UiActions.PREVIOUS, UiActions.PAUSE,
        )
        assertEquals(uiReads.toSet(), UiNavigationActions.ids.toSet())
        uiReads.forEach { assertEquals(InputContext.UI, map.definition(it)?.context, it) }
        assertEquals(
            listOf(ActionBinding.Key(Keys.ESCAPE), ActionBinding.GamepadButton(7)),
            map.definition(UiNavigationActions.PAUSE).orFail().defaults,
        )
    }

    @Test
    fun Register_KeepsAGamesOwnPauseDefinition() {
        val own = ActionDefinition(
            UiNavigationActions.PAUSE, InputContext.UI, "Menu", defaults = listOf(ActionBinding.Key(80)),
        )
        val map = ActionMap().also { it.define(own) }
        UiNavigationActions.register(map)
        assertEquals(own, map.definition(UiNavigationActions.PAUSE))
    }

    @Test
    fun Timeline_EveryUiAction_IsKnownToAFreshInputSystem() {
        val timeline = InputTimeline.parse(
            UiNavigationActions.ids.mapIndexed { i, id -> """{"frame": $i, "action": "$id", "tap": true}""" }
                .joinToString("\n"),
        )
        assertEquals(emptyList<String>(), timeline.unknownActions(newInputSystem().actionMap))
    }

    @Test
    fun Timeline_TappingUiPause_OpensThenClosesThePauseMenu() {
        val input = newInputSystem()
        val manager = SystemManager()
        val pause = PauseMenuSystem(
            setFrozen = { manager.paused = it },
            actions = PauseMenuActions(restart = {}, quit = {}),
            toggleLanguage = {},
            volume = { 1f },
            setVolume = {},
            defer = { it() },
            inputContexts = { input.contexts },
        )
        val source = ReaderUiInputSource(input.reader) { UiPointer(0f, 0f, false) }
        val ui = UiInputSystem(source).also { it.onPause = pause::open }
        listOf(input, pause, UiLayoutSystem(screen = { UiScreenSize(1920, 1080) }), ui).forEach(manager::addSystem)
        manager.start()
        manager.loadScene(playingLevel())

        val unknown = input.playTimeline(
            InputTimeline.parse(
                """
                {"frame": 2,  "action": "ui.pause", "tap": true}
                {"frame": 10, "action": "ui.pause", "tap": true}
                """.trimIndent(),
            ),
        )
        assertEquals(emptyList<String>(), unknown)

        val open = List(14) { manager.update(1f / 60f); pause.isOpen }
        assertFalse(open[1], "closed before the first tap")
        assertTrue(open[2], "the tap on frame 2 opens the menu")
        assertTrue(open[9], "stays open until the next tap")
        assertFalse(open[10], "the tap on frame 10 closes it")
        assertFalse(open[13])
        assertFalse(manager.paused)
    }
}

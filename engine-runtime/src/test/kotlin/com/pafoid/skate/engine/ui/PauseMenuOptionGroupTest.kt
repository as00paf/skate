package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Options of one [GameOption.group] share one row that opens their own page, so the panel stays short. */
class PauseMenuOptionGroupTest {

    private val applied = mutableListOf<String>()
    private val solo = GameOption("demo.solo", listOf("a", "b"), "a", { "solo.$it" }, { applied += "solo=$it" })
    private val near = GameOption("cam.near", listOf("x", "y"), "x", { "near.$it" }, { applied += "near=$it" })
        .also { it.group = "cam" }
    private val far = GameOption("cam.far", listOf("x", "y"), "x", { "far.$it" }, { applied += "far=$it" })
        .also { it.group = "cam" }

    private fun menu() = PauseMenuSystem(
        setFrozen = {},
        options = GameOptions().apply { listOf(solo, near, far).forEach(::register) },
    ).also { it.init(playingLevel()) }

    private fun names(system: PauseMenuSystem) = PauseMenu.definition(system.root()).map { it.name }

    private fun panelHeight(system: PauseMenuSystem) =
        system.panel().requireComponent<UIElementComponent>().height

    private fun button(system: PauseMenuSystem, name: String) =
        requireNotNull(PauseMenu.find(system.root(), name)) { "no such row" }.requireComponent<UIButtonComponent>()

    @Test
    fun mainPage_ShowsOneRowForTheGroup_AfterTheUngroupedOptions() {
        val system = menu()

        val names = names(system)
        val language = names.indexOf(PauseMenu.LANGUAGE)
        assertEquals(PauseMenu.OPTION_PREFIX + solo.id, names[language + 1])
        assertEquals(PauseMenu.GROUP_PREFIX + "cam", names[language + 2])
        assertTrue(names.none { it == PauseMenu.OPTION_PREFIX + near.id })
        assertEquals("pause.group.cam", button(system, PauseMenu.GROUP_PREFIX + "cam").labelKey)
        assertEquals(PauseMenu.PANEL_HEIGHT + 2 * PauseMenu.OPTION_ROW_HEIGHT, panelHeight(system))
        assertTrue("near=x" in applied && "far=x" in applied, "grouped options still apply at scene load: $applied")
    }

    @Test
    fun groupRow_OpensItsPage_WithTheTitleItsOptionsResetAndBack_AndTheirClicksCycle() {
        val system = menu()

        button(system, PauseMenu.GROUP_PREFIX + "cam").click()

        assertEquals("cam", system.page)
        val page = listOf(
            PauseMenu.TITLE, PauseMenu.OPTION_PREFIX + near.id, PauseMenu.OPTION_PREFIX + far.id,
            PauseMenu.RESET, PauseMenu.BACK,
        )
        assertEquals(page, names(system))
        assertEquals(PauseMenu.contentHeight(system.panel()), panelHeight(system))
        val first = requireNotNull(PauseMenu.find(system.root(), PauseMenu.OPTION_PREFIX + near.id)) { "no such row" }
        assertTrue(first.requireComponent<UIElementComponent>().focusRequested)

        button(system, PauseMenu.OPTION_PREFIX + far.id).click()
        assertEquals("far=y", applied.last())
        assertEquals("far.y", button(system, PauseMenu.OPTION_PREFIX + far.id).labelKey)
    }

    @Test
    fun back_ReturnsToTheMainPage_FocusedOnTheGroupRow() {
        val system = menu()
        val main = names(system)
        button(system, PauseMenu.GROUP_PREFIX + "cam").click()

        button(system, PauseMenu.BACK).click()

        assertNull(system.page)
        assertEquals(main, names(system))
        val row = requireNotNull(PauseMenu.find(system.root(), PauseMenu.GROUP_PREFIX + "cam")) { "no such row" }
        assertTrue(row.requireComponent<UIElementComponent>().focusRequested)
    }

    @Test
    fun cancel_OnAPage_GoesBack_AndClosingTheMenuForgetsThePage() {
        val system = menu()
        system.open()
        system.openPage("cam")

        system.root().requireComponent<UICanvasComponent>().cancel()
        assertNull(system.page)
        assertTrue(system.isOpen, "cancel on a page goes back, it does not close the menu")

        system.openPage("cam")
        system.close()
        system.update(1f / 60f)
        assertNull(system.page)
        assertTrue(PauseMenu.LANGUAGE in names(system))
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }

private fun UIButtonComponent.click() = requireNotNull(onClick) { "the button has no onClick" }()
private fun PauseMenuSystem.root() = requireNotNull(menu) { "menu closed" }

private fun PauseMenuSystem.panel() = requireNotNull(PauseMenu.find(root(), PauseMenu.PANEL)) { "no panel" }
private fun UICanvasComponent.cancel() = requireNotNull(onCancel) { "the canvas has no onCancel" }()

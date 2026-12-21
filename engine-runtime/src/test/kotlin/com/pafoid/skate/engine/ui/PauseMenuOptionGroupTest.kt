package com.pafoid.skate.engine.ui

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

    private fun names(system: PauseMenuSystem) = PauseMenu.definition(system.menu!!).map { it.name }

    private fun panelHeight(system: PauseMenuSystem) =
        PauseMenu.find(system.menu!!, PauseMenu.PANEL)!!.getComponent<UIElementComponent>()!!.height

    private fun button(system: PauseMenuSystem, name: String) =
        PauseMenu.find(system.menu!!, name)!!.getComponent<UIButtonComponent>()!!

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
    fun groupRow_OpensItsPage_WithTheTitleItsOptionsAndBack_AndTheirClicksCycle() {
        val system = menu()

        button(system, PauseMenu.GROUP_PREFIX + "cam").onClick!!()

        assertEquals("cam", system.page)
        val page = listOf("Title", PauseMenu.OPTION_PREFIX + near.id, PauseMenu.OPTION_PREFIX + far.id, PauseMenu.BACK)
        assertEquals(page, names(system))
        assertEquals(PauseMenu.contentHeight(PauseMenu.find(system.menu!!, PauseMenu.PANEL)!!), panelHeight(system))
        val first = PauseMenu.find(system.menu!!, PauseMenu.OPTION_PREFIX + near.id)!!
        assertTrue(first.getComponent<UIElementComponent>()!!.focusRequested)

        button(system, PauseMenu.OPTION_PREFIX + far.id).onClick!!()
        assertEquals("far=y", applied.last())
        assertEquals("far.y", button(system, PauseMenu.OPTION_PREFIX + far.id).labelKey)
    }

    @Test
    fun back_ReturnsToTheMainPage_FocusedOnTheGroupRow() {
        val system = menu()
        val main = names(system)
        button(system, PauseMenu.GROUP_PREFIX + "cam").onClick!!()

        button(system, PauseMenu.BACK).onClick!!()

        assertNull(system.page)
        assertEquals(main, names(system))
        val row = PauseMenu.find(system.menu!!, PauseMenu.GROUP_PREFIX + "cam")!!
        assertTrue(row.getComponent<UIElementComponent>()!!.focusRequested)
    }

    @Test
    fun cancel_OnAPage_GoesBack_AndClosingTheMenuForgetsThePage() {
        val system = menu()
        system.open()
        system.openPage("cam")

        system.menu!!.getComponent<UICanvasComponent>()!!.onCancel!!()
        assertNull(system.page)
        assertTrue(system.isOpen, "cancel on a page goes back, it does not close the menu")

        system.openPage("cam")
        system.close()
        system.update(1f / 60f)
        assertNull(system.page)
        assertTrue(PauseMenu.LANGUAGE in names(system))
    }
}

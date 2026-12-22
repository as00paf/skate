package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The text of a created Pause Menu ships with the engine: every key its rows, its save/load states and the
 * engine's Frame rate option can show is in the engine's game tables in English and French, so a new project that
 * defines none of them shows real text.
 */
class PauseMenuStringsTest {

    private val tables = File(EngineRoot.dir, Assets.Strings.GAME_STRINGS)

    private fun keysOf(go: GameObject): List<String> =
        listOfNotNull(go.getComponent<UITextComponent>()?.key, go.getComponent<UIButtonComponent>()?.labelKey) +
            go.children.flatMap(::keysOf)

    private val statusKeys = listOf(
        "pause.saved", "pause.save_failed", "pause.load_empty", "pause.load_version", "pause.load_failed",
    )

    private val shownKeys: List<String> =
        keysOf(UiFactory.create(UiKind.PAUSE_MENU)) + statusKeys +
            listOf(PauseMenu.RESET, PauseMenu.BACK).flatMap { keysOf(PauseMenu.pageButton(it)) } +
            FrameRateOption.VALUES.map(FrameRateOption::labelKey)

    /** The French tables alone (no English fallback), so a missing translation fails. */
    private fun french(): Set<String> =
        tables.listFiles { f -> f.name.endsWith("_fr.properties") }.orEmpty()
            .flatMapTo(HashSet()) { StringTables.read(it).stringPropertyNames() }

    @Test
    fun everyKeyTheMenuShows_IsInTheEngineTables_InEnglishAndFrench() {
        assertTrue("pause.title" in shownKeys && "frameRate.project" in shownKeys, "$shownKeys")
        val english = StringTables.merged(tables).stringPropertyNames()
        val french = french()

        assertEquals(emptyList<String>(), shownKeys.filterNot { it in english }, "missing in English")
        assertEquals(emptyList<String>(), shownKeys.filterNot { it in french }, "missing in French")
    }

    @Test
    fun theTitleReadsPaused_InEnglish_AndPause_InFrench() {
        assertEquals("Paused", StringTables.merged(tables).getProperty("pause.title"))
        assertEquals("Pause", StringTables.merged(tables, "fr").getProperty("pause.title"))
    }
}

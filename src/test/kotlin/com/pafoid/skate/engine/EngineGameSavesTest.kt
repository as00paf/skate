package com.pafoid.skate.engine

import com.pafoid.skate.engine.assets.save.defaultSaveDirectory
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptPhysics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

/** SCR-17: the engine owns one GameSaves per open project, and the scripts' services hand out that instance. */
class EngineGameSavesTest {
    private val engine = Engine()

    @Test
    fun OpeningAProject_GivesScriptsTheGameSavesOfItsSaveFolder() {
        val services = engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics)
        assertNull(services.saves(), "no project open, no saves")

        engine.openGameSaves("Big Island")

        val saves = engine.gameSaves!!
        assertSame(saves, services.saves())
        assertEquals(defaultSaveDirectory("Big Island"), saves.store.directory)
    }

    @Test
    fun AnotherProject_GetsItsOwnFolder_AndClosingDropsTheSaves() {
        engine.openGameSaves("Marble Run")
        val first = engine.gameSaves!!
        engine.openGameSaves("Marble Run")
        assertSame(first, engine.gameSaves, "reopening the same game keeps its instance and registered participants")

        engine.openGameSaves("Tetris")
        assertNotSame(first, engine.gameSaves)
        assertEquals(defaultSaveDirectory("Tetris"), engine.gameSaves!!.store.directory)

        engine.closeGameSaves()
        assertNull(engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics).saves())
    }
}

package com.pafoid.skate.engine

import com.pafoid.skate.engine.assets.save.defaultSaveDirectory
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptPhysics
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class EngineGameSavesTest {
    private val engine = Engine()

    @Test
    fun OpeningAProject_GivesScriptsTheGameSavesOfItsSaveFolder() {
        val services = engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics)
        assertNull(services.saves(), "no project open, no saves")

        engine.openGameSaves("Big Island")

        val saves = engine.gameSaves.orFail()
        assertSame(saves, services.saves())
        assertEquals(defaultSaveDirectory("Big Island"), saves.store.directory)
    }

    @Test
    fun AFailedSave_IsLoggedAsAnError(@TempDir dir: File) {
        val notAFolder = File(dir, "file").apply { writeText("x") }
        val saves = engine.openGameSaves("FallingBlocks", notAFolder)

        assertFails { saves.save("slot1", Scene()) }

        val logged = engine.logger.logs.last()
        assertEquals(LoggerService.LogLevel.ERROR, logged.level)
        assertTrue("slot1" in logged.message && notAFolder.path in logged.message, logged.message)
    }

    @Test
    fun AnotherProject_GetsItsOwnFolder_AndClosingDropsTheSaves() {
        engine.openGameSaves("Marble Run")
        val first = engine.gameSaves.orFail()
        engine.openGameSaves("Marble Run")
        assertSame(first, engine.gameSaves, "reopening the same game keeps its instance and registered participants")

        engine.openGameSaves("FallingBlocks")
        assertNotSame(first, engine.gameSaves)
        assertEquals(defaultSaveDirectory("FallingBlocks"), engine.gameSaves.orFail().store.directory)

        engine.closeGameSaves()
        assertNull(engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics).saves())
    }
}

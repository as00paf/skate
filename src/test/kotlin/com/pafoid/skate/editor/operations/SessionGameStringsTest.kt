package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.core.Engine
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File

/**
 * CLI-31: captures and headless sessions load the engine's game text from the engine root, not the working directory,
 * so runtime UI in a `skate test` or `scene.capture` shot shows text instead of raw keys.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SessionGameStringsTest {
    private val session = emptyHeadlessEditorSession()

    @AfterAll
    fun close() = session.close()

    @Test
    fun `the game tables are found from the engine root, whatever the working directory`() {
        val dir = gameStringsDir()
        assertTrue(dir.isAbsolute, "absolute, so the working directory does not matter: $dir")
        assertEquals(File(EngineRoot.dir, Assets.Strings.GAME_STRINGS).absoluteFile, dir.absoluteFile)
        assertTrue(dir.isDirectory, "the engine's game tables: $dir")
    }

    @Test
    fun `a headless session resolves game text, not raw keys`() {
        val strings = session.engine.gameStrings
        assertTrue(strings.hasString(KEY), "$KEY loaded")
        assertEquals("Feature showcase", strings.getString(KEY))
    }

    @Test
    fun `the game text follows the locale a capture requests`() {
        val engine = Engine(referenceOnlyAssets = true)
        try {
            assertTrue(loadGameStrings(engine))
            engine.gameStrings.setLocale("fr")
            assertEquals("Vitrine des fonctionnalités", engine.gameStrings.getString(KEY))
        } finally {
            engine.destroy()
        }
    }

    private companion object {
        const val KEY = "showcase.title"
    }
}

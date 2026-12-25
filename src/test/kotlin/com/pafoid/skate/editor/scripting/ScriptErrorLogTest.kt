package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.scripting.host.ScriptError
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File

class ScriptErrorLogTest {
    private val log = ScriptErrorLog()

    private fun shown(path: String): List<Int?> {
        val doc = ScriptDocument(File("/project", path), "")
        log.showIn(doc)
        return doc.diagnostics.map { it.line }
    }

    @Test
    fun ScriptErrorLog_ADocumentOpenedLaterShowsEveryErrorOfItsScript() {
        log.add(ScriptError("Scripts/a.kts", 3, null, "boom", RuntimeException()))
        log.add(ScriptError("Scripts/a.kts", 3, null, "boom", RuntimeException()))
        log.add(ScriptError("Scripts/a.kts", 5, null, "bang"))
        log.add(ScriptError("Scripts/b.kts", 9, null, "other"))
        assertEquals(listOf(3, 5), shown("Scripts/a.kts"))
    }

    @Test
    fun ScriptErrorLog_AReloadLeavesOnlyTheErrorsThatStillHold() {
        val other = ScriptError("Scripts/a.kts", 5, null, "bang")
        log.add(ScriptError("Scripts/a.kts", 3, null, "boom"))
        log.add(other)
        log.add(ScriptError("Scripts/b.kts", 9, null, "other"))
        log.reloaded("Scripts/a.kts", listOf(other))
        assertEquals(listOf(5), shown("Scripts/a.kts"))
        log.reloaded("Scripts/a.kts", emptyList())
        assertEquals(emptyList<Int>(), shown("Scripts/a.kts"))
        assertEquals(listOf(9), shown("Scripts/b.kts"))
    }

    @Test
    fun ScriptDocument_AnErrorFoundByPlayAndByTheCheckIsListedOnce() {
        val doc = ScriptDocument(File("a.kts"), "x")
        doc.setDiagnostics(DiagnosticSource.RUNTIME, listOf(ScriptDiagnostic(3, 1, "bad", DiagnosticSource.RUNTIME)))
        doc.setDiagnostics(DiagnosticSource.COMPILE, listOf(ScriptDiagnostic(3, 1, "bad", DiagnosticSource.COMPILE)))
        assertEquals(listOf(DiagnosticSource.COMPILE), doc.diagnostics.map { it.source })
    }

    @Test
    fun ScriptLocation_ReadsTheScriptAndLineOfALoggedError() {
        fun location(message: String) = ScriptLocation.of(message)?.let { it.file.invariantSeparatorsPath to it.line }

        assertEquals("Scripts/Lua.lua" to 35, location("Scripts/Lua.lua:35: lua boom"))
        assertEquals("Bad.kts" to 5, location("Bad.kts:5:16: Unresolved reference 'x'\nmore"))
        assertEquals("C:/My Game/a.ts" to 2, location("C:/My Game/a.ts:2: boom"))
        assertEquals("a.kts" to null, location("a.kts: no position"))
        assertNull(location("[Scripts/a.kts] Reloaded"))
        assertNull(location("Main.scene:3: broken"))
    }
}

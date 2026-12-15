package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.engine.scripting.host.ScriptError
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File

class CodeStateTest {

    @Test
    fun ErrorRows_ShowLocationAndFirstLine_AndOpenOnlyKotlinFiles() {
        val rows = CodeErrorRow.of(
            listOf(
                ScriptError("Code/Spinner.kt", 12, 5, "Type mismatch\nmore detail"),
                ScriptError("Code/Game.kt", 13, null, "boom"),
                ScriptError("Code", null, null, "No class in Code/ implements GameModule"),
            ),
        )

        assertEquals(CodeErrorRow("Code/Spinner.kt:12:5", "Type mismatch", File("Code/Spinner.kt"), 12), rows[0])
        assertEquals("Code/Spinner.kt:12:5  Type mismatch", rows[0].text)
        assertEquals("Code/Game.kt:13", rows[1].location)
        assertEquals(CodeErrorRow("Code", "No class in Code/ implements GameModule", null, null), rows[2])
    }

    @Test
    fun StatusText_FollowsTheState() {
        val error = ScriptError("Code/A.kt", 1, 1, "x")
        assertNull(CodeStatusText.of(CodeState.NONE))
        assertEquals(CodeStatusText(CodeStatusText.COMPILING), CodeStatusText.of(CodeState(CodeState.Status.COMPILING)))
        assertEquals(CodeStatusText("lbl.status_bar.code.ready"), CodeStatusText.of(CodeState(CodeState.Status.READY)))
        assertEquals(
            CodeStatusText("lbl.status_bar.code.errors", 2, error = true),
            CodeStatusText.of(CodeState(CodeState.Status.FAILED, listOf(error, error.copy(line = 2)))),
        )
        // A system that threw while the module is loaded.
        assertEquals(
            CodeStatusText("lbl.status_bar.code.errors", 1, error = true),
            CodeStatusText.of(CodeState(CodeState.Status.READY, listOf(error))),
        )
    }
}

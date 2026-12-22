package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpArgs
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Windows and inspectors run operations on the editor's session through [EditorViews.run]. */
class EditorViewsRunTest {
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val toasts = mutableListOf<String>()

    private fun op(body: (String) -> OpResult) = object : Operation<String>("test.op", "a test", OpKind.EDIT) {
        override fun parse(args: OpArgs) = ""
        override fun run(session: EditorSession, args: String) = body(args)
    }

    private fun install() {
        val engine = mockk<Engine>(relaxed = true) { every { logger } returns this@EditorViewsRunTest.logger }
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), mockk(relaxed = true))
            .also { it.toast = { m -> toasts += m } }
    }

    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

    @Test
    fun Run_WithoutAnEditor_RunsNothing() {
        var ran = false
        assertNull(EditorViews.run(op { ran = true; OpResult.Ok() }, "x"))
        assertEquals(false, ran)
    }

    @Test
    fun Run_PassesTheArguments_AndReturnsTheResult() {
        install()
        val echo = op { arg -> if (arg == "x") OpResult.Ok() else OpResult.Failed(arg) }
        assertEquals(OpResult.Ok(), EditorViews.run(echo, "x"))
    }

    @Test
    fun Run_AFailure_IsReportedOnceByTheSession() {
        install()
        assertEquals(OpResult.Failed("no"), EditorViews.run(op { throw OpFailure("no") }, "x"))
        assertEquals(listOf("no"), toasts)
        assertEquals(listOf(LogLevel.WARN), logger.logs.map { it.level })
    }

    @Test
    fun Run_AnUnexpectedException_IsLoggedNotThrownIntoTheFrame() {
        install()
        val result = EditorViews.run(op { error("boom") }, "x")
        assertEquals(OpResult.Failed("boom"), result)
        assertEquals(listOf(LogLevel.ERROR), logger.logs.map { it.level })
    }
}

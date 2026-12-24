package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EditorSessionRunTest {
    private val logger = LoggerService()
    private val events = EventSystem(logger)
    private val dialogs = mutableListOf<EditorError>().also { list -> events.subscribe<EditorError> { list += it } }
    private val toasts = mutableListOf<String>()
    private val session = run {
        val engine = mockk<Engine>(relaxed = true)
        every { engine.logger } returns logger
        EditorSession(engine, mockk<ProjectManager>(relaxed = true), UndoRedoManager(events, logger))
            .apply { toast = { message, error -> toasts += if (error) message else "not an error: $message" } }
    }

    private class Tracked(
        private val ok: Boolean,
        override val errorTitleKey: String = "error.test.title",
    ) : ReportsFailure {
        override fun execute() = Unit
        override fun undo() = Unit
        override fun getDisplayName() = "Tracked"
        override fun getTargetName(): String? = null
        override fun wasSuccessful() = ok
        override fun getFailureReason() = if (ok) null else "the disk is full"
    }

    private class Plain(private val ok: Boolean) : ExecutionTrackedCommand {
        override fun execute() = Unit
        override fun undo() = Unit
        override fun getDisplayName() = "Plain"
        override fun getTargetName(): String? = null
        override fun wasSuccessful() = ok
        override fun getFailureReason() = if (ok) null else "no such entity"
    }

    private fun op(body: EditorSession.(String) -> OpResult) =
        object : Operation<String>("test.op", "A test operation", OpKind.EDIT) {
            override fun parse(args: OpArgs) = ""
            override fun run(session: EditorSession, args: String) = session.body(args)
        }

    private val warnings get() = logger.logs.filter { it.level == LogLevel.WARN }.map { it.message }

    @Test
    fun run_PassesTheArgsAndReturnsTheResult() {
        val result = session.run(op { OpResult.Ok(JsonPrimitive(it)) }, "hello")
        assertEquals(OpResult.Ok(JsonPrimitive("hello")), result)
        assertEquals(emptyList<String>(), warnings)
        assertEquals(emptyList<String>(), toasts)
    }

    @Test
    fun run_ThrownFailure_IsLoggedOnceAndToasted() {
        val result = session.run(op { throw OpFailure("Scene 'x' not found") }, "")
        assertEquals(OpResult.Failed("Scene 'x' not found"), result)
        assertEquals(listOf("test.op: Scene 'x' not found"), warnings)
        assertEquals(listOf("Scene 'x' not found"), toasts)
        assertEquals(emptyList<EditorError>(), dialogs)
    }

    @Test
    fun run_ReturnedFailure_IsReportedToo() {
        assertEquals(OpResult.Failed("cancelled"), session.run(op { OpResult.Failed("cancelled") }, ""))
        assertEquals(listOf("test.op: cancelled"), warnings)
        assertEquals(listOf("cancelled"), toasts)
    }

    @Test
    fun run_FailedCommandWithoutTitle_IsToasted() {
        val result = session.run(op { execute(Plain(ok = false)); OpResult.Ok() }, "")
        assertEquals(OpResult.Failed("no such entity"), result)
        assertEquals(listOf("no such entity"), toasts)
        assertEquals(emptyList<EditorError>(), dialogs)
    }

    @Test
    fun run_FailedCommandWithTitle_OpensOneDialogAndNoToast() {
        val result = session.run(op { execute(Tracked(ok = false)); OpResult.Ok() }, "")
        assertEquals(OpResult.Failed("the disk is full"), result)
        assertEquals(listOf(EditorError("error.test.title", "the disk is full")), dialogs)
        assertEquals(emptyList<String>(), toasts)
        assertEquals(listOf("test.op: the disk is full"), warnings)
    }

    @Test
    fun run_SucceededCommand_ReportsNothing() {
        assertTrue(session.run(op { execute(Tracked(ok = true)); OpResult.Ok() }, "") is OpResult.Ok)
        assertEquals(emptyList<String>(), toasts + warnings)
        assertEquals(emptyList<EditorError>(), dialogs)
    }

    @Test
    fun runInEditor_IsSessionRun() {
        assertEquals(OpResult.Failed("x"), op { throw OpFailure("x") }.runInEditor(session, ""))
        assertEquals(listOf("x"), toasts)
    }

    @Test
    fun execute_CarriesTheDialogTitleOnTheFailure() {
        val tracked = Tracked(ok = false, errorTitleKey = "error.save.title")
        val failure = runCatching { session.execute(tracked) }.exceptionOrNull()
        assertEquals("error.save.title", (failure as OpFailure).errorTitleKey)
        val plain = runCatching { session.execute(Plain(ok = false)) }.exceptionOrNull()
        assertEquals(null, (plain as OpFailure).errorTitleKey)
    }

    @Test
    fun invoke_StillReturnsFailuresWithoutReportingThem() {
        assertEquals(OpResult.Failed("x"), op { throw OpFailure("x") }.invoke(session, JsonObject(emptyMap())))
        assertEquals(emptyList<String>(), toasts + warnings)
    }
}

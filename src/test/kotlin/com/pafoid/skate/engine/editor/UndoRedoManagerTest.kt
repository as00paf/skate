package com.pafoid.skate.engine.editor

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class UndoRedoManagerTest {
    class MockCommand(
        private val state: MutableList<String>,
        private val value: String
    ) : Command {
        override fun execute() {
            state.add(value)
        }

        override fun undo() {
            state.remove(value)
        }

        override fun getDisplayName(): String = "Mock Command"
        override fun getTargetName(): String? = null
    }

    class MockExecuteOnlyCommand(private val state: MutableList<String>, private val value: String) : ExecuteOnlyCommand {
        override fun execute() {
            state.add(value)
        }

        override fun undo() {}
        override fun getDisplayName(): String = "Mock Execute Only"
        override fun getTargetName(): String? = null
    }

    @Test
    fun UndoRedoManager_AppliedListenersSeeExecuteUndoAndRedo() {
        val manager = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val seen = mutableListOf<Command>()
        manager.addAppliedListener { seen += it }
        val state = mutableListOf<String>()
        val cmd = MockCommand(state, "A")
        val once = MockExecuteOnlyCommand(state, "B")

        manager.executeCommand(cmd)
        manager.executeCommand(once)
        manager.undo()
        manager.redo()

        assertEquals(listOf<Command>(cmd, once, cmd, cmd), seen)
    }

    @Test
    fun `test undo redo`() {
        val manager = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val state = mutableListOf<String>()

        val cmd1 = MockCommand(state, "A")
        val cmd2 = MockCommand(state, "B")

        manager.executeCommand(cmd1)
        assertEquals(listOf("A"), state)

        manager.executeCommand(cmd2)
        assertEquals(listOf("A", "B"), state)

        manager.undo()
        assertEquals(listOf("A"), state)

        manager.undo()
        assertEquals(emptyList<String>(), state)

        manager.redo()
        assertEquals(listOf("A"), state)

        manager.redo()
        assertEquals(listOf("A", "B"), state)
    }

    @Test
    fun `execute only command is not tracked and clears redo history`() {
        val manager = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
        val state = mutableListOf<String>()
        manager.executeCommand(MockCommand(state, "A"))
        manager.executeCommand(MockCommand(state, "B"))
        manager.undo()

        assertEquals(1, manager.getUndoCount())
        assertEquals(1, manager.getRedoCount())

        manager.executeCommand(MockExecuteOnlyCommand(state, "EXEC"))

        assertEquals(listOf("A", "EXEC"), state)
        assertEquals(1, manager.getUndoCount())
        assertEquals(0, manager.getRedoCount())
    }
}

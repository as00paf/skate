package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.AsyncCommand
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CommandCategory
import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.commands.WritesSceneFile
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import kotlinx.coroutines.Job
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArrayList

class UndoRedoManager(
    private val eventSystem: EventSystem,
    private val logger: LoggerService,
    val sceneEdits: SceneEdits? = null,
) {
    private val undoStack = mutableListOf<Command>()
    private val redoStack = mutableListOf<Command>()
    private val pendingAsyncRedoCommands = mutableSetOf<Command>()
    private val maxStackSize = 100
    private val historyLock = Any()
    private var historyEpoch = 0L
    private val withdrawn: MutableSet<Command> = Collections.newSetFromMap(WeakHashMap())
    private val appliedListeners = CopyOnWriteArrayList<(Command) -> Unit>()

    var cancelWaitingEdit: () -> Boolean = { false }

    var writeScene: (Scene, step: () -> Unit) -> Unit = { _, step -> step() }

    private fun guarded(command: Command?, step: () -> Unit) {
        val scene = (command as? WritesSceneFile)?.writtenScene
        if (scene == null) step() else writeScene(scene, step)
    }

    fun addAppliedListener(listener: (Command) -> Unit) {
        appliedListeners += listener
    }

    private fun applied(command: Command) = appliedListeners.forEach { it(command) }

    fun executeCommand(command: Command) {
        CommandClock.tick()
        sceneEdits?.sync()
        when (command.getCategory()) {
            CommandCategory.UNDOABLE -> {
                command.execute()
                if (!didCommandSucceed(command)) {
                    return
                }
                synchronized(historyLock) {
                    pushCommandInternal(command)
                }
                sceneEdits?.executed(command)
                applied(command)
            }

            CommandCategory.EXECUTE_ONLY -> {
                command.execute()
                sceneEdits?.sync()
                if (!didCommandSucceed(command)) {
                    return
                }
                if (command is DropsRedo) synchronized(historyLock) { redoStack.clear() }
                applied(command)
            }

            CommandCategory.ASYNC -> executeAsyncCommand(command)
        }
    }

    fun pushCommand(command: Command) {
        CommandClock.tick()
        sceneEdits?.sync()
        synchronized(historyLock) {
            pushCommandInternal(command)
        }
        sceneEdits?.executed(command)
    }

    private fun pushCommandInternal(command: Command) {
        undoStack.add(command)
        if (undoStack.size > maxStackSize) {
            undoStack.removeAt(0)
        }
        redoStack.clear()
    }

    fun undo(): Boolean {
        if (cancelWaitingEdit()) return true
        val last = synchronized(historyLock) { undoStack.lastOrNull() }
        var undone = false
        guarded(last) { undone = undoLast(last) }
        return undone
    }

    private fun undoLast(expected: Command?): Boolean = synchronized(historyLock) {
        val command = undoStack.lastOrNull()?.takeIf { it === expected } ?: return false
        undoStack.removeAt(undoStack.size - 1)
        CommandClock.tick()
        sceneEdits?.sync()
        try {
            command.undo()
        } catch (e: OpFailure) {
            undoStack.add(command)
            throw e
        }
        val undoFailure = (command as? ReportsFailure)?.undoFailure()
        if (command is ReportsFailure && undoFailure != null) {
            eventSystem.publish(EditorError(command.errorTitleKey, undoFailure))
            undoStack.add(command)
            return false
        }
        (command as? KeepsChangedFiles)?.keptFiles?.forEach {
            logger.logEditor("Undo kept ${it.name}: it was changed since")
        }
        redoStack.add(command)
        sceneEdits?.undone(command)
        applied(command)
        true
    }

    fun redo() {
        CommandClock.tick()
        val command = synchronized(historyLock) {
            val redoCommand = redoStack.lastOrNull() ?: return
            if (redoCommand.getCategory() != CommandCategory.ASYNC) {
                return@synchronized redoCommand
            }

            if (!pendingAsyncRedoCommands.add(redoCommand)) {
                return
            }
            redoCommand
        }

        if (command.getCategory() == CommandCategory.ASYNC) {
            executeAsyncRedoCommand(command)
            return
        }

        guarded(command) { redoLast(command) }
    }

    private fun redoLast(redoCommand: Command) {
        synchronized(historyLock) {
            if (redoStack.lastOrNull() === redoCommand) {
                sceneEdits?.sync()
                redoCommand.execute()
                if (!didCommandSucceed(redoCommand)) {
                    return
                }
                redoStack.removeAt(redoStack.size - 1)
                pushRedoCommandToUndoInternal(redoCommand)
                sceneEdits?.redone(redoCommand)
                applied(redoCommand)
            }
        }
    }

    fun getUndoHistory(): List<Command> = synchronized(historyLock) { undoStack.toList() }
    fun getRedoHistory(): List<Command> = synchronized(historyLock) { redoStack.toList() }
    fun getUndoCount(): Int = synchronized(historyLock) { undoStack.size }
    fun getRedoCount(): Int = synchronized(historyLock) { redoStack.size }

    fun clear() {
        synchronized(historyLock) {
            clearInternal()
        }
    }

    private fun clearInternal() {
        undoStack.clear()
        redoStack.clear()
        pendingAsyncRedoCommands.clear()
        historyEpoch++
    }

    class History(val undo: List<Command>, val redo: List<Command>)

    fun takeHistory(): History = synchronized(historyLock) {
        History(undoStack.toList(), redoStack.toList()).also { clearInternal() }
    }

    fun restoreHistory(history: History) {
        synchronized(historyLock) {
            clearInternal()
            undoStack.addAll(history.undo.filterNot(withdrawn::contains).takeLast(maxStackSize))
            redoStack.addAll(history.redo.filterNot(withdrawn::contains))
        }
    }

    fun withdraw(done: List<Command>, undone: List<Command> = emptyList()) {
        if (done.isEmpty() && undone.isEmpty()) return
        CommandClock.tick()
        sceneEdits?.sync()
        synchronized(historyLock) {
            withdrawn += done
            withdrawn += undone
            undoStack.removeAll(withdrawn::contains)
            redoStack.removeAll(withdrawn::contains)
        }
        done.asReversed().forEach { command ->
            command.undo()
            sceneEdits?.undone(command)
            applied(command)
        }
    }

    fun narrowHistory(narrow: (History) -> History): Int = synchronized(historyLock) {
        val before = History(undoStack.toList(), redoStack.toList())
        val kept = narrow(before)
        undoStack.clear()
        undoStack.addAll(kept.undo)
        redoStack.clear()
        redoStack.addAll(kept.redo)
        before.undo.size - kept.undo.size + before.redo.size - kept.redo.size
    }

    fun undoTo(index: Int) {
        while (getUndoCount() > index && getUndoCount() > 0) {
            if (!undo()) return
        }
    }

    fun redoTo(index: Int) {
        while (getRedoCount() > index && getRedoCount() > 0) {
            val before = getRedoCount()
            redo()
            if (getRedoCount() >= before) return
        }
    }

    private fun executeAsyncCommand(command: Command) {
        val asyncCommand = command as? AsyncCommand
        if (asyncCommand == null) {
            logger.logEditor("Async command category requires AsyncCommand contract: ${command.getDisplayName()}")
            return
        }
        val commandEpoch = synchronized(historyLock) { historyEpoch }

        command.execute()
        val completionJob = asyncCommand.getCompletionJob()
        if (completionJob == null) {
            logger.logEditor("Async command did not expose completion job: ${command.getDisplayName()}")
            return
        }

        completionJob.invokeOnCompletion { throwable ->
            if (!isCurrentCompletion(asyncCommand, completionJob)) {
                return@invokeOnCompletion
            }
            if (throwable != null || !asyncCommand.didCompleteSuccessfully()) {
                return@invokeOnCompletion
            }
            synchronized(historyLock) {
                if (commandEpoch != historyEpoch) {
                    return@synchronized
                }
                if (asyncCommand.shouldPushToHistoryOnSuccess()) {
                    pushCommandInternal(command)
                } else if (command is DropsRedo) {
                    redoStack.clear()
                }
            }
        }
    }

    private fun executeAsyncRedoCommand(command: Command) {
        val asyncCommand = command as? AsyncCommand
        if (asyncCommand == null) {
            logger.logEditor("Async command category requires AsyncCommand contract: ${command.getDisplayName()}")
            synchronized(historyLock) {
                pendingAsyncRedoCommands.remove(command)
            }
            return
        }
        val commandEpoch = synchronized(historyLock) { historyEpoch }

        command.execute()
        val completionJob = asyncCommand.getCompletionJob()
        if (completionJob == null) {
            logger.logEditor("Async redo command did not expose completion job: ${command.getDisplayName()}")
            synchronized(historyLock) {
                pendingAsyncRedoCommands.remove(command)
            }
            return
        }

        completionJob.invokeOnCompletion { throwable ->
            if (!isCurrentCompletion(asyncCommand, completionJob)) {
                return@invokeOnCompletion
            }
            synchronized(historyLock) {
                pendingAsyncRedoCommands.remove(command)
                if (commandEpoch != historyEpoch) {
                    return@synchronized
                }
            }
            if (throwable != null || !asyncCommand.didCompleteSuccessfully()) {
                return@invokeOnCompletion
            }

            synchronized(historyLock) {
                val redoIndex = redoStack.lastIndexOf(command)
                if (redoIndex < 0) {
                    return@synchronized
                }
                redoStack.removeAt(redoIndex)
                pushRedoCommandToUndoInternal(command)
            }
        }
    }

    private fun isCurrentCompletion(asyncCommand: AsyncCommand, completionJob: Job): Boolean {
        val currentJob = asyncCommand.getCompletionJob()
        return currentJob === completionJob
    }

    private fun pushRedoCommandToUndoInternal(command: Command) {
        undoStack.add(command)
        if (undoStack.size > maxStackSize) {
            undoStack.removeAt(0)
        }
    }

    private fun didCommandSucceed(command: Command): Boolean {
        val trackedCommand = command as? ExecutionTrackedCommand ?: return true
        val ok = trackedCommand.wasSuccessful()
        if (!ok && command is ReportsFailure) eventSystem.publish(EditorError(command.errorTitleKey, command.getFailureReason()))
        return ok
    }
}

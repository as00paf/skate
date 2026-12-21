package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.QuestAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.QuestOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import kotlinx.serialization.json.Json

/**
 * Runs the Quests window's edits and debug buttons through the `quests.*` operations the CLI and MCP run too, each
 * one undo step.
 */
class QuestActionHandler(eventSystem: EventSystem, private val session: EditorSession) {
    private val engine = session.engine

    init {
        eventSystem.subscribe<QuestAction.Define> {
            run(QuestOps.define, Json.encodeToJsonElement(QuestSet.serializer(), it.set))
        }
        eventSystem.subscribe<QuestAction.Start> { run(QuestOps.start, it.quest) }
        eventSystem.subscribe<QuestAction.Complete> {
            run(QuestOps.complete, QuestOps.ObjectiveArgs(it.quest, it.objective))
        }
        eventSystem.subscribe<QuestAction.Fail> { run(QuestOps.fail, it.quest) }
        eventSystem.subscribe<QuestAction.Reset> { run(QuestOps.reset, it.quest) }
    }

    private fun <A> run(op: Operation<A>, args: A) {
        val result = op.runInEditor(session, args)
        if (result is OpResult.Failed) engine.logger.logEditor(result.message, LogLevel.ERROR)
    }
}

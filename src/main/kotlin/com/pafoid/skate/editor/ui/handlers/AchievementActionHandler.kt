package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.AchievementAction
import com.pafoid.skate.editor.operations.AchievementOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.changed
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService.LogLevel

/**
 * Runs the Achievements window's Unlock and Reset buttons through the `achievements.unlock` and
 * `achievements.reset` operations the CLI and MCP run too, each one undo step.
 */
class AchievementActionHandler(eventSystem: EventSystem, private val session: EditorSession) {
    private val engine = session.engine

    init {
        eventSystem.subscribe<AchievementAction.Unlock> {
            run(AchievementOps.unlock, it.id, "achievements.log.unlocked", it.id)
        }
        eventSystem.subscribe<AchievementAction.Reset> { event ->
            val key = if (event.id == null) "achievements.log.reset_all" else "achievements.log.reset"
            run(AchievementOps.reset, event.id, key, event.id.orEmpty())
        }
    }

    private fun <A> run(op: Operation<A>, args: A, key: String, name: String) {
        val result = op.runInEditor(session, args)
        if (result is OpResult.Failed) {
            engine.logger.logEditor(result.message, LogLevel.ERROR)
        } else if (result.changed) {
            engine.logger.logEditor(engine.stringManager.getString(key, name), LogLevel.INFO)
        }
    }
}

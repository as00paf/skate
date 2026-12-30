package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectAiFilesOps
import com.pafoid.skate.engine.assets.serialization.int
import com.pafoid.skate.engine.assets.serialization.strings
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

class AiFilesUpdate(
    private val session: EditorSession,
    private val events: EventSystem = session.engine.eventSystem,
    private val logger: LoggerService = session.engine.logger,
    private val strings: StringManager = session.engine.stringManager,
) {
    fun run(): OpResult {
        val result = session.run(ProjectAiFilesOps.update, false)
        when (result) {
            is OpResult.Ok -> report(result.data.jsonObject)
            is OpResult.Failed ->
                logger.logEditor(strings.getString("msg.ai_files.failed", result.message), LogLevel.ERROR)
        }
        return result
    }

    private fun report(data: JsonObject) {
        val written = data.strings("written")
        val kept = data.strings("kept")
        val deleted = data.strings("deleted")
        val unchanged = data.int("unchanged") ?: 0
        val updated = strings.getString("msg.ai_files.updated", written.size, unchanged, deleted.size)
        logger.logEditor(updated)
        session.toast(if (kept.isEmpty()) updated else strings.getString("toast.ai_files.kept", kept.size), false)
        if (kept.isNotEmpty()) {
            logger.logEditor(strings.getString("msg.ai_files.kept", kept.joinToString()), LogLevel.WARN)
        }
        if (written.isNotEmpty() || deleted.isNotEmpty() || kept.isNotEmpty()) {
            events.publish(FileSystemEvent.FileSystemChangedEvent(null))
        }
    }
}

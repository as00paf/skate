package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectAiFilesOps
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * File > Update AI files (docs/design/CLI-5.md): runs `project.updateAiFiles` (the CLI's `skate ai update`) on the
 * open project and reports the result in the Console. Files the user changed are kept, so this never uses `force`.
 */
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
        fun list(key: String) = data[key]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        val written = list("written")
        val kept = list("kept")
        val deleted = list("deleted")
        val unchanged = data["unchanged"]?.jsonPrimitive?.int ?: 0
        logger.logEditor(strings.getString("msg.ai_files.updated", written.size, unchanged, deleted.size))
        if (kept.isNotEmpty()) {
            logger.logEditor(strings.getString("msg.ai_files.kept", kept.joinToString()), LogLevel.WARN)
        }
        // The project browser shows the new files.
        if (written.isNotEmpty() || deleted.isNotEmpty() || kept.isNotEmpty()) {
            events.publish(FileSystemEvent.FileSystemChangedEvent(null))
        }
    }
}

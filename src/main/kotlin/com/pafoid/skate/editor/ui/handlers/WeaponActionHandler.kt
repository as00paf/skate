package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.WeaponAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.WeaponOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import kotlinx.serialization.json.Json

/** Runs the Weapons window's edits through the `weapon.define` operation the CLI and MCP run too. */
class WeaponActionHandler(eventSystem: EventSystem, private val session: EditorSession) {
    init {
        eventSystem.subscribe<WeaponAction.Define> {
            val result = WeaponOps.define.runInEditor(session, Json.encodeToJsonElement(WeaponSet.serializer(), it.set))
            if (result is OpResult.Failed) session.engine.logger.logEditor(result.message, LogLevel.ERROR)
        }
    }
}

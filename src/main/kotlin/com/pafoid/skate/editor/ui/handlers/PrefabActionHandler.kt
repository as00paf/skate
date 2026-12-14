package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.PrefabAction
import com.pafoid.skate.editor.operations.ComponentOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.PrefabOps
import com.pafoid.skate.editor.operations.runFromEditor
import com.pafoid.skate.engine.core.EventSystem

/** The prefab instance inspector's Revert, Apply and Revert all, and opening `.prefab` files in a prefab stage. */
class PrefabActionHandler(eventSystem: EventSystem, session: EditorSession) {
    init {
        eventSystem.subscribe<PrefabAction.RevertOverride> { event ->
            PrefabOps.revertOverrides.runFromEditor(session, PrefabOps.Overrides(ComponentOps.LiveOwner(event.instance), listOf(event.key), event.asset))
        }
        eventSystem.subscribe<PrefabAction.RevertAll> { event ->
            PrefabOps.revertOverrides.runFromEditor(session, PrefabOps.Overrides(ComponentOps.LiveOwner(event.instance), asset = event.asset))
        }
        eventSystem.subscribe<PrefabAction.ApplyOverrides> { event ->
            PrefabOps.applyOverrides.runFromEditor(session, PrefabOps.Overrides(ComponentOps.LiveOwner(event.instance), event.keys, event.asset))
        }
        eventSystem.subscribe<PrefabAction.OpenEditScene> { event -> session.engine.sceneManager.openPrefab(event.file) }
    }
}

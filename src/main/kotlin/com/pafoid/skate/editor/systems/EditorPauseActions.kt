package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.save.defaultSaveDirectory
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ui.PauseMenuActions

/**
 * The runtime pause menu's Restart and Quit in editor Play (GUI-09), as the viewport toolbar does them:
 * Restart = Reset to the pre-play state and keep playing, Quit = Stop (EDT-45). Save and Load (GUI-27) use the open
 * project's save folder, the one its exported game uses ([defaultSaveDirectory] of the project name).
 */
object EditorPauseActions {
    fun install(actions: PauseMenuActions, events: EventSystem, saveDirectory: (String) -> java.io.File = ::defaultSaveDirectory) {
        val useProject = { name: String -> actions.useSaves(GameSaves(SaveGameStore(saveDirectory(name)))) }
        events.subscribe<ProjectEvent.Opened> { useProject(it.project.name) }
        events.subscribe<ProjectEvent.Created> { useProject(it.project.name) }
        events.subscribe<ProjectEvent.Closed> { actions.useSaves(null) }
        actions.restart = {
            events.publish(PlayModeAction.Reset)
            events.publish(PlayModeAction.Play)
        }
        actions.quit = { events.publish(PlayModeAction.Stop) }
    }
}

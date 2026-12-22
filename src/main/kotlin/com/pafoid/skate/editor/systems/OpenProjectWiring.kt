package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.project.Project

/**
 * What follows the open project outside any window: its saved mix plays at once, and the Animator inspector lists the
 * project's controllers.
 */
object OpenProjectWiring {
    fun subscribe(
        events: EventSystem,
        audio: AudioEngine,
        catalog: AnimatorControllerCatalog = AnimatorControllerCatalog.shared,
    ) {
        events.subscribe<ProjectEvent.Opened> { event ->
            audio.applyConfig(event.project.gameplaySettings.audio.toConfig())
            catalog.projectRoot = root(event.project)
        }
        events.subscribe<ProjectEvent.Created> { catalog.projectRoot = root(it.project) }
        events.subscribe<ProjectEvent.Closed> { catalog.projectRoot = null }
    }

    private fun root(project: Project) = project.getProjectFile().absoluteFile.parentFile
}

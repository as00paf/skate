package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.engine.assets.video.DesktopVideoStore
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.platform.FileBrowser
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.replay.ReplayVideoExport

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

    fun subscribeReplayVideos(events: EventSystem, video: ReplayVideoExport) {
        video.showInFolder = FileBrowser::reveal
        events.subscribe<ProjectEvent.Opened> { video.store = DesktopVideoStore(it.project.name) }
        events.subscribe<ProjectEvent.Created> { video.store = DesktopVideoStore(it.project.name) }
        events.subscribe<ProjectEvent.Closed> { video.store = null }
    }

    private fun root(project: Project) = project.getProjectFile().absoluteFile.parentFile
}

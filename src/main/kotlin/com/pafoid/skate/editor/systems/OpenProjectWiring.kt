package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.engine.assets.video.DesktopVideoStore
import com.pafoid.skate.engine.assets.video.replayVideosDirectory
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.core.Engine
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
        events.subscribe<ProjectEvent.Reloaded> { audio.applyConfig(it.project.gameplaySettings.audio.toConfig()) }
        events.subscribe<ProjectEvent.Created> { catalog.projectRoot = root(it.project) }
        events.subscribe<ProjectEvent.Closed> { catalog.projectRoot = null }
    }

    fun subscribeReplayVideos(events: EventSystem, video: ReplayVideoExport) {
        video.showInFolder = FileBrowser::reveal
        video.sliceMillis = EXPORT_SLICE_MILLIS
        events.subscribe<ProjectEvent.Opened> { video.store = videoStore(it.project) }
        events.subscribe<ProjectEvent.Reloaded> { video.store = videoStore(it.project) }
        events.subscribe<ProjectEvent.Created> { video.store = videoStore(it.project) }
        events.subscribe<ProjectEvent.Closed> { video.store = null }
    }

    fun replayOptionsChanged(engine: Engine, project: Project) {
        val moved = engine.replayOptions.outputFolder != project.replay.outputFolder
        engine.replayOptions = project.replay
        if (moved && engine.replayVideo.store != null) engine.replayVideo.store = videoStore(project)
    }

    private fun videoStore(project: Project) =
        DesktopVideoStore(project.name, replayVideosDirectory(project.replay.outputFolder))

    private fun root(project: Project) = project.getProjectFile().absoluteFile.parentFile
}

private const val EXPORT_SLICE_MILLIS = 20L

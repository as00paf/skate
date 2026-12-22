package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.replay.ReplayExportRequest
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.ui.replay.ReplayPass
import com.pafoid.skate.engine.ui.replay.ReplayVideoExport
import com.pafoid.skate.engine.ui.replay.ReplayVideoPasses
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OpenProjectReplayVideosTest {
    private object Passes : ReplayVideoPasses {
        override val isAvailable = true
        override fun encoder(): VideoEncoder = error("not used")
        override fun sound(request: ReplayExportRequest, wav: File): ReplayPass? = null
        override fun video(request: ReplayExportRequest, encoder: VideoEncoder): ReplayPass = error("not used")
    }

    @Test
    fun Videos_CanBeExported_WhileAProjectIsOpen() {
        val events = EventSystem()
        val video = ReplayVideoExport(Passes, { true }, { _, e -> throw e })
        OpenProjectWiring.subscribeReplayVideos(events, video)
        assertFalse(video.isAvailable)
        val project = Project("GUI59 no such game", projectPath = "", defaultScene = "", scenesPath = emptyList())

        events.publish(ProjectEvent.Opened(project))
        assertTrue(video.isAvailable)
        assertNotNull(video.showInFolder)
        events.publish(ProjectEvent.Closed(project))
        assertFalse(video.isAvailable)
        video.close()
    }
}

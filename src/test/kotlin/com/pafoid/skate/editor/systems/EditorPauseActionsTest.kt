package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.ui.PauseMenuActions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** GUI-09: in editor Play the pause menu's Restart restarts Play and Quit stops it, like the viewport toolbar. */
class EditorPauseActionsTest {
    private val events = EventSystem()
    private val published = mutableListOf<Event>()
    @TempDir
    lateinit var saves: File
    private val folders = mutableListOf<String>()
    private val actions = PauseMenuActions().also {
        EditorPauseActions.install(it, events) { name -> folders += name; File(saves, name) }
    }

    init {
        events.subscribe(PlayModeAction.Reset::class) { published += it }
        events.subscribe(PlayModeAction.Play::class) { published += it }
        events.subscribe(PlayModeAction.Stop::class) { published += it }
    }

    @Test
    fun Restart_ResetsToThePrePlaySnapshotAndKeepsPlaying() {
        actions.restart()
        assertEquals(listOf(PlayModeAction.Reset, PlayModeAction.Play), published)
    }

    @Test
    fun Quit_Stops() {
        actions.quit()
        assertEquals(listOf<Event>(PlayModeAction.Stop), published)
    }

    @Test
    fun SaveAndLoad_UseTheOpenProjectsSaveFolder_UntilItCloses() {
        assertNull(actions.save, "no project: Save is disabled")
        val project = Project(name = "Showcase", projectPath = "Showcase.skateproject", defaultScene = "", scenesPath = emptyList())
        events.publish(ProjectEvent.Opened(project))
        assertEquals(listOf("Showcase"), folders)
        actions.save!!(Scene("Level"))
        assertTrue(File(saves, "Showcase/${PauseMenu.SAVE_SLOT}.sksave").isFile)
        assertTrue(actions.load!!(Scene("Level")))

        events.publish(ProjectEvent.Closed(project))
        assertNull(actions.save)
        assertNull(actions.load)

        events.publish(ProjectEvent.Created(project))
        assertEquals(listOf("Showcase", "Showcase"), folders)
    }
}

package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.events.EditorFocused
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.engine.core.EventSystem
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ProjectFilesOnFocusTest {
    @TempDir
    lateinit var dir: File

    private val events = EventSystem()
    private val waiting = ArrayDeque<() -> Unit>()
    private var held = false
    private var project: File? = null
    private var changed = 0
    private val executor = object : StepExecutor {
        override fun background(block: () -> Unit) {
            if (held) waiting += block else block()
        }

        override fun main(block: () -> Unit) = block()
    }

    private fun open(root: File) {
        project = root
        events.publish(ProjectEvent.Opened(mockk()))
    }

    private fun start() {
        ProjectFilesOnFocus(events, { project }, executor).start()
        events.subscribe<FileSystemEvent.FileSystemChangedEvent> { changed++ }
        File(dir, "Assets/Models").mkdirs()
        open(dir)
    }

    private fun focus() = events.publish(EditorFocused)

    @Test
    fun Focus_AnnouncesAddedAndRemovedFilesOnce() {
        start()
        focus()
        assertEquals(0, changed)

        val added = File(dir, "Assets/Models/chair.glb").apply { writeText("x") }
        focus()
        focus()
        assertEquals(1, changed)

        added.delete()
        focus()
        assertEquals(2, changed)
    }

    @Test
    fun Focus_IgnoresTheEditorsOwnFilesAndAnotherProject() {
        start()
        File(dir, ".skate/cache/thumb.png").apply { parentFile.mkdirs() }.writeText("x")
        File(dir, "build/classes/A.class").apply { parentFile.mkdirs() }.writeText("x")
        focus()
        assertEquals(0, changed)

        open(File(dir, "Assets"))
        focus()
        assertEquals(0, changed)
    }

    @Test
    fun Focus_DuringALook_LooksAgain() {
        start()
        held = true
        focus()
        focus()
        waiting.removeFirst()()
        File(dir, "Assets/late.png").writeText("x")
        waiting.removeFirst()()
        assertEquals(1, changed)
    }
}

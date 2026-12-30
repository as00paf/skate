package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.mocap.FakeModelFetcher
import com.pafoid.skate.editor.animation.mocap.MediaPipeBackend
import com.pafoid.skate.editor.animation.mocap.MocapProcessRunner
import com.pafoid.skate.editor.animation.mocap.VideoToAnimationController
import com.pafoid.skate.editor.animation.mocap.fakeModels
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.settings.MocapSettings
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

class VideoToAnimationSetupTest {
    @TempDir lateinit var dir: File

    private val fetcher = FakeModelFetcher()
    private val jobs = ArrayDeque<() -> Unit>()
    private val shown = HashSet<String>()
    private var launches = 0

    @BeforeEach
    fun setup() {
        ImGuiTestHarness.open(theme = "dark")
    }

    @AfterEach
    fun teardown() {
        ImGuiTestHarness.close()
    }

    private fun window(): VideoToAnimationWindow {
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg<String>().also { shown += it } }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg<String>().also { shown += it } }
        val runner = MocapProcessRunner({ _, _ ->
            launches++
            throw IOException("CreateProcess error=2")
        })
        val models = fakeModels(dir, fetcher)
        val controller = VideoToAnimationController(
            backend = MediaPipeBackend(runner, { MocapSettings() }, models, { File(dir, "extract.py") }),
            workDir = { dir },
            animationsDir = { dir },
            targetSkeleton = { null },
            loadAnimationFile = { error("not used") },
            saveClip = { _, _ -> },
            onCreated = {},
            background = { jobs += it },
            main = { it() },
        )
        val engine = mockk<Engine>(relaxed = true) { every { stringManager } returns strings }
        val projects = mockk<ProjectManager>(relaxed = true) { every { getProjectDirectory() } returns dir }
        val editor = mockk<Editor>(relaxed = true)
        return VideoToAnimationWindow(engine, editor, projects, controller).also { it.isOpen.set(true) }
    }

    private fun frame(window: VideoToAnimationWindow) {
        shown.clear()
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(0f, 0f)
            ImGui.setNextWindowSize(600f, 400f)
            window.imgui()
        }
    }

    @Test
    fun FirstOpening_WithoutPython_SaysSoAndDownloadsNothing() {
        val window = window()
        repeat(3) { frame(window) }
        assertEquals(1, jobs.size, "one check for one opening")
        assertEquals(0, launches, "the check does not run on the UI thread")
        assertTrue("lbl.mocap.setup_checking" in shown)

        jobs.removeFirst()()
        frame(window)
        assertTrue("hint.mocap.install_python" in shown)
        assertFalse("lbl.mocap.setup_checking" in shown)
        assertEquals(0, fetcher.fetches, "no download")

        window.onClosed()
        frame(window)
        assertEquals(1, jobs.size, "the next opening looks again: Python may be installed by now")
    }
}

package com.pafoid.skate.editor.ui.windows.settings

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.ui.actions.ImportCacheActions
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.cooked.ImportCache
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ImportCachePageTest {
    @TempDir
    lateinit var project: File

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    private val shown = mutableSetOf<String>()
    private var openProject: File? = null
    private val pending = ArrayDeque<suspend CoroutineScope.() -> Unit>()
    private val toasts = mutableListOf<String>()
    private val assets = mockk<AssetsManager>(relaxed = true)
    private val session = mockk<EditorSession>(relaxed = true) {
        every { projects.getProjectDirectory() } answers { openProject }
        every { engine.jobSystem.runIO(any()) } answers {
            pending += firstArg<suspend CoroutineScope.() -> Unit>()
            Job()
        }
        every { engine.jobSystem.runOnMain(any()) } answers {
            val block = firstArg<suspend CoroutineScope.() -> Unit>()
            runBlocking { block() }
            Job()
        }
        every { engine.assetsManager } returns assets
        every { engine.stringManager } returns keyStrings(shown)
        every { toast } returns { message, _ -> toasts += message }
    }
    private val blends = mutableListOf<File>()
    private val actions = ImportCacheActions(session) { blends += it }
    private val page = ImportCachePage(keyStrings(shown), actions) {}

    @AfterEach
    fun reset() {
        UiProbe.active = false
    }

    private fun work() {
        while (pending.isNotEmpty()) runBlocking { pending.removeFirst()() }
    }

    private fun frame(): Set<String> {
        shown.clear()
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(0f, 0f)
            ImGui.setNextWindowSize(600f, 300f)
            ImGui.begin("page")
            page.render()
            ImGui.end()
        }
        UiProbe.endFrame()
        return shown.toSet()
    }

    private fun clickClear() {
        UiProbe.active = true
        frame()
        val button = UiProbe.lastFrame.single { "btn.settings.import_cache.clear" in it.node.keys }
        val io = ImGui.getIO()
        io.addMousePosEvent((button.minX + button.maxX) / 2f, (button.minY + button.maxY) / 2f)
        frame()
        io.addMouseButtonEvent(0, true)
        frame()
        io.addMouseButtonEvent(0, false)
        frame()
    }

    @Test
    fun NoProject_ShowsNoClearButton() {
        val keys = frame()
        assertTrue("settings.editor.import_cache.no_project" in keys)
        assertFalse("btn.settings.import_cache.clear" in keys)
    }

    @Test
    fun Clear_RunsOffTheUiThread_AndEmptiesTheCache() {
        openProject = project
        val cache = ImportCache.shared(project)
        cache.write(ImportCache.Kind.FONT, "a".repeat(64), ByteArray(2048))
        cache.flush()
        assertTrue("settings.editor.import_cache.measuring" in frame())
        work()
        assertTrue("settings.editor.import_cache.size" in frame())

        clickClear()
        assertTrue("settings.editor.import_cache.clearing" in frame())
        assertTrue(cache.sizeOnDisk > 0, "the UI thread deleted the cache")
        work()

        val after = frame()
        assertTrue("settings.editor.import_cache.cleared" in after, after.toString())
        assertTrue("settings.editor.import_cache.empty" in after, after.toString())
        assertEquals(0, cache.sizeOnDisk)
    }

    @Test
    fun Reimport_ReloadsALoadedModel_AndLeavesBlendFilesToBlender() {
        openProject = project
        val model = File(project, "box.obj").apply { writeText("v 0 0 0") }
        every { assets.reimportModel(model) } returns true
        actions.reimport(model)
        verify(exactly = 0) { assets.reimportModel(any()) }
        work()
        verify(exactly = 1) { assets.reimportModel(model) }
        assertEquals(listOf("toast.reimport.reloading"), toasts)

        val blend = File(project, "box.blend")
        actions.reimport(blend)
        assertEquals(listOf(blend), blends)
        assertTrue(ImportCacheActions.canReimport(blend) && ImportCacheActions.canReimport(File("a.png")))
        assertFalse(ImportCacheActions.canReimport(File("a.ogg")))
    }
}

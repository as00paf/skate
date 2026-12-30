package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.automation.UiScript
import com.pafoid.skate.editor.automation.UiScriptRunner
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class SceneHierarchyRevealTest {
    private val scene = Scene("Reveal")
    private val rows = (0 until 40).map { GameObject("Row%02d".format(it)) }
    private val park = GameObject("Park")
    private val ramp = GameObject("Ramp")
    private val rail = GameObject("Rail")
    private lateinit var window: SceneHierarchyWindow
    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @BeforeEach
    fun setup() {
        rows.forEach { scene.addChild(it) }
        scene.addChild(park)
        park.addChild(ramp)
        ramp.addChild(rail)
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns EventSystem()
            every { sceneManager.currentScene } returns scene
        }
        window = SceneHierarchyWindow(engine).also { it.isOpen.set(true) }
        frames()
    }

    private fun frames(n: Int = 3) = repeat(n) {
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(20f, 20f)
            ImGui.setNextWindowSize(400f, 320f)
            window.imgui()
        }
    }

    @Test
    fun ShowSelected_OpensTheParents_AndScrollsToTheRow() {
        assertFalse(rail in window.drawnRowsLastFrame, "closed under Park › Ramp")
        assertEquals(0f, window.tableScrollLastFrame.first)

        scene.selectedGameObject = rail // picked in the viewport
        assertTrue(window.revealSelected(scene))
        frames()
        val drawn = window.drawnRowsLastFrame
        assertTrue(drawn.containsAll(listOf(park, ramp, rail)), "parents opened: $drawn")
        val (scroll, max) = window.tableScrollLastFrame
        assertTrue(scroll > 0f && scroll <= max, "scrolled down to the row: $scroll of $max")
    }

    @Test
    fun ShowSelected_ClearsASearchThatHidesTheRow_AndDoesNothingWithoutASelection() {
        assertFalse(window.revealSelected(scene), "nothing selected")
        window.searchQuery.set("Row1")
        scene.selectedGameObject = rail
        assertTrue(window.revealSelected(scene))
        assertEquals("", window.searchQuery.get())
        frames()
        assertTrue(rail in window.drawnRowsLastFrame)

        window.searchQuery.set("rai")
        assertTrue(window.revealSelected(scene))
        assertEquals("rai", window.searchQuery.get(), "a search that shows the row is kept")
    }

    private fun search(text: String) {
        window.searchQuery.set(text)
        frames()
    }

    @Test
    fun Search_FindsAnObjectUnderACollapsedParent_AndClearingItRestoresTheTree() {
        val before = window.drawnRowsLastFrame
        assertFalse(ramp in before, "Park is collapsed")

        search("rail")
        assertEquals(listOf(park, ramp, rail), window.drawnRowsLastFrame)

        search("")
        assertEquals(before, window.drawnRowsLastFrame)

        window.expandAll(scene)
        frames()
        window.collapseAll(scene)
        frames()
        assertEquals(before, window.drawnRowsLastFrame)
    }

    @Test
    fun Search_KeepsTheParentsThatWereOpen_AndClosesOnlyTheOthers() {
        scene.selectedGameObject = ramp
        window.revealSelected(scene)
        frames()
        val before = window.drawnRowsLastFrame
        assertTrue(ramp in before && rail !in before, "Park is open and Ramp is collapsed: $before")

        search("rail")
        assertEquals(listOf(park, ramp, rail), window.drawnRowsLastFrame)
        search("ra")
        search("no such object")
        search("")
        assertEquals(before, window.drawnRowsLastFrame)
    }

    private fun runScript(step: String): List<String> {
        val log = mutableListOf<String>()
        UiProbe.active = true
        val script = UiScript.parse(step)
        val runner = UiScriptRunner(script, { UiProbe.lastFrame }, mockk(relaxed = true), { UiProbe.reveal = it }) {
            log += it
        }
        try {
            var left = 300
            while (runner.state == UiScriptRunner.State.RUNNING && left-- > 0) {
                ImGuiTestHarness.frame {
                    ImGui.setNextWindowPos(20f, 20f)
                    ImGui.setNextWindowSize(400f, 320f)
                    UiProbe.scope("window.hierarchy") { window.imgui() }
                }
                UiProbe.endFrame()
                runner.frame(1f / 60f)
            }
        } finally {
            UiProbe.active = false
        }
        return log
    }

    @Test
    fun Script_OpensTheParentsOfTheNestedRowItNames_AndScrollsToIt() {
        val log = runScript("""{"op":"wait","path":"window.hierarchy/Rail"}""")
        assertTrue(log.last().startsWith("done"), "$log")
        assertTrue(rail in window.drawnRowsLastFrame)
        assertTrue(window.tableScrollLastFrame.first > 0f)
    }

    @Test
    fun Script_OpensTheParentsOfARowWhoseButtonItNames() {
        val log = runScript("""{"op":"wait","path":"window.hierarchy/Rail/tbl.hierarchy.visibility"}""")
        assertTrue(log.last().startsWith("done"), "$log")
    }

    @Test
    fun Script_NamingSeveralClosedRows_OpensNone_UnlessAParentTellsThemApart() {
        park.addChild(GameObject("Bench").apply { addChild(GameObject("Rail")) })
        val before = window.drawnRowsLastFrame
        val log = runScript("""{"op":"wait","path":"window.hierarchy/Rail"}""")
        val paths = "window.hierarchy/Park/Ramp/Rail, window.hierarchy/Park/Bench/Rail"
        assertTrue(log.any { it.endsWith("matches 2 rows under closed parents: $paths") }, "$log")
        assertEquals(before, window.drawnRowsLastFrame)

        val named = runScript("""{"op":"wait","path":"window.hierarchy/Ramp/Rail"}""")
        assertTrue(named.last().startsWith("done"), "$named")
        assertTrue(rail in window.drawnRowsLastFrame)
    }

    @Test
    fun ExpandAll_OpensEveryLevel() {
        window.expandAll(scene)
        frames()
        assertEquals(rows + listOf(park, ramp, rail), window.drawnRowsLastFrame)
    }

    @Test
    fun ShowSelected_HasNoRowForRuntimeOnlyOrOtherScenes() {
        val scatter = GameObject("Scatter").apply { isRuntimeOnly = true }
        park.addChild(scatter)
        assertNull(HierarchyReveal.ancestorsToOpen(scene, scatter))
        val elsewhere = GameObject("Elsewhere").also { Scene("Other").addChild(it) }
        assertNull(HierarchyReveal.ancestorsToOpen(scene, elsewhere))
        assertEquals(listOf(park, ramp), HierarchyReveal.ancestorsToOpen(scene, rail), "outermost first")
        assertEquals(emptyList<GameObject>(), HierarchyReveal.ancestorsToOpen(scene, park))
    }
}

package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-128: the Hierarchy's "show selected" button on the real window (headless ImGui frames): an object selected in
 * the viewport, deep under closed parents and far down the list, gets its parents opened and its row scrolled into view.
 */
class SceneHierarchyRevealTest {
    private val scene = Scene("Reveal")
    private val rows = (0 until 40).map { GameObject("Row%02d".format(it)) }
    private val park = GameObject("Park")
    private val ramp = GameObject("Ramp")
    private val rail = GameObject("Rail")
    private lateinit var window: SceneHierarchyWindow
    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        ImGuiStyleManager.sync("dark")

        rows.forEach { scene.addChild(it) }
        scene.addChild(park)
        park.addChild(ramp)
        ramp.addChild(rail)
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns EventSystem()
            every { sceneManager.currentScene } returns scene
        }
        window = SceneHierarchyWindow(engine, mockk(relaxed = true)).also { it.isOpen.set(true) }
        frames()
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun frames(n: Int = 3) = repeat(n) {
        ImGui.newFrame()
        ImGui.setNextWindowPos(20f, 20f)
        ImGui.setNextWindowSize(400f, 320f)
        window.imgui()
        ImGui.render()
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

    @Test
    fun tooltipsExistInEnglishAndFrench() {
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            for (key in listOf("tooltip.hierarchy.reveal_selected", "tooltip.hierarchy.reveal_selected.none")) {
                assertFalse(strings.getString(key).startsWith("!!"), "$locale $key")
            }
        }
    }
}

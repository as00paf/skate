package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.events.ViewportAction.GameObjectSelected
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
import imgui.flag.ImGuiKey
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW
import java.io.File

/** EDT-127, the docs/testing steps on the real Hierarchy window (headless ImGui frames, real key events). */
class SceneHierarchyKeyNavigationRenderTest {
    private val scene = Scene("Nav")
    private val rows = (0 until 30).map { GameObject("Row%02d".format(it)) }
    private val board = GameObject("Board")
    private val deck = GameObject("Deck")
    private val wheel = GameObject("Wheel")
    private val events = EventSystem()
    private lateinit var window: SceneHierarchyWindow
    private var otherWindow = false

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

        rows.take(2).forEach { scene.addChild(it) }
        scene.addChild(board)
        board.addChild(deck)
        board.addChild(wheel)
        rows.drop(2).forEach { scene.addChild(it) }
        events.subscribe(GameObjectSelected::class) { scene.selectedGameObject = it.gameObject }
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg() }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg() }
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns events
            every { sceneManager.currentScene } returns scene
        }
        window = SceneHierarchyWindow(engine, mockk(relaxed = true)).also { it.isOpen.set(true) }
        frames(focus = true)
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun frames(n: Int = 3, focus: Boolean = false, focusOther: Boolean = false) = repeat(n) {
        if (focusOther) otherWindow = true
        ImGui.newFrame()
        ImGui.setNextWindowPos(20f, 20f)
        ImGui.setNextWindowSize(400f, 320f)
        if (focus && it == 0) ImGui.setNextWindowFocus()
        window.imgui()
        if (otherWindow) {
            ImGui.setNextWindowPos(600f, 20f)
            if (focusOther && it == 0) ImGui.setNextWindowFocus()
            ImGui.begin("Viewport")
            ImGui.end()
        }
        ImGui.render()
    }

    private fun press(imguiKey: Int, glfwKey: Int) {
        val io = ImGui.getIO()
        io.addKeyEvent(imguiKey, true)
        io.setKeyEventNativeData(imguiKey, glfwKey, 0) // after the event, as the GLFW backend does: ImGui asserts otherwise
        frames(1)
        io.addKeyEvent(imguiKey, false)
        frames(3)
    }

    private fun down() = press(ImGuiKey.DownArrow, GLFW.GLFW_KEY_DOWN)
    private fun up() = press(ImGuiKey.UpArrow, GLFW.GLFW_KEY_UP)
    private fun left() = press(ImGuiKey.LeftArrow, GLFW.GLFW_KEY_LEFT)
    private fun right() = press(ImGuiKey.RightArrow, GLFW.GLFW_KEY_RIGHT)
    private fun home() = press(ImGuiKey.Home, GLFW.GLFW_KEY_HOME)
    private fun end() = press(ImGuiKey.End, GLFW.GLFW_KEY_END)
    private fun pageDown() = press(ImGuiKey.PageDown, GLFW.GLFW_KEY_PAGE_DOWN)
    private fun pageUp() = press(ImGuiKey.PageUp, GLFW.GLFW_KEY_PAGE_UP)
    private val selected get() = scene.selectedGameObject
    private val scroll get() = window.tableScrollLastFrame

    @Test
    fun HierarchyKeys_UpDownWalkTheRowsAndStopAtTheTop() {
        scene.selectedGameObject = rows[0]
        down()
        assertEquals(rows[1], selected)
        down()
        assertEquals(board, selected)
        up(); up(); up()
        assertEquals(rows[0], selected)
    }

    @Test
    fun HierarchyKeys_EndAndHomeSelectAndScrollIntoView() {
        scene.selectedGameObject = rows[0]
        end()
        assertEquals(rows.last(), selected)
        val (scrollY, maxY) = scroll
        assertTrue(maxY > 0f, "the list must be long enough to scroll")
        assertEquals(maxY, scrollY, 1f)
        home()
        assertEquals(rows[0], selected)
        assertEquals(0f, scroll.first, 1f)
    }

    @Test
    fun HierarchyKeys_PageDownJumpsAndScrollsOnlyAsFarAsNeeded() {
        scene.selectedGameObject = rows[0]
        down()
        assertEquals(0f, scroll.first, "a visible row does not scroll the list")
        pageDown()
        val index = window.drawnRowsLastFrame.indexOf(selected)
        assertTrue(index > 2, "page down moved $index rows")
        pageDown(); pageDown()
        assertTrue(scroll.first > 0f && scroll.first < scroll.second, "scrolled just enough: ${scroll.first} of ${scroll.second}")
        pageUp(); pageUp(); pageUp()
        assertEquals(rows[1], selected, "three pages up undo three pages down")
    }

    @Test
    fun HierarchyKeys_RightExpandsThenEntersLeftReturnsThenCollapses() {
        scene.selectedGameObject = board
        down()
        assertEquals(rows[2], selected, "collapsed children are skipped")
        up()
        right()
        assertEquals(listOf(rows[0], rows[1], board, deck, wheel), window.drawnRowsLastFrame.take(5))
        assertEquals(board, selected)
        right()
        assertEquals(deck, selected)
        left()
        assertEquals(board, selected)
        left()
        assertEquals(listOf(rows[0], rows[1], board, rows[2]), window.drawnRowsLastFrame.take(4))
    }

    @Test
    fun HierarchyKeys_FilteredRowsOnly() {
        window.searchQuery.set("Row0")
        frames()
        scene.selectedGameObject = rows[1]
        down()
        assertEquals(rows[2], selected, "Board does not match the filter")
    }

    @Test
    fun HierarchyKeys_DoNothingWhenAnotherWindowHasFocus() {
        scene.selectedGameObject = rows[0]
        frames(focusOther = true)
        down(); end()
        assertEquals(rows[0], selected)
    }
}

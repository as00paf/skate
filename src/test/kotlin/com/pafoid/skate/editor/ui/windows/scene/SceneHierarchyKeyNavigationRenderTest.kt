package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ObjectControls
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
        val io = ImGuiTestHarness.open(theme = "dark")

        rows.take(2).forEach { scene.addChild(it) }
        scene.addChild(board)
        board.addChild(deck)
        board.addChild(wheel)
        rows.drop(2).forEach { scene.addChild(it) }
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg() }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg() }
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns events
            every { sceneManager.currentScene } returns scene
        }
        window = SceneHierarchyWindow(engine).also { it.isOpen.set(true) }
        frames(focus = true)
    }

    @AfterEach
    fun teardown() {
        EditorViews.reset()
        ImGuiTestHarness.close()
    }

    private fun frames(n: Int = 3, focus: Boolean = false, focusOther: Boolean = false) = repeat(n) {
        if (focusOther) otherWindow = true
        ImGuiTestHarness.frame {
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
        }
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
    fun HierarchyRename_KeepsTheTypedName_WhenTheFieldIsLeftWithAClick() {
        val renamed = ArrayList<String>()
        EditorViews.objects = object : ObjectControls {
            override fun rename(gameObject: GameObject, name: String) {
                renamed += "${gameObject.name} -> $name"
            }
        }
        EditorViews.hierarchy.startRename(rows[0])
        frames()
        val io = ImGui.getIO()
        "Ramp".forEach { io.addInputCharacter(it.code) }
        frames()
        io.addMousePosEvent(1000f, 800f)
        frames(1)
        io.addMouseButtonEvent(0, true)
        frames(1)
        io.addMouseButtonEvent(0, false)
        frames()
        assertEquals(listOf("Row00 -> Ramp"), renamed)
    }

    @Test
    fun HierarchyRename_KeepsEveryCharacterOfALongName() {
        val renamed = ArrayList<String>()
        EditorViews.objects = object : ObjectControls {
            override fun rename(gameObject: GameObject, name: String) {
                renamed += name
            }
        }
        val long = "é".repeat(300)
        rows[0].name = long
        EditorViews.hierarchy.startRename(rows[0])
        frames()
        end()
        ImGui.getIO().addInputCharacter('!'.code)
        frames()
        press(ImGuiKey.Enter, GLFW.GLFW_KEY_ENTER)
        assertEquals(listOf("$long!"), renamed)
    }

    @Test
    fun HierarchyKeys_DoNothingWhenAnotherWindowHasFocus() {
        scene.selectedGameObject = rows[0]
        frames(focusOther = true)
        down(); end()
        assertEquals(rows[0], selected)
    }
}

package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.ActionContext
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiMapSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CreateUiMapTest {
    private val events = EventSystem()
    private val undo = UndoRedoManager(events, mockk(relaxed = true))
    private val scene = Scene("Main")

    init {
        val sceneManager = mockk<SceneManager>(relaxed = true) { every { currentScene } returns scene }
        val engine = mockk<Engine>(relaxed = true) {
            every { eventSystem } returns events
            every { this@mockk.sceneManager } returns sceneManager
            every { gameObjectManager } returns GameObjectManager().also { it.init(scene) }
        }
        EditorViews.engine = engine
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
    }

    @AfterEach
    fun tearDown() = EditorViews.reset()

    private fun menu(kind: UiKind, selected: GameObject? = null): GameObject {
        scene.selectedGameObject = selected
        EditorActions.run("${EditorActions.GROUP_UI}.${kind.name.lowercase()}", ActionContext())
        return scene.selectedGameObject.orFail()
    }

    private fun obj(name: String, x: Float = 0f, z: Float = 0f) =
        GameObject(name).addComponent(Transform(translation = Vector3f(x, 0f, z))).also { scene.addChild(it) }

    private fun UIElementComponent.placed() = checkNotNull(placement) { "no map placed it" }.rect

    private val systems = SystemManager()
    private var started = false

    private fun frame() {
        if (!started) {
            listOf(UiMapSystem(), UiLayoutSystem(screen = { UiScreenSize(1920, 1080) })).forEach { systems.addSystem(it) }
            systems.start()
            systems.loadScene(scene)
            scene.isRunning = true
            started = true
        }
        systems.update(1f / 60f)
    }

    @Test
    fun ElementsCreatedOneAfterAnother_AreSiblings_AndGoInsideAContainer() {
        val leaves = listOf(
            UiKind.TEXT, UiKind.IMAGE, UiKind.BUTTON, UiKind.SLIDER, UiKind.PROGRESS_BAR, UiKind.LIST,
            UiKind.TEXT_INPUT, UiKind.MAP,
        )
        val first = menu(UiKind.TEXT)
        val canvas = first.parent.orFail()
        val made = leaves.fold(first) { selected, kind ->
            menu(kind, selected).also { assertSame(canvas, it.parent, "$kind after ${selected.name}") }
        }

        val panel = menu(UiKind.PANEL, selected = made)
        assertSame(canvas, panel.parent)
        val inside = menu(UiKind.BUTTON, selected = panel)
        assertSame(panel, inside.parent)
        assertSame(panel, menu(UiKind.TEXT, selected = inside).parent)
    }

    @Test
    fun CreateMap_InAnEmptyScene_ShowsThePlayerAtOnce() {
        val map = menu(UiKind.MAP)
        val canvas = scene.children.single()
        assertNotNull(canvas.getComponent<UICanvasComponent>(), "a canvas is created for it")
        assertSame(canvas, map.parent)
        val component = map.requireComponent<UIMapComponent>()
        assertTrue(component.follow, "a minimap by default")
        val player = obj("Hero", x = 120f, z = -40f)
        component.target = player.name
        frame()
        val you = map.children.single { it.name == UiFactory.YOU_MARKER }.requireComponent<UIElementComponent>()
        assertTrue(you.shown)
        assertEquals(150f, you.placed().centerX, 1e-3f, "the minimap is centred on the player")
        assertEquals(150f, you.placed().centerY, 1e-3f)
        player.requireComponent<Transform>().translation.set(130f, 0f, -50f)
        frame()
        assertEquals(150f, you.placed().centerX, 1e-3f)
    }

    @Test
    fun FixedMap_PlacesAMarkerCreatedFromTheMenu_AtItsWorldPosition() {
        val map = menu(UiKind.MAP)
        map.requireComponent<UIMapComponent>().apply {
            follow = false
            minX = -50f; maxX = 50f
            minZ = -50f; maxZ = 50f
        }
        val marker = menu(UiKind.MAP_MARKER, selected = null)
        assertSame(map, marker.parent, "nothing selected: the scene's map")
        marker.requireComponent<UIMapMarkerComponent>().apply { worldX = 25f; worldZ = -25f }
        frame()
        val e = marker.requireComponent<UIElementComponent>()
        assertTrue(e.shown)
        assertEquals(225f, e.placed().centerX, 1e-3f, "300 units for 100 m: +25 m is 3/4 across")
        assertEquals(75f, e.placed().centerY, 1e-3f, "-Z is up")
    }

    @Test
    fun MapMarker_GoesUnderTheSelectedMap() {
        val first = menu(UiKind.MAP)
        val second = menu(UiKind.MAP, selected = scene.children.single())
        val you = second.children.single()
        assertSame(second, menu(UiKind.MAP_MARKER, selected = you).parent, "a marker selected: its map")
        assertSame(first, menu(UiKind.MAP_MARKER, selected = first).parent)
    }

    @Test
    fun MapMarker_WithNoMap_CreatesCanvasAndMap_InOneUndoStep() {
        val marker = menu(UiKind.MAP_MARKER)
        val map = marker.parent.orFail()
        assertTrue(UiFactory.isMap(map))
        assertNotNull(map.parent.orFail().getComponent<UICanvasComponent>())
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertTrue(scene.children.isEmpty())
        undo.redo()
        assertSame(map, marker.parent)
        assertSame(map.parent, scene.children.single())
        assertSame(marker, scene.selectedGameObject)
    }

    @Test
    fun FullScreenMap_IsOpenedAndClosedByTheButtonsPicked() {
        val hud = menu(UiKind.CANVAS)
        val open = menu(UiKind.BUTTON, selected = hud).also { it.name = "OpenMap" }
        val mapCanvas = menu(UiKind.CANVAS)
        mapCanvas.requireComponent<UICanvasComponent>().visible = false
        val map = menu(UiKind.MAP, selected = mapCanvas)
        val close = menu(UiKind.BUTTON, selected = mapCanvas).also { it.name = "CloseMap" }
        map.requireComponent<UIMapComponent>().apply { openButton = open.name; closeButton = close.name }
        frame()
        val canvas = mapCanvas.requireComponent<UICanvasComponent>()
        open.requireComponent<UIButtonComponent>().onClick.orFail().invoke()
        assertTrue(canvas.visible)
        close.requireComponent<UIButtonComponent>().onClick.orFail().invoke()
        assertFalse(canvas.visible)
    }
}

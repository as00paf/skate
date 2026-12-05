package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.systems.UndoRedoManager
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
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths
import java.util.Properties

/**
 * GUI-21: Map and Map Marker in the Create > UI menu. The menu publishes [ViewportAction.CreateUi] for every [UiKind];
 * these tests publish the same event the menu item does and check the result works in the map system.
 */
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
        ViewportActionHandler(engine, undo, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)).init()
    }

    /** What clicking Create > UI > [kind] does with [selected] selected. */
    private fun menu(kind: UiKind, selected: GameObject? = null): GameObject {
        scene.selectedGameObject = selected
        events.publish(ViewportAction.CreateUi(kind, selected))
        return scene.selectedGameObject!!
    }

    private fun obj(name: String, x: Float = 0f, z: Float = 0f) =
        GameObject(name).addComponent(Transform(translation = Vector3f(x, 0f, z))).also { scene.addChild(it) }

    private val systems = SystemManager()
    private var started = false

    /** One game frame with the runtime map and layout systems (started on the first frame, once the scene is built). */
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

    private fun table(name: String): Properties = Properties().apply {
        Files.newBufferedReader(Paths.get("src/main/resources/editor/strings/$name"), Charsets.UTF_8).use { load(it) }
    }

    @Test
    fun TheMenu_ListsMapAndMapMarker_InEnglishAndFrench() {
        assertTrue(UiKind.MAP in UiKind.entries && UiKind.MAP_MARKER in UiKind.entries, "the menu lists UiKind.entries")
        val en = table("gameui.properties")
        val fr = table("gameui_fr.properties")
        UiKind.entries.forEach { kind ->
            val key = "context.create_ui.${kind.name.lowercase()}"
            listOf(key, "$key.tooltip").forEach {
                assertFalse(en.getProperty(it).isNullOrBlank(), "EN $it")
                assertFalse(fr.getProperty(it).isNullOrBlank(), "FR $it")
            }
        }
        assertEquals("Carte", fr.getProperty("context.create_ui.map"))
    }

    @Test
    fun CreateMap_InAnEmptyScene_ShowsThePlayerAtOnce() {
        val map = menu(UiKind.MAP)
        val canvas = scene.children.single()
        assertNotNull(canvas.getComponent<UICanvasComponent>(), "a canvas is created for it")
        assertSame(canvas, map.parent)
        val component = map.getComponent<UIMapComponent>()!!
        assertTrue(component.follow, "a minimap by default")
        // Pick the player in the inspector (scene-object picker, GUI-23), then run a frame
        val player = obj("Hero", x = 120f, z = -40f)
        component.target = player.name
        frame()
        val you = map.children.single { it.name == UiFactory.YOU_MARKER }.getComponent<UIElementComponent>()!!
        assertTrue(you.visible)
        assertEquals(150f, you.x, 1e-3f, "the minimap is centred on the player")
        assertEquals(150f, you.y, 1e-3f)
        // The player moves north-east: the view follows, the marker stays centred
        player.getComponent<Transform>()!!.translation.set(130f, 0f, -50f)
        frame()
        assertEquals(150f, you.x, 1e-3f)
    }

    @Test
    fun FixedMap_PlacesAMarkerCreatedFromTheMenu_AtItsWorldPosition() {
        val map = menu(UiKind.MAP)
        map.getComponent<UIMapComponent>()!!.apply { follow = false; minX = -50f; maxX = 50f; minZ = -50f; maxZ = 50f }
        val marker = menu(UiKind.MAP_MARKER, selected = null)
        assertSame(map, marker.parent, "nothing selected: the scene's map")
        marker.getComponent<UIMapMarkerComponent>()!!.apply { worldX = 25f; worldZ = -25f }
        frame()
        val e = marker.getComponent<UIElementComponent>()!!
        assertTrue(e.visible)
        assertEquals(225f, e.x, 1e-3f, "300 units for 100 m: +25 m is 3/4 across")
        assertEquals(75f, e.y, 1e-3f, "-Z is up")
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
        val map = marker.parent!!
        assertTrue(UiFactory.isMap(map))
        assertNotNull(map.parent!!.getComponent<UICanvasComponent>())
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
        mapCanvas.getComponent<UICanvasComponent>()!!.visible = false
        val map = menu(UiKind.MAP, selected = mapCanvas)
        val close = menu(UiKind.BUTTON, selected = mapCanvas).also { it.name = "CloseMap" }
        map.getComponent<UIMapComponent>()!!.apply { openButton = open.name; closeButton = close.name }
        frame()
        val canvas = mapCanvas.getComponent<UICanvasComponent>()!!
        open.getComponent<UIButtonComponent>()!!.onClick!!.invoke()
        assertTrue(canvas.visible)
        close.getComponent<UIButtonComponent>()!!.onClick!!.invoke()
        assertFalse(canvas.visible)
    }
}

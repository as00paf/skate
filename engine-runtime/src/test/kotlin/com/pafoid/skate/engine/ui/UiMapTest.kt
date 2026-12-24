package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiRect
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.utils.RenderConsts2D.VERTEX_SIZE
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import kotlinx.serialization.encodeToString
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The world <-> map transform, and the map system placing markers from live world positions. */
class UiMapTest {

    private val eps = 1e-4f

    @Test
    fun Transform_MapsCornersAndCentre_WithNorthUp() {
        val t = MapTransform(MapBounds(-30f, -20f, 30f, 20f), 600f, 400f)
        assertEquals(10f, t.scale, eps)
        assertEquals(0f, t.toMapX(-30f), eps)
        assertEquals(600f, t.toMapX(30f), eps)
        assertEquals(0f, t.toMapY(-20f), eps)
        assertEquals(400f, t.toMapY(20f), eps)
        assertEquals(300f, t.toMapX(0f), eps)
        assertEquals(200f, t.toMapY(0f), eps)
    }

    @Test
    fun Transform_KeepsTheAspect_AndCentresInTheMap() {
        val t = MapTransform(MapBounds(-30f, -20f, 30f, 20f), 300f, 300f)
        assertEquals(5f, t.scale, eps)
        assertEquals(0f, t.offsetX, eps)
        assertEquals(50f, t.offsetY, eps)
        assertEquals(UiRectF(0f, 50f, 300f, 200f), t.area)
        assertTrue(t.contains(150f, 150f))
        assertFalse(t.contains(150f, 20f), "the band above the world is not part of the map")
    }

    @Test
    fun Transform_AreasAreSizedAndClipped_ToTheShownPart() {
        val t = MapTransform(mapBoundsAround(0f, 0f, 20f), 200f, 200f)
        assertEquals(UiRectF(80f, 90f, 40f, 20f), t.toMapRect(0f, 0f, 4f, 2f))
        assertEquals(UiRectF(150f, 50f, 50f, 100f), t.clip(t.toMapRect(10f, 0f, 10f, 10f)))
        assertNull(t.clip(t.toMapRect(40f, 0f, 4f, 4f)))
    }

    @Test
    fun Transform_EmptyBounds_DoNotDivideByZero() {
        val t = MapTransform(MapBounds(1f, 1f, 1f, 1f), 100f, 100f)
        assertEquals(0f, t.scale)
        assertEquals(t.offsetX, t.toMapX(5f))
        assertEquals(t.offsetY, t.toMapY(-5f))
    }

    private val manager = SystemManager()
    private val scene = Scene("Level")
    private val player = GameObject("Hero").apply { addComponent(Transform(Vector3f(5f, 0f, -5f))) }

    private fun marker(name: String, x: Float, z: Float, w: Float = 0f, d: Float = 0f, tracks: Boolean = false) =
        GameObject(name).apply {
            addComponent(UIElementComponent(width = 10f, height = 10f))
            addComponent(UIMapMarkerComponent(x, z, w, d, tracks))
        }

    private fun mapCanvas(map: UIMapComponent, vararg markers: GameObject): GameObject {
        val mapGo = GameObject("Map").apply {
            addComponent(UIElementComponent().placed(0f, 0f, 0f, 0f, 200f, 200f))
            addComponent(map)
            markers.forEach { addChild(it) }
        }
        return GameObject("Canvas").apply {
            addComponent(UICanvasComponent(referenceWidth = 1000f, referenceHeight = 1000f))
            addChild(mapGo)
        }
    }

    private fun run(canvas: GameObject) {
        scene.addChild(player)
        scene.addChild(canvas)
        listOf(UiMapSystem(), UiLayoutSystem(screen = { UiScreenSize(1000, 1000) })).forEach { manager.addSystem(it) }
        manager.start()
        manager.loadScene(scene)
        scene.isRunning = true
        repeat(2) { manager.update(1f / 60f) }
    }

    private fun GameObject.element() = checkNotNull(getComponent<UIElementComponent>()) { "$name has no element" }
    private fun GameObject.rect() = element().rect
    private fun GameObject.shown() = element().shown

    @Test
    fun Minimap_KeepsThePlayerInTheCentre_AndShowsOnlyWhatIsAround() {
        val you = marker("You", 0f, 0f, tracks = true)
        val near = marker("Near", 9f, -5f)
        val far = marker("Far", 40f, 0f)
        val pad = marker("Pad", 15f, -5f, w = 10f, d = 4f)
        run(mapCanvas(UIMapComponent(follow = true, viewSize = 20f, target = "Hero"), you, near, far, pad))

        assertEquals(100f, you.rect().centerX, 0.01f)
        assertEquals(100f, you.rect().centerY, 0.01f)
        assertEquals(140f, near.rect().centerX, 0.01f)
        assertFalse(far.shown(), "a marker outside the view is hidden")
        assertTrue(pad.shown())
        assertEquals(UiRectF(150f, 80f, 50f, 40f), pad.rect())
    }

    @Test
    fun FullMap_FollowsThePlayerLive() {
        val you = marker("You", 0f, 0f, tracks = true)
        run(mapCanvas(UIMapComponent(-10f, -10f, 10f, 10f, target = "Hero"), you))
        assertEquals(150f, you.rect().centerX, 0.01f)
        assertEquals(50f, you.rect().centerY, 0.01f)

        player.requireComponent<Transform>().translation.set(-10f, 0f, 10f)
        manager.update(1f / 60f)
        assertEquals(0f, you.rect().centerX, 0.01f)
        assertEquals(200f, you.rect().centerY, 0.01f)
    }

    @Test
    fun FullMap_OpenAndCloseButtons_AndCancelHideItsCanvas() {
        val open = GameObject("Open").apply { addComponent(UIElementComponent()); addComponent(UIButtonComponent("x")) }
        scene.addChild(open)
        val canvas = mapCanvas(UIMapComponent(target = "Hero", openButton = "Open", closeButton = "Close"))
        val close = GameObject("Close").apply { addComponent(UIElementComponent()); addComponent(UIButtonComponent("y")) }
        canvas.addChild(close)
        val c = canvas.requireComponent<UICanvasComponent>()
        c.visible = false
        run(canvas)

        open.requireComponent<UIButtonComponent>().onClick.orFail().invoke()
        assertTrue(c.visible)
        close.requireComponent<UIButtonComponent>().onClick.orFail().invoke()
        assertFalse(c.visible)
        open.requireComponent<UIButtonComponent>().onClick.orFail().invoke()
        c.onCancel.orFail().invoke()
        assertFalse(c.visible)
    }

    @Test
    fun Markers_KeepTheirSavedFields_WhileTheMapPlacesThem() {
        val you = marker("You", 1f, 2f, tracks = true)
        val far = marker("Far", 40f, 0f)
        val pad = marker("Pad", 15f, -5f, w = 10f, d = 4f)
        val markers = listOf(you, far, pad)
        val json = Serializer().json
        fun saved() = markers.map { go ->
            json.encodeToString(go.element()) +
                json.encodeToString(go.getComponent<UIMapMarkerComponent>())
        }
        val before = saved()

        run(mapCanvas(UIMapComponent(follow = true, viewSize = 20f, target = "Hero"), you, far, pad))

        assertEquals(before, saved())
        assertEquals(100f, you.rect().centerX, 0.01f)
    }

    @Test
    fun HiddenInTheFile_AMarkerStillShows_WhenTheMapReachesIt() {
        val near = marker("Near", 5f, -5f).apply { element().visible = false }
        run(mapCanvas(UIMapComponent(follow = true, viewSize = 20f, target = "Hero"), near))
        assertTrue(near.shown(), "older scenes were saved with the visibility the map had computed")
    }

    @Test
    fun RemovedMarker_GoesBackToItsOwnRect() {
        val near = marker("Near", 9f, -5f)
        run(mapCanvas(UIMapComponent(follow = true, viewSize = 20f, target = "Hero"), near))
        assertTrue(UiEditing.isLayoutManaged(near), "the map places it: only its size can be edited")

        near.removeComponent<UIMapMarkerComponent>()
        manager.update(1f / 60f)

        assertFalse(UiEditing.isLayoutManaged(near))
        assertEquals(UiRectF(0f, 0f, 10f, 10f), near.rect())
    }

    @Test
    fun FollowingMarker_MovesWithItsObject_AndHidesWhenItIsDisabledOrRemoved() {
        val enemy = GameObject("Enemy").apply { addComponent(Transform(Vector3f(2f, 0f, 0f))) }
        scene.addChild(enemy)
        val dot = marker("Dot", 7f, 7f).apply {
            requireNotNull(getComponent<UIMapMarkerComponent>()).follows = "Enemy"
        }
        run(mapCanvas(UIMapComponent(-10f, -10f, 10f, 10f, target = "Hero"), dot))
        assertTrue(dot.shown())
        assertEquals(120f, dot.rect().centerX, 0.01f)

        enemy.requireComponent<Transform>().translation.set(-5f, 0f, 5f)
        manager.update(1f / 60f)
        assertEquals(50f, dot.rect().centerX, 0.01f)
        assertEquals(150f, dot.rect().centerY, 0.01f)

        enemy.isEnabled = false
        manager.update(1f / 60f)
        assertFalse(dot.shown(), "disabled")
        enemy.isEnabled = true
        manager.update(1f / 60f)
        assertTrue(dot.shown())

        enemy.destroy()
        manager.update(1f / 60f)
        assertFalse(dot.shown(), "destroyed")
        scene.removeChild(enemy)
        manager.update(1f / 60f)
        assertFalse(dot.shown(), "removed")
    }

    @Test
    fun NoTarget_HidesThePlayerMarker() {
        val you = marker("You", 0f, 0f, tracks = true)
        run(mapCanvas(UIMapComponent(target = "Nobody"), you))
        assertFalse(you.shown())
    }

    private fun GameObject.placement() = requireNotNull(element().placement) { "$name is not placed" }

    private fun facing(name: String, tracks: Boolean = false) = marker(name, 0f, 0f, tracks = tracks)
        .apply { requireComponent<UIMapMarkerComponent>().showsFacing = true }

    private fun assertCentre(x: Float, y: Float, marker: GameObject) {
        assertEquals(x, marker.rect().centerX, 0.01f, "${marker.name} x")
        assertEquals(y, marker.rect().centerY, 0.01f, "${marker.name} y")
    }

    @Test
    fun HeadingUp_TurnsTheMap_SoThePlayerAlwaysFacesUp() {
        player.requireComponent<Transform>().rotation.y = 90f
        val you = facing("You", tracks = true)
        val ahead = marker("Ahead", 10f, -5f)
        val north = marker("North", 5f, -10f)
        val wall = marker("Wall", 10f, -5f, w = 1f, d = 6f)
        val away = marker("Away", 40f, -5f, w = 1f, d = 6f)
        val map = UIMapComponent(follow = true, viewSize = 20f, target = "Hero").apply { headingUp = true }
        run(mapCanvas(map, you, ahead, north, wall, away))

        assertCentre(100f, 100f, you)
        assertEquals(0f, you.placement().angle, eps)
        assertCentre(100f, 50f, ahead)
        assertCentre(50f, 100f, north)
        assertCentre(100f, 50f, wall)
        assertEquals(-Math.PI.toFloat() / 2f, wall.placement().angle, eps)
        assertEquals(UiRectF(0f, 0f, 200f, 200f), wall.placement().clip)
        assertFalse(away.shown(), "outside the view")

        player.requireComponent<Transform>().rotation.y = 180f
        manager.update(1f / 60f)
        assertCentre(150f, 100f, ahead)
        assertCentre(100f, 50f, north)
        assertEquals(0f, you.placement().angle, eps)
    }

    @Test
    fun NorthUp_OnlyTheArrowTurns() {
        val you = facing("You", tracks = true)
        val near = marker("Near", 9f, -5f)
        run(mapCanvas(UIMapComponent(follow = true, viewSize = 20f, target = "Hero"), you, near))
        val quarter = Math.PI.toFloat() / 2f
        mapOf(0f to 2f * quarter, 90f to quarter, 180f to 0f, -90f to -quarter).forEach { (degrees, angle) ->
            player.requireComponent<Transform>().rotation.y = degrees
            manager.update(1f / 60f)
            assertEquals(angle, you.placement().angle, 1e-3f, "facing $degrees")
            assertCentre(140f, 100f, near)
        }
        assertEquals(UiPlacement(near.rect(), true), near.placement(), "a plain marker stays upright")
    }

    @Test
    fun Facing_IsThePlayersAim_ACamerasView_AndTheFollowedObjects() {
        val controller = PlayerController().apply { aimYaw = Math.PI.toFloat() }
        player.addComponent(controller)
        scene.addChild(GameObject("Eye").addComponent(Transform(Vector3f())).addComponent(CameraComponent()))
        val you = facing("You", tracks = true)
        val eye = facing("Eye marker").apply { requireComponent<UIMapMarkerComponent>().follows = "Eye" }
        val lost = facing("Lost").apply { requireComponent<UIMapMarkerComponent>().follows = "Nobody" }
        run(mapCanvas(UIMapComponent(target = "Hero"), you, eye, lost))
        assertEquals(0f, you.placement().angle, 1e-3f, "aims at -Z")
        assertEquals(0f, eye.placement().angle, 1e-3f, "a camera looks along -Z")
        assertFalse(lost.shown())
    }

    @Test
    fun TurnedMarkers_AreDrawnTurned_AndCutToTheMap() {
        player.requireComponent<Transform>().rotation.y = 90f
        val you = facing("You", tracks = true).addComponent(UIImageComponent())
        val wall = marker("Wall", 14.5f, -5f, w = 2f, d = 6f).addComponent(UIImageComponent())
        val map = UIMapComponent(follow = true, viewSize = 20f, target = "Hero").apply { headingUp = true }
        val canvas = mapCanvas(map, you, wall)
        run(canvas)
        val list = UiDrawList()
        UiRenderSystem({ null }, mockk(), { null }, { null }).draw(list, listOf(canvas))

        assertEquals(2, list.quadCount)
        assertEquals(listOf(100f, 95f), list.vertexData.slice(0..1), "the arrow's tip is up")
        assertEquals(UiRect(0, 0, 200, 200), list.batches.last().scissor)
        val wallCorners = (4..7).map { list.vertexData[it * VERTEX_SIZE] to list.vertexData[it * VERTEX_SIZE + 1] }
        assertEquals(70f, wallCorners.minOf { it.first }, 0.01f)
        assertEquals(130f, wallCorners.maxOf { it.first }, 0.01f)
        assertEquals(-5f, wallCorners.minOf { it.second }, 0.01f)
        assertEquals(15f, wallCorners.maxOf { it.second }, 0.01f)

        val node = UiTree.elements(canvas).single { it.go === wall }
        assertTrue(node.covers(72f, 5f), "on the turned wall")
        assertFalse(node.covers(100f, 25f), "only on the upright one")
        assertFalse(node.covers(100f, -2f), "cut off by the map")
    }
}

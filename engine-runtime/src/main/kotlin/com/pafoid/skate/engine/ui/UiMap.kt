package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A world area seen from above: X to the right, Z downwards (so -Z, "north", is at the top of the map). */
data class MapBounds(val minX: Float, val minZ: Float, val maxX: Float, val maxZ: Float) {
    val width: Float get() = maxX - minX
    val depth: Float get() = maxZ - minZ
}

/** A square [size] metres across centred on ([x], [z]): the minimap's view around the player. */
fun mapBoundsAround(x: Float, z: Float, size: Float) = MapBounds(x - size / 2f, z - size / 2f, x + size / 2f, z + size / 2f)

/**
 * World <-> map conversion. [bounds] are fitted into a map of [mapWidth] x [mapHeight] UI units with one
 * uniform scale (no stretching) and centred, so a 60 x 40 m floor in a square minimap leaves bands above and below.
 * Map coordinates have their origin at the map's top-left corner; world -Z is up. With a [turn], [place] and [placeArea]
 * turn the world by that many radians clockwise around the map's centre; the shown [area] stays upright.
 */
class MapTransform(val bounds: MapBounds, val mapWidth: Float, val mapHeight: Float, val turn: Float = 0f) {
    /** UI units per world metre. */
    val scale: Float = if (bounds.width <= 0f || bounds.depth <= 0f) 0f else min(mapWidth / bounds.width, mapHeight / bounds.depth)

    /** Where the bounds start inside the map (the letterbox bands). */
    val offsetX: Float = (mapWidth - bounds.width * scale) / 2f
    val offsetY: Float = (mapHeight - bounds.depth * scale) / 2f

    val area: UiRectF get() = UiRectF(offsetX, offsetY, bounds.width * scale, bounds.depth * scale)

    fun toMapX(worldX: Float): Float = offsetX + (worldX - bounds.minX) * scale
    fun toMapY(worldZ: Float): Float = offsetY + (worldZ - bounds.minZ) * scale

    /** A world rectangle centred on ([x], [z]) with full sizes [width] x [depth], on the map. */
    fun toMapRect(x: Float, z: Float, width: Float, depth: Float): UiRectF {
        val w = width * scale
        val h = depth * scale
        return UiRectF(toMapX(x) - w / 2f, toMapY(z) - h / 2f, w, h)
    }

    /** [rect] cut to the shown [area]; null when nothing of it is visible. */
    fun clip(rect: UiRectF): UiRectF? {
        val a = area
        val left = max(rect.x, a.x)
        val top = max(rect.y, a.y)
        val right = min(rect.right, a.right)
        val bottom = min(rect.bottom, a.bottom)
        return if (right <= left || bottom <= top) null else UiRectF(left, top, right - left, bottom - top)
    }

    /** The map point that shows world ([worldX], [worldZ]), turned. */
    fun place(worldX: Float, worldZ: Float, out: Vector2f = Vector2f()): Vector2f {
        out.set(toMapX(worldX), toMapY(worldZ))
        if (turn == 0f) return out
        val dx = out.x - mapWidth / 2f
        val dy = out.y - mapHeight / 2f
        val sin = sin(turn)
        val cos = cos(turn)
        return out.set(mapWidth / 2f + dx * cos - dy * sin, mapHeight / 2f + dx * sin + dy * cos)
    }

    /** The marker of a world rectangle like [toMapRect]'s, turned and cut to the shown [area]. */
    fun placeArea(x: Float, z: Float, width: Float, depth: Float): UiPlacement {
        val upright = toMapRect(x, z, width, depth)
        if (turn == 0f) return clip(upright).let { UiPlacement(it ?: upright, it != null) }
        val at = place(x, z)
        val reachX = (abs(upright.w * cos(turn)) + abs(upright.h * sin(turn))) / 2f
        val reachY = (abs(upright.w * sin(turn)) + abs(upright.h * cos(turn))) / 2f
        val reach = UiRectF(at.x - reachX, at.y - reachY, 2f * reachX, 2f * reachY)
        val rect = UiRectF(at.x - upright.w / 2f, at.y - upright.h / 2f, upright.w, upright.h)
        return UiPlacement(rect, clip(reach) != null, turn, area)
    }

    fun contains(mapX: Float, mapY: Float): Boolean {
        val a = area
        return mapX >= a.x && mapX <= a.right && mapY >= a.y && mapY <= a.bottom
    }
}

/** How far, in radians clockwise from the top of a north-up map, an arrow points that shows [yaw] (0 = +Z). */
fun mapAngleOfYaw(yaw: Float): Float = MotionMath.wrapAngle(PI.toFloat() - yaw)

/**
 * A map widget on a UI element: its [UIMapMarkerComponent] children are placed from world positions every
 * frame. With [follow], it is a minimap: a [viewSize]-metre square centred on the target. Otherwise it shows the world
 * rectangle [minX]..[maxX] x [minZ]..[maxZ].
 *
 * With [headingUp], a minimap also turns so that the way the target faces is always up; otherwise north (-Z) is.
 *
 * The target ("the player") is the object named [target], else the first object with a [PlayerController].
 * A full-screen map lives on its own (usually modal, hidden) canvas: [openButton] names a button anywhere in the scene
 * that shows that canvas, [closeButton] a button that hides it; cancel (Esc / gamepad B) hides it too.
 */
@Serializable
class UIMapComponent(
    @Range(step = 0.5) var minX: Float = -50f,
    @Range(step = 0.5) var minZ: Float = -50f,
    @Range(step = 0.5) var maxX: Float = 50f,
    @Range(step = 0.5) var maxZ: Float = 50f,
    var follow: Boolean = false,
    @Range(min = 1.0, max = 10_000.0, step = 0.5) var viewSize: Float = 30f,
    @GameObjectRef var target: String = "",
    @GameObjectRef var openButton: String = "",
    @GameObjectRef var closeButton: String = "",
) : Component() {
    var headingUp: Boolean = false

    fun bounds(targetX: Float, targetZ: Float): MapBounds =
        if (follow) mapBoundsAround(targetX, targetZ, viewSize) else MapBounds(minX, minZ, maxX, maxZ)
}

/**
 * A marker on the parent [UIMapComponent]: a point of interest at ([worldX], [worldZ]), the live position of the object
 * named [follows], or, with [tracksTarget], that of the map's target. A marker whose object is not in the scene, or is
 * disabled, is hidden. With a [worldWidth] and [worldDepth], the marker covers that world area
 * (an area pad); otherwise it keeps its own UI size. Markers outside the shown area are hidden; areas are cut to it.
 *
 * With [showsFacing], a marker that tracks the target or follows an object turns to where that object faces: its image
 * points up in its texture, or is an arrowhead when it has none.
 *
 * The map sets the element's [UIElementComponent.placement], which wins over its anchors, offsets and `visible`; the
 * saved fields of the element and of the marker keep what the author set.
 */
@Serializable
class UIMapMarkerComponent(
    @Range(step = 0.5) var worldX: Float = 0f,
    @Range(step = 0.5) var worldZ: Float = 0f,
    @Range(min = 0.0, step = 0.1) var worldWidth: Float = 0f,
    @Range(min = 0.0, step = 0.1) var worldDepth: Float = 0f,
    var tracksTarget: Boolean = false,
    @GameObjectRef var follows: String = "",
) : Component() {
    var showsFacing: Boolean = false
}

/** Places map markers before layout and wires full-screen map open/close buttons. */
class UiMapSystem : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsBefore get() = listOf(UiLayoutSystem::class)
    override val runsWhilePaused get() = true

    private val maps = query(UIMapComponent::class)
    private val position = Vector3f()
    private val forward = Vector3f()
    private val point = Vector2f()
    private var placed = ArrayList<UIElementComponent>()
    private var previous = ArrayList<UIElementComponent>()

    override fun update(dt: Float) {
        previous = placed.also { placed = previous }
        previous.forEach { it.placement = null }
        placed.clear()
        maps.entities.forEach { go -> updateMap(go, go.getComponent<UIMapComponent>() ?: return@forEach) }
    }

    private fun updateMap(go: GameObject, map: UIMapComponent) {
        wireButtons(go, map)
        val element = go.getComponent<UIElementComponent>() ?: return
        val w = element.rect.w.takeIf { it > 0f } ?: element.width
        val h = element.rect.h.takeIf { it > 0f } ?: element.height
        val target = targetOf(map)
        val at = target?.let { positionOf(it) }
        val turn = if (map.follow && map.headingUp && target != null) -mapAngleOfYaw(yawOf(target, forward)) else 0f
        val transform = MapTransform(map.bounds(at?.x ?: 0f, at?.z ?: 0f), w, h, turn)
        go.children.forEach { child ->
            val marker = child.getComponent<UIMapMarkerComponent>() ?: return@forEach
            val e = child.getComponent<UIElementComponent>() ?: return@forEach
            e.placement = placement(e, marker, transform, subjectOf(marker, child, target))
            placed.add(e)
        }
    }

    /** The object [marker] shows; null when it shows a fixed place, or when its object is not there. */
    private fun subjectOf(marker: UIMapMarkerComponent, markerObject: GameObject, target: GameObject?): GameObject? =
        if (marker.follows.isEmpty()) {
            target.takeIf { marker.tracksTarget }
        } else {
            scene.findByName(marker.follows, exclude = markerObject)?.takeIf { it.isEnabled && !it.isDead }
        }

    private fun placement(
        e: UIElementComponent,
        marker: UIMapMarkerComponent,
        t: MapTransform,
        subject: GameObject?,
    ): UiPlacement {
        val fixed = marker.follows.isEmpty() && !marker.tracksTarget
        val at = subject?.let { positionOf(it) }
        val known = fixed || at != null
        val worldX = at?.x ?: marker.worldX
        val worldZ = at?.z ?: marker.worldZ
        if (marker.worldWidth > 0f && marker.worldDepth > 0f) {
            val area = t.placeArea(worldX, worldZ, marker.worldWidth, marker.worldDepth)
            return if (known) area else area.copy(visible = false)
        }
        t.place(worldX, worldZ, point)
        val rect = UiRectF(point.x - e.width / 2f, point.y - e.height / 2f, e.width, e.height)
        val facing = subject?.takeIf { marker.showsFacing }
        val angle = facing?.let { MotionMath.wrapAngle(mapAngleOfYaw(yawOf(it, forward)) + t.turn) } ?: 0f
        return UiPlacement(rect, known && t.contains(point.x, point.y), angle, arrow = facing != null)
    }

    private fun targetOf(map: UIMapComponent): GameObject? =
        (if (map.target.isNotEmpty()) find(scene) { it.name == map.target } else null)
            ?: find(scene) { it.getComponent<PlayerController>() != null }

    /** Valid until the next call. */
    private fun positionOf(go: GameObject): Vector3f? = go.getComponent<Transform>()?.let { t ->
        if (go.isTopLevel()) position.set(t.translation) else t.worldMatrix.getTranslation(position)
    }

    private fun find(root: GameObject, match: (GameObject) -> Boolean): GameObject? {
        for (c in root.children) {
            if (match(c)) return c
            find(c, match)?.let { return it }
        }
        return null
    }

    private fun wireButtons(go: GameObject, map: UIMapComponent) {
        if (map.openButton.isEmpty() && map.closeButton.isEmpty()) return
        val canvasGo = canvasOf(go) ?: return
        val canvas = canvasGo.getComponent<UICanvasComponent>() ?: return
        if (canvas.onCancel == null) canvas.onCancel = { canvas.visible = false }
        button(map.openButton)?.let { if (it.onClick == null) it.onClick = { canvas.visible = true } }
        button(map.closeButton)?.let { if (it.onClick == null) it.onClick = { canvas.visible = false } }
    }

    private fun button(name: String): UIButtonComponent? =
        if (name.isEmpty()) null else find(scene) { it.name == name }?.getComponent<UIButtonComponent>()

    private fun canvasOf(go: GameObject): GameObject? {
        var cur: GameObject? = go
        while (cur != null) {
            if (cur.getComponent<UICanvasComponent>() != null) return cur
            cur = cur.parent
        }
        return null
    }
}

private fun GameObject.isTopLevel() = parent.let { it == null || it is Scene }

/** Where [go] looks (0 = +Z): a player's aim, a camera's view (-Z), else the object's own +Z. */
private fun yawOf(go: GameObject, forward: Vector3f): Float {
    val aim = go.getComponent<PlayerController>()?.aimYaw?.takeUnless { it.isNaN() }
    val t = go.getComponent<Transform>()
    if (aim != null || t == null) return aim ?: 0f
    forward.set(0f, 0f, if (go.getComponent<CameraComponent>() != null) -1f else 1f)
    if (go.isTopLevel()) t.orientation.transform(forward) else t.worldMatrix.transformDirection(forward)
    return MotionMath.yawOfDirection(forward)
}

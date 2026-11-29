package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.Ray
import org.joml.Matrix4f
import org.joml.Vector3f
import java.lang.reflect.Field

/**
 * Collider gizmo (PHY-31): in edit mode, draws the colliders of every selected object as wireframes, and gives the
 * colliders of the primary selection handles: a centre handle that moves the collider (its offset) in the view plane,
 * box face handles, and capsule/cylinder radius and end handles. A face or end drag keeps the opposite side in place.
 * Each drag is one undo step. While a drag runs, [update] returns true and the transform gizmos leave the mouse alone.
 * The geometry lives in [ColliderGizmoShapes].
 */
class ColliderGizmo(
    private val inputProvider: InputProvider,
    private val undoRedoManager: UndoRedoManager,
    private val debugRenderer: DebugRenderer,
) {
    var visible = true

    private class Drag(
        val collider: Collider3D,
        val handle: ColliderGizmoShapes.Handle,
        val start: ColliderGizmoShapes.Start,
        val before: Map<Field, Any?>,
        /** World point and unit direction of the handle's axis at drag start (size handles). */
        val worldPoint: Vector3f,
        val worldDir: Vector3f,
        /** World units per object unit along the handle's axis. */
        val worldPerUnit: Float,
        val startParam: Float,
        /** View plane through the handle and where the ray met it at drag start (offset handle). */
        val planeNormal: Vector3f,
        val planeHit: Vector3f,
        val inverseWorld: Matrix4f,
    )

    private var drag: Drag? = null

    /** The handle under the pointer this frame, highlighted. */
    private var hot: Pair<Collider3D, ColliderGizmoShapes.Handle>? = null

    /**
     * Draws and drives the gizmo for [scene] seen through [camera] at [cameraPosition]. Returns true while a handle
     * drag owns the mouse (including the frame it starts and the frame it ends).
     */
    fun update(scene: Scene, camera: CameraComponent, cameraPosition: Vector3f): Boolean {
        if (!visible || scene.isRunning) {
            drag?.let { finish(scene, it) }
            hot = null
            return false
        }
        val primary = scene.selectedGameObject
        for (go in scene.selectedGameObjects) {
            val world = worldOf(go) ?: continue
            colliders(go).forEach { drawWire(it, world, if (go === primary) WIRE else WIRE_SECONDARY) }
        }
        val world = primary?.let(::worldOf)
        val targets = primary?.let(::colliders).orEmpty()
        val ray = inputProvider.screenToRay(camera)

        val running = drag
        if (running != null) {
            if (running.collider !in targets || world == null) {
                finish(scene, running)
                return true
            }
            if (inputProvider.isLeftMouseButtonDown(true)) apply(running, ray) else finish(scene, running)
            drawHandles(targets, world, camera, cameraPosition)
            return true
        }

        hot = if (world != null && inputProvider.isInsideViewport()) pick(targets, world, ray, camera, cameraPosition) else null
        val pressed = hot
        if (pressed != null && world != null && inputProvider.leftMouseButtonBeginPress()) {
            drag = begin(pressed.first, pressed.second, world, ray, cameraPosition)
        }
        if (world != null) drawHandles(targets, world, camera, cameraPosition)
        return drag != null
    }

    private fun colliders(go: GameObject): List<Collider3D> = go.components.filterIsInstance<Collider3D>()

    private fun worldOf(go: GameObject): Matrix4f? = go.getComponent<Transform>()?.worldMatrix

    private fun handleSize(position: Vector3f, camera: CameraComponent, cameraPosition: Vector3f): Float =
        GizmoMath.gizmoSize(camera.isOrthographic, cameraPosition.distance(position), camera.fov, camera.zoom, camera.viewportHeight, HANDLE_SCREEN_FRACTION)

    private fun pick(
        targets: List<Collider3D>, world: Matrix4f, ray: Ray, camera: CameraComponent, cameraPosition: Vector3f,
    ): Pair<Collider3D, ColliderGizmoShapes.Handle>? {
        var best: Pair<Collider3D, ColliderGizmoShapes.Handle>? = null
        var bestDistance = Float.MAX_VALUE
        for (collider in targets) for (handle in ColliderGizmoShapes.handles(collider)) {
            val p = world.transformPosition(Vector3f(handle.position))
            if (Vector3f(p).sub(ray.origin).dot(ray.direction) < 0f) continue
            if (ray.distanceToPoint(p) > handleSize(p, camera, cameraPosition) * PICK_SCALE) continue
            val distance = ray.origin.distance(p)
            // Size handles win over a centre handle at the same spot (a flat box seen edge-on)
            val rank = if (handle.kind == ColliderGizmoShapes.Kind.OFFSET) distance + OFFSET_PICK_PENALTY else distance
            if (rank < bestDistance) {
                bestDistance = rank
                best = collider to handle
            }
        }
        return best
    }

    private fun begin(
        collider: Collider3D, handle: ColliderGizmoShapes.Handle, world: Matrix4f, ray: Ray, cameraPosition: Vector3f,
    ): Drag? {
        val point = world.transformPosition(Vector3f(handle.position))
        val axis = world.transformDirection(Vector3f(handle.direction))
        val perUnit = axis.length()
        val dir = if (perUnit > 1e-6f) Vector3f(axis).div(perUnit) else Vector3f()
        val normal = Vector3f(point).sub(cameraPosition).normalize()
        val param = if (handle.kind == ColliderGizmoShapes.Kind.OFFSET) 0f
        else GizmoMath.closestAxisParam(ray.origin, ray.direction, point, dir) ?: return null
        val hit = if (handle.kind == ColliderGizmoShapes.Kind.OFFSET) planeHit(ray, point, normal) ?: return null else Vector3f()
        return Drag(
            collider, handle, ColliderGizmoShapes.Start.of(collider), ComponentValues.snapshot(collider as Component),
            point, dir, perUnit, param, normal, hit, Matrix4f(world).invert(),
        )
    }

    private fun apply(d: Drag, ray: Ray) {
        if (d.handle.kind == ColliderGizmoShapes.Kind.OFFSET) {
            val hit = planeHit(ray, d.worldPoint, d.planeNormal) ?: return
            val local = d.inverseWorld.transformDirection(Vector3f(hit).sub(d.planeHit))
            d.collider.offset.set(d.start.offset).add(local)
            return
        }
        if (d.worldPerUnit <= 1e-6f) return
        val t = GizmoMath.closestAxisParam(ray.origin, ray.direction, d.worldPoint, d.worldDir) ?: return
        ColliderGizmoShapes.resize(d.collider, d.handle, d.start, (t - d.startParam) / d.worldPerUnit)
    }

    /** Ends [d]: records the change as one undoable command when anything moved. */
    private fun finish(scene: Scene, d: Drag) {
        drag = null
        val component = d.collider as Component
        val after = ComponentValues.snapshot(component)
        val changes = d.before.mapNotNull { (field, before) ->
            val now = after[field]
            if (now == before) null else field to EditComponentFieldsCommand.Change(before, now)
        }.toMap()
        if (changes.isEmpty()) return
        undoRedoManager.pushCommand(EditComponentFieldsCommand(component, changes))
        scene.isDirty = true
    }

    private fun planeHit(ray: Ray, point: Vector3f, normal: Vector3f): Vector3f? {
        val denom = normal.dot(ray.direction)
        if (kotlin.math.abs(denom) < 1e-5f) return null
        val t = Vector3f(point).sub(ray.origin).dot(normal) / denom
        return Vector3f(ray.direction).mul(t).add(ray.origin)
    }

    private fun drawWire(collider: Collider3D, world: Matrix4f, color: Vector3f) {
        val points = ColliderGizmoShapes.segments(collider)
        for (i in 0 until points.size / 2) {
            debugRenderer.addLine3D(world.transformPosition(Vector3f(points[2 * i])), world.transformPosition(Vector3f(points[2 * i + 1])), color)
        }
    }

    private fun drawHandles(targets: List<Collider3D>, world: Matrix4f, camera: CameraComponent, cameraPosition: Vector3f) {
        val active = drag?.let { it.collider to it.handle } ?: hot
        for (collider in targets) for (handle in ColliderGizmoShapes.handles(collider)) {
            val p = world.transformPosition(Vector3f(handle.position))
            val isActive = active != null && active.first === collider && active.second.kind == handle.kind &&
                active.second.direction == handle.direction
            val color = if (isActive) HIGHLIGHT else if (handle.kind == ColliderGizmoShapes.Kind.OFFSET) OFFSET_COLOR else HANDLE_COLOR
            cube(p, handleSize(p, camera, cameraPosition), color)
        }
    }

    private fun cube(center: Vector3f, size: Float, color: Vector3f) {
        val h = size / 2f
        val v = List(8) { i -> Vector3f(center).add(if (i and 1 == 0) -h else h, if (i and 2 == 0) -h else h, if (i and 4 == 0) -h else h) }
        for ((a, b, c, d) in CUBE_FACES) {
            debugRenderer.addTriangle3D(v[a], v[b], v[c], color)
            debugRenderer.addTriangle3D(v[a], v[c], v[d], color)
        }
    }

    companion object {
        /** Handle cube size as a fraction of the viewport height. */
        const val HANDLE_SCREEN_FRACTION = 0.015f

        /** A handle is picked within this many handle sizes of the ray. */
        const val PICK_SCALE = 1f

        private const val OFFSET_PICK_PENALTY = 1e3f

        val WIRE = Vector3f(0.4f, 1f, 0.4f)
        val WIRE_SECONDARY = Vector3f(0.25f, 0.6f, 0.25f)
        val HANDLE_COLOR = Vector3f(0.4f, 1f, 0.4f)
        val OFFSET_COLOR = Vector3f(1f, 1f, 1f)
        val HIGHLIGHT = Vector3f(1f, 1f, 0f)

        private val CUBE_FACES = listOf(
            listOf(0, 1, 3, 2), listOf(4, 6, 7, 5), listOf(0, 4, 5, 1),
            listOf(2, 3, 7, 6), listOf(0, 2, 6, 4), listOf(1, 5, 7, 3),
        )
    }
}

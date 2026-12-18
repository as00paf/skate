package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.components.VehicleWheels
import com.pafoid.skate.editor.operations.PhysicsOps
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.Ray
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Vehicle wheel gizmo: in edit mode, draws each wheel of the selected object's [VehicleComponent] (its suspension at
 * rest and the wheel circle) and gives each wheel a handle at its mount offset. An arrow from the middle of the wheels
 * out past the front axle shows the vehicle's front (local +Z); [frontLabel] is where the viewport writes "Front".
 */
class WheelGizmo(
    private val inputProvider: InputProvider,
    private val eventSystem: EventSystem,
    private val debugRenderer: DebugRenderer,
) {
    var visible = true

    private class Drag(
        val vehicle: VehicleComponent,
        val index: Int,
        val before: Any?,
        val startOffset: Vector3f,
        val planeNormal: Vector3f,
        val planeHit: Vector3f,
        val inverseRotation: Quaternionf,
    )

    private var drag: Drag? = null

    private var hot = -1

    /** World point of the "Front" label while the arrow is drawn, else null; read by the viewport overlay. */
    var frontLabel: Vector3f? = null
        internal set

    fun update(scene: Scene, camera: CameraComponent, cameraPosition: Vector3f): Boolean {
        frontLabel = null
        if (!visible || scene.isRunning) {
            drag?.let { finish(scene, it) }
            hot = -1
            return false
        }
        val go = scene.selectedGameObject
        val vehicle = go?.getComponent<VehicleComponent>()?.takeIf { it.enabled }
        val transform = go?.getComponent<Transform>()
        val running = drag
        if (vehicle == null || transform == null) {
            running?.let { finish(scene, it) }
            hot = -1
            return running != null
        }
        val pose = Pose.of(transform)
        val ray = inputProvider.screenToRay(camera)

        if (running != null) {
            if (running.vehicle !== vehicle || running.index >= vehicle.wheels.size) {
                finish(scene, running)
                return true
            }
            if (inputProvider.isLeftMouseButtonDown(true)) apply(running, ray, pose) else finish(scene, running)
            draw(vehicle, pose, camera, cameraPosition)
            return true
        }

        hot = if (inputProvider.isInsideViewport()) pick(vehicle, pose, ray, camera, cameraPosition) else -1
        if (hot >= 0 && inputProvider.leftMouseButtonBeginPress()) drag = begin(vehicle, hot, pose, ray, cameraPosition)
        draw(vehicle, pose, camera, cameraPosition)
        return drag != null
    }

    /** The chassis frame wheel offsets are given in: the object's world position and rotation. */
    internal class Pose(val position: Vector3f, val rotation: Quaternionf) {
        fun toWorld(local: Vector3f): Vector3f = Vector3f(local).rotate(rotation).add(position)

        companion object {
            fun of(transform: Transform) = Pose(
                transform.worldMatrix.getTranslation(Vector3f()),
                transform.worldMatrix.getNormalizedRotation(Quaternionf()),
            )
        }
    }

    private fun handleSize(position: Vector3f, camera: CameraComponent, cameraPosition: Vector3f): Float =
        GizmoMath.gizmoSize(camera, cameraPosition.distance(position), HANDLE_SCREEN_FRACTION)

    private fun pick(vehicle: VehicleComponent, pose: Pose, ray: Ray, camera: CameraComponent, cameraPosition: Vector3f): Int {
        var best = -1
        var bestDistance = Float.MAX_VALUE
        vehicle.wheels.forEachIndexed { i, wheel ->
            val p = pose.toWorld(wheel.offset)
            if (Vector3f(p).sub(ray.origin).dot(ray.direction) < 0f) return@forEachIndexed
            if (ray.distanceToPoint(p) > handleSize(p, camera, cameraPosition) * PICK_SCALE) return@forEachIndexed
            val distance = ray.origin.distance(p)
            if (distance < bestDistance) {
                bestDistance = distance
                best = i
            }
        }
        return best
    }

    private fun begin(vehicle: VehicleComponent, index: Int, pose: Pose, ray: Ray, cameraPosition: Vector3f): Drag? {
        val wheel = vehicle.wheels[index]
        val point = pose.toWorld(wheel.offset)
        val normal = Vector3f(point).sub(cameraPosition).normalize()
        val hit = planeHit(ray, point, normal) ?: return null
        return Drag(
            vehicle, index, ComponentValues.capture(vehicle, VehicleWheels.wheelsField), Vector3f(wheel.offset),
            normal, hit, Quaternionf(pose.rotation).invert(),
        )
    }

    private fun apply(d: Drag, ray: Ray, pose: Pose) {
        val hit = planeHit(ray, pose.toWorld(d.startOffset), d.planeNormal) ?: return
        val local = Vector3f(hit).sub(d.planeHit).rotate(d.inverseRotation)
        val wheel = d.vehicle.wheels[d.index]
        d.vehicle.wheels[d.index] = VehicleWheels.copyOf(wheel).apply { offset.set(d.startOffset).add(local) }
    }

    private fun finish(scene: Scene, d: Drag) {
        drag = null
        val after = ComponentValues.capture(d.vehicle, VehicleWheels.wheelsField)
        if (after == d.before) return
        eventSystem.publish(ComponentFieldAction.Edited(d.vehicle, mapOf(VehicleWheels.wheelsField to EditComponentFieldsCommand.Change(d.before, after))))
        scene.isDirty = true
    }

    private fun planeHit(ray: Ray, point: Vector3f, normal: Vector3f): Vector3f? {
        val denom = normal.dot(ray.direction)
        if (abs(denom) < 1e-5f) return null
        val t = Vector3f(point).sub(ray.origin).dot(normal) / denom
        return Vector3f(ray.direction).mul(t).add(ray.origin)
    }

    private fun draw(vehicle: VehicleComponent, pose: Pose, camera: CameraComponent, cameraPosition: Vector3f) {
        val active = drag?.index ?: hot
        val down = Vector3f(0f, -1f, 0f).rotate(pose.rotation)
        val axle = Vector3f(1f, 0f, 0f).rotate(pose.rotation)
        val forward = Vector3f(0f, 0f, 1f).rotate(pose.rotation)
        vehicle.wheels.forEachIndexed { i, wheel ->
            val mount = pose.toWorld(wheel.offset)
            // The hub at full suspension extension
            val hub = Vector3f(down).mul(wheel.suspensionMaxLength).add(mount)
            debugRenderer.addLine3D(mount, hub, WIRE)
            circle(hub, axle, forward, wheel.radius, WIRE)
            cube(mount, handleSize(mount, camera, cameraPosition), if (i == active) HIGHLIGHT else HANDLE_COLOR)
        }
        val chassis = vehicle.gameObject?.let(PhysicsOps::colliderBounds)
        frontLabel = debugRenderer.drawFrontArrow(frontArrow(vehicle.wheels, chassis), pose)
    }

    private fun circle(hub: Vector3f, axle: Vector3f, forward: Vector3f, radius: Float, color: Vector3f) {
        val up = Vector3f(forward).cross(axle).normalize()
        var last: Vector3f? = null
        for (k in 0..CIRCLE_SEGMENTS) {
            val a = 2.0 * PI * k / CIRCLE_SEGMENTS
            val p = Vector3f(hub).fma(radius * cos(a).toFloat(), forward).fma(radius * sin(a).toFloat(), up)
            last?.let { debugRenderer.addLine3D(it, p, color) }
            last = p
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

    /** The front arrow in chassis space, along +Z; [thickness] is the shaft's width in metres. */
    internal data class FrontArrow(
        val tail: Vector3f,
        val tip: Vector3f,
        val headLeft: Vector3f,
        val headRight: Vector3f,
        val label: Vector3f,
        val thickness: Float,
    )

    companion object {
        /**
         * The arrow for [wheels] on [chassis] (the collider's bounds, when it has one): it lies on the chassis roof, so
         * the body does not hide it, from the middle out past the front-most of the chassis and the wheels by half
         * their length (at least [MIN_REACH]). With no collider it runs at the wheel mounts' height from the middle of
         * the wheels; with no wheels either, from the chassis origin.
         */
        internal fun frontArrow(wheels: List<WheelConfig>, chassis: PhysicsOps.ChassisBounds? = null): FrontArrow {
            val lo = Vector3f(Float.MAX_VALUE)
            val hi = Vector3f(-Float.MAX_VALUE)
            wheels.forEach { lo.min(it.offset); hi.max(it.offset) }
            chassis?.let { lo.min(it.min); hi.max(it.max) }
            if (wheels.isEmpty() && chassis == null) {
                lo.zero()
                hi.zero()
            }
            val x = (lo.x + hi.x) * 0.5f
            val y = chassis?.let { it.max.y + ROOF_LIFT } ?: hi.y
            val reach = max(MIN_REACH, (hi.z - lo.z) * 0.5f)
            val tipZ = hi.z + reach
            val head = reach * HEAD_FRACTION
            return FrontArrow(
                tail = Vector3f(x, y, (lo.z + hi.z) * 0.5f),
                tip = Vector3f(x, y, tipZ),
                headLeft = Vector3f(x - head * 0.5f, y, tipZ - head),
                headRight = Vector3f(x + head * 0.5f, y, tipZ - head),
                label = Vector3f(x, y, tipZ + head * 0.5f),
                thickness = reach * THICKNESS_FRACTION,
            )
        }

        /** Shortest distance the arrow reaches past the front wheels, in metres. */
        const val MIN_REACH = 0.5f
        private const val HEAD_FRACTION = 0.35f

        /** Height of the arrow above the chassis roof, in metres. */
        private const val ROOF_LIFT = 0.05f
        private const val THICKNESS_FRACTION = 0.06f
        val FRONT_COLOR = Vector3f(1f, 0.55f, 0.1f)

        /** Handle cube size as a fraction of the viewport height. */
        const val HANDLE_SCREEN_FRACTION = 0.015f

        /** A handle is picked within this many handle sizes of the ray. */
        const val PICK_SCALE = 1f

        private const val CIRCLE_SEGMENTS = 24

        val WIRE = Vector3f(0.3f, 0.8f, 1f)
        val HANDLE_COLOR = Vector3f(0.3f, 0.8f, 1f)
        val HIGHLIGHT = Vector3f(1f, 1f, 0f)

        private val CUBE_FACES = listOf(
            listOf(0, 1, 3, 2), listOf(4, 6, 7, 5), listOf(0, 4, 5, 1),
            listOf(2, 3, 7, 6), listOf(0, 2, 6, 4), listOf(1, 5, 7, 3),
        )
    }
}

/** Draws [arrow] in [pose]'s chassis frame and returns the world point of its label. */
private fun DebugRenderer.drawFrontArrow(arrow: WheelGizmo.FrontArrow, pose: WheelGizmo.Pose): Vector3f {
    val tail = pose.toWorld(arrow.tail)
    val tip = pose.toWorld(arrow.tip)
    val left = pose.toWorld(arrow.headLeft)
    val right = pose.toWorld(arrow.headRight)
    val neck = Vector3f(left).add(right).mul(0.5f)
    addThickLineQuad3D(tail, neck, WheelGizmo.FRONT_COLOR, arrow.thickness)
    // Both windings: the head reads from above and from below the chassis
    addTriangle3D(left, tip, right, WheelGizmo.FRONT_COLOR)
    addTriangle3D(right, tip, left, WheelGizmo.FRONT_COLOR)
    return pose.toWorld(arrow.label)
}

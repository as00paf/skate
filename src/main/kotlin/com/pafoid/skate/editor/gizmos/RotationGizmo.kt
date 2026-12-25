package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.Ray
import org.joml.Quaternionf
import org.joml.Vector3f

class RotationGizmo(
    engine: Engine,
    undoRedoManager: UndoRedoManager,
    private val debugRenderer: DebugRenderer,
) : Gizmo(engine, undoRedoManager) {
    private val radiusFactor = 1.0f
    private val hitThreshold = 0.1f

    private var hot = -1
    private var active = -1
    private var dragAxis = Vector3f()
    private var dragPivot = Vector3f()
    private var dragStartDir = Vector3f()

    var localSpace = false
    var snapDegrees = 0f

    private val axisColors = arrayOf(Vector3f(1f, 0f, 0f), Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 1f))
    private val highlight = Vector3f(1f, 1f, 0f)

    fun update(targets: List<GameObject>, camera: CameraComponent, cameraPosition: Vector3f) {
        val transforms = targets.mapNotNull { it.getComponent<Transform>() }
        claimsMouse = false
        if (transforms.isEmpty()) return
        val pivot = if (active >= 0) dragPivot else GizmoMath.pivotOf(transforms)
        val radius = radiusFactor * GizmoMath.gizmoSize(camera, cameraPosition.distance(pivot))
        val axes = axesOf(transforms.first(), localSpace)
        val ray = inputProvider.screenToRay(camera)

        if (active < 0) {
            hot = GizmoMath.pickRing(ray.origin, ray.direction, pivot, axes, radius, hitThreshold * radius)
            if (hot >= 0 && handlePressed()) {
                val hit = GizmoMath.rayPlaneHit(ray.origin, ray.direction, pivot, axes[hot])
                if (hit != null) {
                    active = hot
                    dragAxis = Vector3f(axes[hot])
                    dragPivot = Vector3f(pivot)
                    dragStartDir = Vector3f(hit).sub(pivot).normalize()
                    inUse = true
                    beginSnapshot(targets)
                }
            }
        }
        if (active >= 0) {
            if (inputProvider.isLeftMouseButtonDown(true)) drag(ray) else {
                commitSnapshot()
                active = -1
            }
        }
        claimsMouse = active >= 0 || hot >= 0

        for (i in 0..2) {
            val color = if (i == active || i == hot) highlight else axisColors[i]
            debugRenderer.drawOverlayCircle(pivot, radius, axes[i], color)
        }
    }

    private fun drag(ray: Ray) {
        val hit = GizmoMath.rayPlaneHit(ray.origin, ray.direction, dragPivot, dragAxis) ?: return
        val dir = Vector3f(hit).sub(dragPivot).normalize()
        var angle = GizmoMath.signedAngle(dragStartDir, dir, dragAxis)
        if (snapDegrees > 0f) {
            val snapped = GizmoMath.snap(Math.toDegrees(angle.toDouble()).toFloat(), snapDegrees)
            angle = Math.toRadians(snapped.toDouble()).toFloat()
        }
        val turn = Quaternionf().rotationAxis(angle, dragAxis)
        snapshotTargets.forEach { (go, start) ->
            val t = go.getComponent<Transform>() ?: return@forEach
            val parent = parentWorld(go)
            val localAngle = if (parent != null && parent.determinant3x3() < 0f) -angle else angle
            val localAxis = GizmoMath.toParentSpace(dragAxis, parent).normalize()
            t.setOrientation(Quaternionf().rotationAxis(localAngle, localAxis).mul(start.orientation))
            if (snapshotTargets.size > 1) {
                val arm = fromPivot(go, start, dragPivot)
                val shift = arm.rotate(turn, Vector3f()).sub(arm)
                t.translation.set(start.translation).add(GizmoMath.toParentSpace(shift, parent))
            }
        }
    }
}

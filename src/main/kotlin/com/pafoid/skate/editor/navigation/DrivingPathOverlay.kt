package com.pafoid.skate.editor.navigation

import com.pafoid.skate.editor.gizmos.EditorVisuals
import com.pafoid.skate.editor.gizmos.PickResolver
import com.pafoid.skate.editor.operations.PathOps
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.vehicle.DrivingLine
import com.pafoid.skate.engine.gameplay.vehicle.pointBeside
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.utils.Ray
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

object DrivingPathOverlay {
    private val FAST = Vector3f(0.2f, 1f, 0.3f)
    private val MEDIUM = Vector3f(1f, 0.9f, 0.1f)
    private val SLOW = Vector3f(1f, 0.15f, 0.1f)
    private val EDGE = Vector3f(0.55f, 0.6f, 0.65f)
    private val POINT = Vector3f(0.3f, 0.7f, 1f)
    private val SELECTED = Vector3f(1f, 1f, 1f)

    private const val LIFT = 0.1f
    private const val STEP = 2f
    private const val ARROW_EVERY = 10
    private const val ARROW_LENGTH = 1.5f
    private const val ARROW_SIDE = 0.8f
    private const val CORNERING = 6f
    private const val SLOW_SPEED = 7f
    private const val FAST_SPEED = 28f
    private const val MIN_BEND = 1e-4f
    private const val POINT_RADIUS = 0.35f
    private const val POINT_SEGMENTS = 12
    private const val PICK_SLACK = 1.4f

    fun draw(selected: List<GameObject>, lines: DebugLines) {
        for (path in pathsOf(selected)) {
            val component = path.getComponent<DrivingPathComponent>() ?: continue
            component.refresh()
            component.line?.let { road(it, component.halfWidth, lines) }
        }
    }

    fun drawPoints(selected: List<GameObject>, iconSizeAt: (Vector3f) -> Float, lines: DebugLines) {
        for (point in pointsOf(selected)) {
            val place = placeOf(point)
            val color = if (point in selected) SELECTED else POINT
            EditorVisuals.rangeSphere(place, iconSizeAt(place) * POINT_RADIUS, POINT_SEGMENTS)
                .forEach { lines.line(it.a, it.b, color) }
        }
    }

    fun pick(selected: List<GameObject>, ray: Ray, iconSizeAt: (Vector3f) -> Float): GameObject? =
        pointsOf(selected).filterNot(PickResolver::isLocked)
            .map { EditorVisuals.Target(it, placeOf(it)) }
            .filter {
                val radius = iconSizeAt(it.position) * POINT_RADIUS * PICK_SLACK
                EditorVisuals.pick(ray.origin, ray.direction, listOf(it), radius) != null
            }
            .minByOrNull { ray.origin.distance(it.position) }?.value

    fun colorOf(bend: Float): Vector3f {
        val speed = sqrt(CORNERING / abs(bend).coerceAtLeast(MIN_BEND))
        val share = ((speed - SLOW_SPEED) / (FAST_SPEED - SLOW_SPEED)).coerceIn(0f, 1f) * 2f
        return if (share < 1f) Vector3f(SLOW).lerp(MEDIUM, share) else Vector3f(MEDIUM).lerp(FAST, share - 1f)
    }

    private fun pathsOf(selected: List<GameObject>): List<GameObject> =
        selected.mapNotNull(PathOps::pathWith).distinct()

    private fun pointsOf(selected: List<GameObject>): List<GameObject> = pathsOf(selected).flatMap { it.children }

    private fun placeOf(point: GameObject): Vector3f = WorldPose.of(point).position

    private fun road(line: DrivingLine, halfWidth: Float, lines: DebugLines) {
        val parts = ceil(line.length / STEP).toInt()
        val step = line.length / parts
        fun at(i: Int, side: Float): Vector3f {
            val end = if (line.loop) i % parts else i
            return line.pointBeside(end * step, side).add(0f, LIFT, 0f)
        }
        for (i in 0 until parts) {
            val color = colorOf(line.bendAt((i + 0.5f) * step))
            lines.line(at(i, 0f), at(i + 1, 0f), color)
            for (edge in listOf(-halfWidth, halfWidth)) lines.line(at(i, edge), at(i + 1, edge), EDGE)
            if (i % ARROW_EVERY == 0) arrow(line, i * step, color, lines)
        }
        lines.line(at(0, -halfWidth), at(0, halfWidth), SELECTED)
    }

    private fun arrow(line: DrivingLine, distance: Float, color: Vector3f, lines: DebugLines) {
        val tip = line.pointAt(distance + ARROW_LENGTH).add(0f, LIFT, 0f)
        for (side in listOf(-ARROW_SIDE, ARROW_SIDE)) {
            lines.line(line.pointBeside(distance, side).add(0f, LIFT, 0f), tip, color)
        }
    }
}

package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.scene.placement.PathSpread
import com.pafoid.skate.editor.commands.scene.placement.PlacementSpace
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toDegreesF
import org.joml.Vector3f
import kotlin.math.atan2

/**
 * Align along path: spreads the objects at equal distances along the polyline through the path points, in their
 * order (first object at the first point, last at the last). With `faceAlong`, each object is turned about Y so its
 * local +Z points along the path. Build it with [plan].
 */
class AlignAlongPathCommand private constructor(entries: List<TransformCommand.Entry>) : Command {
    private val moves = TransformCommand(entries)

    val moved: Int = entries.size

    override fun execute() = moves.execute()
    override fun undo() = moves.undo()
    override fun getDisplayName(): String = "Align Along Path"
    override fun getTargetName(): String? = moves.getTargetName()

    companion object {
        /** Null when there is nothing to place: fewer than 2 points or no object with a transform. */
        fun plan(objects: List<GameObject>, points: List<Vector3f>, faceAlong: Boolean): AlignAlongPathCommand? {
            val targets = DropToSurfaceCommand.topLevel(objects).filter { it.getComponent<Transform>() != null }
            val spots = PathSpread.positions(points, targets.size)
            if (spots.isEmpty()) return null
            val entries = targets.zip(spots).map { (go, spot) ->
                val transform = go.getComponent<Transform>()!!
                val after = TransformCommand.snapshot(transform)
                after.translation.set(PlacementSpace.localFor(go, spot.position))
                if (faceAlong && spot.direction.lengthSquared() > 0f) {
                    val local = PlacementSpace.localDirection(go, spot.direction)
                    if (local.x * local.x + local.z * local.z > 1e-8f) after.rotation.y = yawOf(local)
                }
                TransformCommand.Entry(go, transform, after)
            }
            return AlignAlongPathCommand(entries)
        }

        /** The Y rotation, in degrees, that turns local +Z towards [direction] (its horizontal part). */
        fun yawOf(direction: Vector3f): Float = atan2(direction.x, direction.z).toDegreesF()
    }
}

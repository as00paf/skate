package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.EditsComponentFields
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.scene.placement.PathSpread
import com.pafoid.skate.editor.commands.scene.placement.PlacementSpace
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.utils.toDegreesF
import org.joml.Vector3f
import kotlin.math.atan2

class AlignAlongPathCommand private constructor(entries: List<TransformCommand.Entry>) : Command, EditsComponentFields {
    private val moves = TransformCommand(entries)

    val moved: Int = entries.size

    override fun execute() = moves.execute()
    override fun undo() = moves.undo()
    override fun editedFields() = moves.editedFields()
    override fun getDisplayName(): String = "Align Along Path"
    override fun getTargetName(): String? = moves.getTargetName()

    companion object {
        fun plan(objects: List<GameObject>, points: List<Vector3f>, faceAlong: Boolean): AlignAlongPathCommand? {
            val targets = DropToSurfaceCommand.topLevel(objects).filter { it.getComponent<Transform>() != null }
            val spots = PathSpread.positions(points, targets.size)
            if (spots.isEmpty()) return null
            val entries = targets.zip(spots).map { (go, spot) ->
                val transform = go.requireComponent<Transform>()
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

        fun yawOf(direction: Vector3f): Float = atan2(direction.x, direction.z).toDegreesF()
    }
}

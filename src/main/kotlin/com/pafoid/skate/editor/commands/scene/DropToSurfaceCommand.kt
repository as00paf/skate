package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.EditsComponentFields
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.scene.placement.PlacementSpace
import com.pafoid.skate.editor.commands.scene.placement.SurfaceProbe
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.random.DEFAULT_RANDOM_SEED
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import kotlin.math.abs

class DropToSurfaceCommand private constructor(
    entries: List<TransformCommand.Entry>,
    val missed: List<GameObject>,
) : Command, EditsComponentFields {
    private val moves = TransformCommand(entries)

    val moved: Int = entries.size

    override fun execute() = moves.execute()
    override fun undo() = moves.undo()
    override fun editedFields() = moves.editedFields()
    override fun getDisplayName(): String = "Drop to Surface"
    override fun getTargetName(): String? = moves.getTargetName()

    companion object {
        private const val REST = 1e-4f

        private const val LIFT = 0.01f

        fun plan(
            scene: Scene,
            objects: List<GameObject>,
            projectSeed: Long = DEFAULT_RANDOM_SEED,
        ): DropToSurfaceCommand {
            val roots = topLevel(objects).filter { it.getComponent<Transform>() != null }
            val probe = SurfaceProbe(scene, roots, projectSeed)
            val entries = ArrayList<TransformCommand.Entry>()
            val missed = ArrayList<GameObject>()
            roots.forEach { go ->
                val pivot = PlacementSpace.worldPosition(go)
                val extent = PlacementSpace.verticalExtent(go) ?: pivot.y..pivot.y
                val surface = probe.below(pivot.x, maxOf(extent.endInclusive, pivot.y) + LIFT, pivot.z)
                if (surface == null) {
                    missed += go
                    return@forEach
                }
                val lift = surface - extent.start
                if (abs(lift) < REST) return@forEach
                val transform = go.requireComponent<Transform>()
                val after = TransformCommand.snapshot(transform)
                after.translation.set(PlacementSpace.localFor(go, Vector3f(pivot).add(0f, lift, 0f)))
                entries += TransformCommand.Entry(go, transform, after)
            }
            return DropToSurfaceCommand(entries, missed)
        }

        internal fun topLevel(objects: List<GameObject>): List<GameObject> {
            val set = objects.toHashSet()
            return objects.distinct().filter { go -> go !is Scene && go.ancestors().none { it in set } }
        }
    }
}

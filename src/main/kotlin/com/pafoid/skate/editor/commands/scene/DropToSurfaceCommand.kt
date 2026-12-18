package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.scene.placement.PlacementSpace
import com.pafoid.skate.editor.commands.scene.placement.SurfaceProbe
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import kotlin.math.abs

/**
 * Drop to surface: moves each object straight down (or up, when it is sunk in) until the bottom of its geometry rests
 * on the first renderable or box collider under it. Orientation is kept. Build it with [plan].
 */
class DropToSurfaceCommand private constructor(
    entries: List<TransformCommand.Entry>,
    /** Objects with nothing under them: left where they are. */
    val missed: List<GameObject>,
) : Command {
    private val moves = TransformCommand(entries)

    /** How many objects this command moves. */
    val moved: Int = entries.size

    override fun execute() = moves.execute()
    override fun undo() = moves.undo()
    override fun getDisplayName(): String = "Drop to Surface"
    override fun getTargetName(): String? = moves.getTargetName()

    companion object {
        /** Below this, an object already rests on its surface and is not moved. */
        private const val REST = 1e-4f

        /** Lifted this far above the object's top so a ray starting at a face still sees it. */
        private const val LIFT = 0.01f

        /**
         * The drop of [objects] (children of another listed object go with their parent) onto what is under them in
         * [scene]. The objects never land on each other.
         */
        fun plan(scene: Scene, objects: List<GameObject>): DropToSurfaceCommand {
            val roots = topLevel(objects).filter { it.getComponent<Transform>() != null }
            val probe = SurfaceProbe(scene, roots)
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
                val transform = go.getComponent<Transform>()!!
                val after = TransformCommand.snapshot(transform)
                after.translation.set(PlacementSpace.localFor(go, Vector3f(pivot).add(0f, lift, 0f)))
                entries += TransformCommand.Entry(go, transform, after)
            }
            return DropToSurfaceCommand(entries, missed)
        }

        /** [objects] without those under another one of [objects]. */
        internal fun topLevel(objects: List<GameObject>): List<GameObject> {
            val set = objects.toHashSet()
            return objects.distinct().filter { go -> go !is Scene && go.ancestors().none { it in set } }
        }
    }
}

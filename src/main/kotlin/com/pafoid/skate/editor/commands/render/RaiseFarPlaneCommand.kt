package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getAllComponents

/**
 * Raises each camera's far plane to [target] metres (EDT-163, REN-29 §15.2); a camera already at or past it keeps its
 * value. Undo puts every camera back. Built by [DrawDistance.raise], which leaves out the cameras already far enough.
 */
class RaiseFarPlaneCommand(cameras: List<CameraComponent>, val target: Float = DrawDistance.FAR_PLANE) : Command {
    private val before: List<Pair<CameraComponent, Float>> = cameras.distinct().map { it to it.farPlane }

    /** The cameras this command changes. */
    val cameras: List<CameraComponent> get() = before.map { it.first }

    override fun execute() = before.forEach { (camera, far) -> camera.farPlane = maxOf(far, target) }
    override fun undo() = before.forEach { (camera, far) -> camera.farPlane = far }
    override fun getDisplayName(): String = "Raise Draw Distance"
    override fun getTargetName(): String? = before.firstOrNull()?.first?.gameObject?.name
}

/**
 * The draw distance an ocean or a streamed terrain wants (EDT-163, REN-29 §15.2): the far plane of the scene's camera
 * and of the editor's viewport camera goes up to 4 km when one is added, as part of the same undo step, and their
 * inspectors show the distance with a button to raise it again.
 */
object DrawDistance {
    /** 4 km: the open sea and REN-28's far field reach the horizon (REN-29 §6.8). */
    const val FAR_PLANE = 4000f

    /** True for the components that need a long draw distance: an ocean, a terrain that streams. */
    fun wants(component: Component): Boolean =
        component is OceanComponent || (component is TerrainComponent && component.isStreamed())

    /** The camera the game plays through: the scene's default camera, else its first one; null without a camera. */
    fun sceneCamera(scene: GameObject?): CameraComponent? {
        val cameras = scene?.getAllComponents<CameraComponent>().orEmpty()
        return cameras.firstOrNull { it.isDefault } ?: cameras.firstOrNull()
    }

    /** The command that raises those of [cameras] below [FAR_PLANE]; null when none is. */
    fun raise(cameras: List<CameraComponent?>): RaiseFarPlaneCommand? {
        val low = cameras.filterNotNull().filter { it.farPlane < FAR_PLANE }
        return if (low.isEmpty()) null else RaiseFarPlaneCommand(low)
    }

    /** The follow-up of adding [component]: the raise, when it [wants] a long draw distance; null otherwise. */
    fun afterAdding(component: Component, cameras: List<CameraComponent?>): RaiseFarPlaneCommand? =
        if (wants(component)) raise(cameras) else null
}

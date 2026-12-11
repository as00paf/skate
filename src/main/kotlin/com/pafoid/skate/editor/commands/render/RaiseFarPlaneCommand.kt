package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getAllComponents

class RaiseFarPlaneCommand(cameras: List<CameraComponent>, val target: Float = DrawDistance.FAR_PLANE) : Command {
    private val before: List<Pair<CameraComponent, Float>> = cameras.distinct().map { it to it.farPlane }

    val cameras: List<CameraComponent> get() = before.map { it.first }

    override fun execute() = before.forEach { (camera, far) -> camera.farPlane = maxOf(far, target) }
    override fun undo() = before.forEach { (camera, far) -> camera.farPlane = far }
    override fun getDisplayName(): String = "Raise Draw Distance"
    override fun getTargetName(): String? = before.firstOrNull()?.first?.gameObject?.name
}

/**
 * The draw distance an ocean or a streamed terrain wants: the far plane of the scene's camera and of the editor's
 * viewport camera goes up to 4 km when one is added, as part of the same undo step, and their inspectors show the
 * distance with a button to raise it again.
 */
object DrawDistance {
    /** 4 km: the open sea and the terrain's far field reach the horizon. */
    const val FAR_PLANE = 4000f

    fun wants(component: Component): Boolean =
        component is OceanComponent || (component is TerrainComponent && component.isStreamed())

    fun sceneCamera(scene: GameObject?): CameraComponent? {
        val cameras = scene?.getAllComponents<CameraComponent>().orEmpty()
        return cameras.firstOrNull { it.isDefault } ?: cameras.firstOrNull()
    }

    fun raise(cameras: List<CameraComponent?>): RaiseFarPlaneCommand? {
        val low = cameras.filterNotNull().filter { it.farPlane < FAR_PLANE }
        return if (low.isEmpty()) null else RaiseFarPlaneCommand(low)
    }

    fun afterAdding(component: Component, cameras: List<CameraComponent?>): RaiseFarPlaneCommand? =
        if (wants(component)) raise(cameras) else null
}

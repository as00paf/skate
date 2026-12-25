package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.Ray
import org.joml.Vector3f
import kotlin.math.abs

internal fun Ray.at(distance: Float): Vector3f = Vector3f(direction).mul(distance).add(origin)

object PointerPlace {
    private const val REACH = 100f
    private const val AHEAD = 10f
    private const val PARALLEL = 1e-4f

    fun under(ray: Ray, scene: Scene, projectSeed: Long, flat: Boolean = false): Vector3f {
        val plane = if (flat) crossing(ray.origin.z, ray.direction.z) else crossing(ray.origin.y, ray.direction.y)
        return SurfaceProbe(scene, projectSeed = projectSeed).along(ray, REACH)
            ?: ray.at(plane?.takeIf { flat || it <= REACH } ?: AHEAD)
    }

    fun ground(ray: Ray): Vector3f? = crossing(ray.origin.y, ray.direction.y)?.let(ray::at)

    private fun crossing(origin: Float, direction: Float): Float? =
        if (abs(direction) > PARALLEL) (-origin / direction).takeIf { it > 0f } else null

    fun standOn(gameObject: GameObject, point: Vector3f) {
        val translation = gameObject.getComponent<Transform>()?.translation ?: return
        translation.set(point)
        val bottom = PlacementSpace.verticalExtent(gameObject)?.start ?: point.y
        translation.y += point.y - bottom
    }
}

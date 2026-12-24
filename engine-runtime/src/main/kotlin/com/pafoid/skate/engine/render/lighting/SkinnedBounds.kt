package com.pafoid.skate.engine.render.lighting

import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Bounds of a skinned model in its current pose. A skinned vertex is a weighted mean of its bones' transforms, so it
 * lies inside the sphere around the bind-pose sphere as each bone moves it, wherever a ragdoll or a root motion went.
 */
class SkinnedBounds {
    private val bone = Matrix4f()
    private val moved = Vector3f()

    fun toWorld(bind: ModelBounds, skeleton: SkeletonComponent, world: Matrix4f, outCenter: Vector3f): Float {
        val palette = skeleton.matrixPalette
        if (palette.isEmpty()) return bind.toWorld(world, outCenter)
        outCenter.zero()
        for (m in palette) outCenter.add(m.transformPosition(bind.center, moved))
        world.transformPosition(outCenter.div(palette.size.toFloat()))
        var radius = 0f
        for (m in palette) {
            val r = bind.toWorld(world.mul(m, bone), moved)
            radius = maxOf(radius, moved.distance(outCenter) + r)
        }
        return radius
    }
}

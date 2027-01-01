package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Vector3f

class RunnerShoes {
    private class ShoeVertex(val rest: Vector3f, val joints: List<Pair<Int, Float>>)

    private val meshes by lazy {
        AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao()).loadModel("assets/Models/jimbo.glb").mesh
    }

    private lateinit var soles: List<ShoeVertex>

    private fun solesOf(skeleton: Skeleton): List<ShoeVertex> {
        val shoe = skeleton.getAllBones().filter { HumanoidBone.fromName(it.name) in SHOE }.map { it.index }
        return meshes.flatMap { part ->
            (0 until part.vertices.size / 3).map { v ->
                val slots = (4 * v until 4 * v + 4).filter { part.weights[it] > 0f }
                val rest = Vector3f(part.vertices[3 * v], part.vertices[3 * v + 1], part.vertices[3 * v + 2])
                ShoeVertex(rest, slots.map { part.joints[it] to part.weights[it] })
            }
        }.filter { vertex -> vertex.rest.y < SOLE_REST_HEIGHT && vertex.joints.any { it.first in shoe } }
    }

    fun of(runner: GameObject): List<Vector3f> {
        val skeleton = runner.requireComponent<SkeletonComponent>()
        val world = runner.requireComponent<Transform>().worldMatrix
        if (!::soles.isInitialized) soles = solesOf(skeleton.pose.skeleton)
        return soles.map { vertex ->
            val p = Vector3f()
            vertex.joints.forEach { (bone, weight) ->
                p.add(skeleton.matrixPalette[bone].transformPosition(Vector3f(vertex.rest)).mul(weight))
            }
            world.transformPosition(p)
        }
    }

    private companion object {
        const val SOLE_REST_HEIGHT = 0.03f
        val SHOE = setOf(
            HumanoidBone.LEFT_FOOT, HumanoidBone.LEFT_TOES, HumanoidBone.RIGHT_FOOT, HumanoidBone.RIGHT_TOES,
        )
    }
}

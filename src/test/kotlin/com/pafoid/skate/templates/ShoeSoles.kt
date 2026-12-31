package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.utils.SkeletonMath
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.abs

class ShoeSoles(private val skeleton: Skeleton) {
    private class Vertex(val rest: Vector3f, val joints: List<Pair<Int, Float>>)

    private val palette = Array(skeleton.boneCount) { Matrix4f() }
    private val shoes = AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao())
        .loadModel("assets/Models/james.glb").mesh.let { meshes ->
            listOf("Left", "Right").map { side ->
                val bones = listOf("Foot", "ToeBase").map { skeleton.getBoneByName(side + it).orFail().index }
                meshes.flatMap { part ->
                    (0 until part.vertices.size / 3).map { v ->
                        val slots = (4 * v until 4 * v + 4).filter { part.weights[it] > 0f }
                        val rest = Vector3f(part.vertices[3 * v], part.vertices[3 * v + 1], part.vertices[3 * v + 2])
                        Vertex(rest, slots.map { part.joints[it] to part.weights[it] })
                    }
                }.filter { vertex -> vertex.rest.y < SOLE_REST_HEIGHT && vertex.joints.any { it.first in bones } }
            }
        }

    fun heights(pose: SkeletonPose, toBoard: Matrix4f): List<Float> {
        SkeletonMath.buildSkinMatrices(pose, palette)
        return shoes.map { shoe ->
            shoe.map { skinned(it, toBoard) }
                .filter { abs(it.x) < SkateboardShape.HALF_WIDTH && abs(it.z) < SkateboardShape.LENGTH / 2f }
                .minOf { it.y - DECK_TOP - SkateboardShape.kick(it.z) }
        }
    }

    private fun skinned(vertex: Vertex, toBoard: Matrix4f): Vector3f {
        val p = Vector3f()
        vertex.joints.forEach { (bone, weight) ->
            p.add(palette[bone].transformPosition(Vector3f(vertex.rest)).mul(weight))
        }
        return toBoard.transformPosition(p)
    }

    private companion object {
        const val SOLE_REST_HEIGHT = 0.03f
        const val BOARD_ORIGIN_HEIGHT = 0.05f
        const val DECK_TOP = SkateboardShape.DECK_TOP - BOARD_ORIGIN_HEIGHT
    }
}

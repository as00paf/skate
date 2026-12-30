package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.surface.MeshTrails
import com.pafoid.skate.engine.terrain.surface.TrailStore
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

class MeshTrailGround {
    private data class Piece(val model: `3dModel`, val world: Matrix4f)

    private class Triangle(val a: Vector3f, val b: Vector3f, val c: Vector3f) {
        private val area = (b.x - a.x) * (c.z - a.z) - (c.x - a.x) * (b.z - a.z)

        val isUpright: Boolean get() = abs(area) < MIN_AREA

        fun touches(x0: Float, z0: Float): Boolean {
            val x1 = x0 + TrailStore.TILE_METRES
            val z1 = z0 + TrailStore.TILE_METRES
            return maxOf(a.x, b.x, c.x) >= x0 && minOf(a.x, b.x, c.x) <= x1 &&
                maxOf(a.z, b.z, c.z) >= z0 && minOf(a.z, b.z, c.z) <= z1
        }

        fun heightAt(x: Float, z: Float): Float? {
            val v = ((x - a.x) * (c.z - a.z) - (c.x - a.x) * (z - a.z)) / area
            val w = ((b.x - a.x) * (z - a.z) - (x - a.x) * (b.z - a.z)) / area
            val inside = v >= -EDGE && w >= -EDGE && v + w <= 1f + EDGE
            return if (inside) a.y + v * (b.y - a.y) + w * (c.y - a.y) else null
        }
    }

    private var pieces: List<Piece> = emptyList()
    private var triangles: List<Triangle> = emptyList()
    private val tiles = HashMap<Long, List<Triangle>>()
    private val heights = HashMap<Long, Float?>()

    fun update(scene: Scene) {
        val now = ArrayList<Piece>()
        fun walk(go: GameObject) {
            if (!go.isEnabled) return
            val model = go.getComponent<RenderComponent>()?.model
            val world = go.getComponent<Transform>()?.worldMatrix
            if (model != null && world != null && MeshTrails.asks(go)) now += Piece(model, Matrix4f(world))
            go.children.forEach(::walk)
        }
        walk(scene)
        if (now == pieces) return
        pieces = now
        triangles = now.flatMap { piece -> piece.model.mesh.flatMap { triangles(it, piece.world) } }
        tiles.clear()
        heights.clear()
    }

    fun heightAt(x: Float, z: Float): Float? {
        val key = TrailStore.tileKey((x / TrailStore.TEXEL).roundToInt(), (z / TrailStore.TEXEL).roundToInt())
        if (key !in heights) heights[key] = trianglesNear(x, z).mapNotNull { it.heightAt(x, z) }.maxOrNull()
        return heights[key]
    }

    private fun trianglesNear(x: Float, z: Float): List<Triangle> {
        val tx = floor(x / TrailStore.TILE_METRES).toInt()
        val tz = floor(z / TrailStore.TILE_METRES).toInt()
        return tiles.getOrPut(TrailStore.tileKey(tx, tz)) {
            val x0 = tx * TrailStore.TILE_METRES
            val z0 = tz * TrailStore.TILE_METRES
            triangles.filter { it.touches(x0, z0) }
        }
    }

    private fun triangles(part: MeshPart, world: Matrix4f): List<Triangle> {
        val vertices = part.vertices
        val indices = part.indices
        fun corner(i: Int): Vector3f {
            val at = (if (indices.isEmpty()) i else indices[i]) * 3
            return world.transformPosition(Vector3f(vertices[at], vertices[at + 1], vertices[at + 2]))
        }
        val corners = if (indices.isEmpty()) vertices.size / 3 else indices.size
        return (0 until corners / 3).map { Triangle(corner(it * 3), corner(it * 3 + 1), corner(it * 3 + 2)) }
            .filterNot { it.isUpright }
    }

    private companion object {
        const val MIN_AREA = 1e-6f
        const val EDGE = 1e-3f
    }
}

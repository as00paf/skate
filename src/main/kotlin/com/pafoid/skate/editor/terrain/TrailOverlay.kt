package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.terrain.surface.TrailTile
import org.joml.Vector3f
import kotlin.math.sqrt

object TrailOverlay {
    @Volatile
    var enabled = false

    const val RANGE = 60f

    const val MAX_TILES = 48

    const val BLOCK = 8

    const val EXAGGERATION = 8f

    const val DEEP = 0.1f

    private const val LIFT = 0.05f
    private const val OUTLINE_STEPS = 4

    val SHALLOW_COLOR = Vector3f(1f, 0.95f, 0.2f)
    val DEEP_COLOR = Vector3f(1f, 0.15f, 0.1f)
    val OUTLINE_COLOR = Vector3f(0.3f, 0.8f, 1f)

    fun interface Lines {
        fun line(from: Vector3f, to: Vector3f, color: Vector3f)
    }

    fun draw(store: TrailStore, origin: Vector3f, height: (Float, Float) -> Float?, camera: Vector3f, lines: Lines): Int {
        if (store.tileCount == 0) return 0
        val camX = camera.x - origin.x
        val camZ = camera.z - origin.z
        val near = ArrayList<Pair<TrailTile, Float>>()
        store.forEachTile { t ->
            val dx = (t.tx + 0.5f) * TrailStore.TILE_METRES - camX
            val dz = (t.tz + 0.5f) * TrailStore.TILE_METRES - camZ
            val d = sqrt(dx * dx + dz * dz)
            if (d <= RANGE + TrailStore.TILE_METRES) near += t to d
        }
        near.sortBy { it.second }
        val drawn = near.take(MAX_TILES)
        for ((tile, _) in drawn) drawTile(tile, origin, height, lines)
        return drawn.size
    }

    private fun drawTile(tile: TrailTile, origin: Vector3f, height: (Float, Float) -> Float?, lines: Lines) {
        val ground = { lx: Float, lz: Float -> height(lx, lz)?.let { Vector3f(lx, it + LIFT, lz).add(origin) } }
        drawOutline(tile, ground, lines)
        drawTicks(tile, ground, lines)
    }

    private fun drawOutline(tile: TrailTile, ground: (Float, Float) -> Vector3f?, lines: Lines) {
        val x0 = tile.tx * TrailStore.TILE_METRES
        val z0 = tile.tz * TrailStore.TILE_METRES
        val side = TrailStore.TILE_METRES
        val corners = arrayOf(0f to 0f, side to 0f, side to side, 0f to side, 0f to 0f)
        for (c in 0 until 4) {
            val (ax, az) = corners[c]
            val (bx, bz) = corners[c + 1]
            val points = (0..OUTLINE_STEPS).map {
                val t = it.toFloat() / OUTLINE_STEPS
                ground(x0 + ax + (bx - ax) * t, z0 + az + (bz - az) * t)
            }
            points.zipWithNext { from, to -> if (from != null && to != null) lines.line(from, to, OUTLINE_COLOR) }
        }
    }

    private fun drawTicks(tile: TrailTile, ground: (Float, Float) -> Vector3f?, lines: Lines) {
        val blocks = 0 until TrailStore.TILE_TEXELS step BLOCK
        for (bj in blocks) for (bi in blocks) {
            val depth = deepestIn(tile, bi, bj)
            if (depth <= 0f) continue
            val lx = tile.tx * TrailStore.TILE_METRES + (bi + BLOCK * 0.5f) * TrailStore.TEXEL
            val lz = tile.tz * TrailStore.TILE_METRES + (bj + BLOCK * 0.5f) * TrailStore.TEXEL
            ground(lx, lz)?.let { foot ->
                lines.line(foot, Vector3f(foot).add(0f, depth * EXAGGERATION, 0f), colorOf(depth))
            }
        }
    }

    private fun deepestIn(tile: TrailTile, bi: Int, bj: Int): Float {
        val end = TrailStore.TILE_TEXELS
        return (bj until minOf(bj + BLOCK, end)).maxOf { j ->
            (bi until minOf(bi + BLOCK, end)).maxOf { i -> tile.depthAt(i, j) }
        }
    }

    fun colorOf(depth: Float): Vector3f {
        val t = (depth / DEEP).coerceIn(0f, 1f)
        return Vector3f(SHALLOW_COLOR).lerp(DEEP_COLOR, t)
    }
}

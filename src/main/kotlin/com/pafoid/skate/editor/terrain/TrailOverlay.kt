package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.terrain.surface.TrailTile
import org.joml.Vector3f
import kotlin.math.sqrt

/**
 * The deformation overlay (EDT-150, REN-44 §8): shows where trails pressed the ground, in the viewport, edit mode and
 * Play alike. Each trail tile near the camera gets its 4 m outline on the ground, and every 40 cm block a vertical tick
 * as tall as the block's deepest texel × [EXAGGERATION], yellow when shallow and red from [DEEP] down. It reads the
 * terrain's CPU [TrailStore], so it needs nothing from the renderer.
 */
object TrailOverlay {
    @Volatile
    var enabled = false

    /** Tiles farther than this from the camera (horizontally) are not drawn. */
    const val RANGE = 60f

    /** The nearest tiles drawn at most, to bound the lines per frame. */
    const val MAX_TILES = 48

    /** Texels per tick side: 8 × 5 cm = 40 cm. */
    const val BLOCK = 8

    /** Ticks are this many times taller than the trail is deep, so 3 cm of sand reads as 24 cm. */
    const val EXAGGERATION = 8f

    /** Depth drawn fully red. */
    const val DEEP = 0.1f

    private const val LIFT = 0.05f
    private const val OUTLINE_STEPS = 4

    val SHALLOW_COLOR = Vector3f(1f, 0.95f, 0.2f)
    val DEEP_COLOR = Vector3f(1f, 0.15f, 0.1f)
    val OUTLINE_COLOR = Vector3f(0.3f, 0.8f, 1f)

    /** One debug line, world space. */
    fun interface Lines {
        fun line(from: Vector3f, to: Vector3f, color: Vector3f)
    }

    /**
     * Draws [store]'s tiles near [camera] (world) for a terrain whose local origin is at [origin] (world); [height]
     * gives the ground height at terrain-local (x, z). Returns the tiles drawn.
     */
    fun draw(store: TrailStore, origin: Vector3f, height: (Float, Float) -> Float, camera: Vector3f, lines: Lines): Int {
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

    private fun drawTile(tile: TrailTile, origin: Vector3f, height: (Float, Float) -> Float, lines: Lines) {
        val n = TrailStore.TILE_TEXELS
        val x0 = tile.tx * TrailStore.TILE_METRES
        val z0 = tile.tz * TrailStore.TILE_METRES
        fun ground(lx: Float, lz: Float) = Vector3f(lx, height(lx, lz) + LIFT, lz).add(origin)

        // Outline, a few segments per edge so it follows the ground
        val side = TrailStore.TILE_METRES
        val corners = arrayOf(0f to 0f, side to 0f, side to side, 0f to side, 0f to 0f)
        for (c in 0 until 4) {
            val (ax, az) = corners[c]
            val (bx, bz) = corners[c + 1]
            for (s in 0 until OUTLINE_STEPS) {
                val t0 = s.toFloat() / OUTLINE_STEPS
                val t1 = (s + 1f) / OUTLINE_STEPS
                lines.line(
                    ground(x0 + ax + (bx - ax) * t0, z0 + az + (bz - az) * t0),
                    ground(x0 + ax + (bx - ax) * t1, z0 + az + (bz - az) * t1),
                    OUTLINE_COLOR,
                )
            }
        }

        // A tick per block holding any trail, as deep as its deepest texel
        for (bj in 0 until n step BLOCK) for (bi in 0 until n step BLOCK) {
            var depth = 0f
            for (j in bj until minOf(bj + BLOCK, n)) for (i in bi until minOf(bi + BLOCK, n)) {
                val d = tile.depthAt(i, j)
                if (d > depth) depth = d
            }
            if (depth <= 0f) continue
            val lx = x0 + (bi + BLOCK * 0.5f) * TrailStore.TEXEL
            val lz = z0 + (bj + BLOCK * 0.5f) * TrailStore.TEXEL
            val foot = ground(lx, lz)
            lines.line(foot, Vector3f(foot).add(0f, depth * EXAGGERATION, 0f), colorOf(depth))
        }
    }

    /** Yellow for a trail just pressed in, red from [DEEP] down. */
    fun colorOf(depth: Float): Vector3f {
        val t = (depth / DEEP).coerceIn(0f, 1f)
        return Vector3f(SHALLOW_COLOR).lerp(DEEP_COLOR, t)
    }
}

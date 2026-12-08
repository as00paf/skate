package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.terrain.HeightField
import com.pafoid.skate.engine.terrain.TerrainLayout
import org.joml.Vector3f

/**
 * `TERRAIN` placement (REN-29 §4.5): the height and normal of a terrain's [HeightField] (terrain-local metres) for a
 * terrain at [origin]. Outside the terrain's [layout], nothing is hit.
 */
class HeightFieldSurfaceProbe(
    private val field: HeightField,
    private val layout: TerrainLayout,
    private val origin: Vector3f,
) : SurfaceProbe {
    private val normal = Vector3f()

    override fun castDown(x: Float, z: Float, top: Float, bottom: Float, layerMask: Int, mode: SurfaceHitMode, out: SurfaceHits) {
        out.clear()
        val lx = x - origin.x
        val lz = z - origin.z
        if (!layout.contains(lx, lz)) return
        val y = field.heightAt(lx, lz) + origin.y
        if (y > top || y < bottom) return
        field.normalAt(lx, lz, normal)
        out.add(y, normal.x, normal.y, normal.z)
    }
}

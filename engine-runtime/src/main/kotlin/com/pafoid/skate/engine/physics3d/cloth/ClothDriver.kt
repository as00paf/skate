package com.pafoid.skate.engine.physics3d.cloth

import org.joml.Matrix4f
import org.joml.Vector3f

/** What a cloth follows and where its result goes. Positions are world space, three floats per particle. */
interface ClothDriver {
    val topology: ClothTopology

    /**
     * Sets this frame's animated target of every particle, and the body capsules, on [solver]. [world] is the cloth
     * object's world matrix. False when there is no pose this frame: the cloth is left as it is.
     */
    fun pose(world: Matrix4f, solver: ClothSolver): Boolean

    fun apply(positions: FloatArray) {}
}

/**
 * A flag or banner: a [width] × [height] grid in the object's XY plane, its top edge (local y = 0, x centred on the
 * origin) pinned to the object and the rows hanging down local −Y. Rotate the object to pin another edge, for a flag
 * on a pole a quarter turn about Z. Rest lengths are taken from [world] at build time, so a scaled object keeps them.
 */
class PlaneClothDriver(
    val width: Float,
    val height: Float,
    profile: ClothProfile,
    world: Matrix4f,
) : ClothDriver {
    private val rows = profile.rows.coerceAtLeast(2)
    private val columns = profile.columns.coerceAtLeast(1)
    private val local = FloatArray(rows * columns * 3)
    private val tmp = Vector3f()

    override val topology: ClothTopology

    init {
        for (r in 0 until rows) {
            for (c in 0 until columns) {
                val o = (r * columns + c) * 3
                local[o] = if (columns == 1) 0f else (c.toFloat() / (columns - 1) - 0.5f) * width
                local[o + 1] = -r.toFloat() / (rows - 1) * height
            }
        }
        val rest = FloatArray(local.size)
        for (i in 0 until rows * columns) {
            world.transformPosition(local[i * 3], local[i * 3 + 1], local[i * 3 + 2], tmp)
            rest[i * 3] = tmp.x; rest[i * 3 + 1] = tmp.y; rest[i * 3 + 2] = tmp.z
        }
        topology = clothGrid(rows, columns, rest, profile, ClothShape.PLANE)
    }

    override fun pose(world: Matrix4f, solver: ClothSolver): Boolean {
        for (i in 0 until topology.particleCount) {
            world.transformPosition(local[i * 3], local[i * 3 + 1], local[i * 3 + 2], tmp)
            solver.setTarget(i, tmp.x, tmp.y, tmp.z)
        }
        return true
    }
}

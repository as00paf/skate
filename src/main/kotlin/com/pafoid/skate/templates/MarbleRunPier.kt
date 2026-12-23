package com.pafoid.skate.templates

import com.pafoid.skate.templates.ObjMesh.Companion.SIDES
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal class MarbleRunPier(
    halfWidth: Float,
    private val undersideNear: Float,
    private val undersideFar: Float,
    private val zNear: Float,
    private val zFar: Float,
) {
    private class Arch(val center: Float, val radius: Float, val spring: Float)

    private val mesh = ObjMesh()
    private val width = halfWidth - INSET
    private val near = zNear - END_INSET
    private val far = zFar + END_INSET

    fun build(): ObjMesh {
        val arches = arches()
        var from = near
        endFace(near, 1f, underside(near))
        for (arch in arches) {
            leg(from, arch.center + arch.radius)
            endFace(arch.center + arch.radius, -1f, arch.spring)
            endFace(arch.center - arch.radius, 1f, arch.spring)
            vault(arch)
            from = arch.center - arch.radius
        }
        leg(from, far)
        endFace(far, -1f, underside(far))
        return mesh
    }

    private fun underside(z: Float) = undersideNear + (undersideFar - undersideNear) * (zNear - z) / (zNear - zFar)

    private fun arches(): List<Arch> {
        if (zNear - zFar < SHORTEST_ARCHED) return emptyList()
        val count = ((zNear - zFar) / BAY).roundToInt()
        val bay = (near - far) / count
        val radius = (bay - min(1.5f, bay * 0.3f)) / 2f
        val spring = min(undersideNear, undersideFar) - CROWN - radius
        return List(count) { Arch(near - bay * (it + 0.5f), radius, spring) }
    }

    private fun leg(from: Float, to: Float) {
        for (side in SIDES) {
            val x = side * width
            val outward = Vector3f(side, 0f, 0f)
            WATERLINE.zipWithNext { low, high -> wall(outward, low, high, Vector3f(x, 0f, from), Vector3f(x, 0f, to)) }
            val foot = WATERLINE.last()
            mesh.face(MarbleRunPalette.WALL, outward, listOf(
                Vector3f(x, foot, from), Vector3f(x, foot, to),
                Vector3f(x, underside(to), to), Vector3f(x, underside(from), from),
            ))
        }
        val low = Vector3f(-width, BED, to)
        val high = Vector3f(width, SEA, from)
        fun footing(sideways: Float, up: Float, along: Float, color: Vector3fc) =
            mesh.box(Vector3f(low).sub(sideways, 0f, along), Vector3f(high).add(sideways, up, along), color)
        footing(0.35f, 0.55f, 0.3f, MarbleRunPalette.FOOTING)
        footing(0.16f, 0.85f, 0.14f, MarbleRunPalette.WALL)
    }

    private fun endFace(z: Float, facing: Float, top: Float) {
        (WATERLINE + top).zipWithNext { low, high ->
            wall(Vector3f(0f, 0f, facing), low, high, Vector3f(-width, 0f, z), Vector3f(width, 0f, z))
        }
    }

    private fun wall(
        outward: Vector3f, low: Float, high: Float, from: Vector3f, to: Vector3f,
    ) = mesh.face(outward, listOf(
        ObjCorner(Vector3f(from.x, low, from.z), stain(low)), ObjCorner(Vector3f(to.x, low, to.z), stain(low)),
        ObjCorner(Vector3f(to.x, high, to.z), stain(high)), ObjCorner(Vector3f(from.x, high, from.z), stain(high)),
    ))

    private fun vault(arch: Arch) {
        fun rim(step: Int, radius: Float, x: Float): Vector3f {
            val angle = PI.toFloat() * step / ARCH_STEPS
            return Vector3f(x, arch.spring + radius * sin(angle), arch.center + radius * cos(angle))
        }
        for (step in 0 until ARCH_STEPS) {
            val middle = PI.toFloat() * (step + 0.5f) / ARCH_STEPS
            val inward = Vector3f(0f, -sin(middle), -cos(middle))
            fun strip(radiusA: Float, xA: Float, radiusB: Float, xB: Float) =
                listOf(
                    rim(step, radiusA, xA), rim(step + 1, radiusA, xA), rim(step + 1, radiusB, xB),
                    rim(step, radiusB, xB),
                )
            mesh.face(MarbleRunPalette.WALL, inward, strip(arch.radius, -width, arch.radius, width))
            for (side in SIDES) {
                val x = side * width
                val proud = side * (width + 0.06f)
                val low = rim(step, arch.radius, x)
                val high = rim(step + 1, arch.radius, x)
                val outward = Vector3f(side, 0f, 0f)
                mesh.face(MarbleRunPalette.WALL, outward, listOf(
                    low, high, Vector3f(x, underside(high.z), high.z), Vector3f(x, underside(low.z), low.z),
                ))
                mesh.face(MarbleRunPalette.STONE, outward, strip(arch.radius, proud, arch.radius + RING, proud))
                mesh.face(MarbleRunPalette.STONE, inward, strip(arch.radius, x, arch.radius, proud))
            }
        }
    }

    companion object {
        const val SEA = -7f
        const val BED = SEA - 9f
        private const val INSET = 0.3f
        private const val END_INSET = 0.12f
        private const val BAY = 5.4f
        private const val SHORTEST_ARCHED = 7f
        private const val CROWN = 0.55f
        private const val RING = 0.32f
        private const val ARCH_STEPS = 12
        private val WATERLINE = listOf(BED, SEA + 0.7f, SEA + 2.2f)

        fun stain(y: Float): Vector3fc {
            val dry = ((y - WATERLINE[1]) / (WATERLINE[2] - WATERLINE[1])).coerceIn(0f, 1f)
            return Vector3f(MarbleRunPalette.WET).lerp(MarbleRunPalette.WALL, max(0f, dry))
        }
    }
}

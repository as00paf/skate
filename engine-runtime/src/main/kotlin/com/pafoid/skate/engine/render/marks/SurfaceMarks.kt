package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import org.joml.Vector3f
import org.joml.Vector3fc
import org.joml.Vector4f
import org.joml.Vector4fc

internal const val VERTICES_PER_QUAD = 4

/** Each kind has its own [budget] of segments; its oldest go first, and never those of another kind. */
enum class MarkKind(val budget: Int, internal val layout: VertexLayoutDesc) {
    SKID(2000, SurfaceMarkVertices.LAYOUT),
    HOLE(256, SurfaceHoleVertices.LAYOUT),
    ;

    internal val floatsPerSegment: Int
        get() = VERTICES_PER_QUAD * layout.bindings.single().stride / Float.SIZE_BYTES
}

/**
 * Marks on the scene's surfaces, on any mesh or terrain: tyre marks, which darken what is under them, and bullet
 * holes, lit like the surface. Each scene has its own, in [com.pafoid.skate.engine.ecs.Scene.surfaceMarks]: they are
 * never saved and go with the scene, so Stop and a restart leave none behind. Main thread only.
 */
class SurfaceMarks {
    private val rings = MarkKind.entries.map { MarkRing(it.budget, it.floatsPerSegment) }
    private val unitNormal = Vector3f()

    /** Until the renderer has done what [prepareHoles] asks. */
    internal var holesRequested = false

    /**
     * A tyre mark [width] metres wide, for one wheel; reuse it for all of that wheel's marks. With an [owner], such as
     * the ramp it lies on, its marks go when that object breaks or leaves the scene.
     */
    fun strip(width: Float, owner: GameObject? = null): MarkStrip = ring(MarkKind.SKID).strip(width, owner)

    /**
     * A bullet hole at [point] on a surface facing [normal], both in world space. [size] is the side of the whole
     * picture in metres, about four times the hole in its middle. [tint] multiplies the picture's colour, and its w is
     * the opacity. Pass the object that was hit as [owner]: the hole goes when it breaks or leaves the scene.
     *
     * Holes do not follow what they are on, so nothing is laid, and the result is false, when a body that can move
     * carries [owner], or when [normal] is zero.
     */
    @Suppress("LongParameterList")
    fun hole(
        point: Vector3fc, normal: Vector3fc, size: Float, texture: HoleTexture = HoleTexture.DEFAULT,
        tint: Vector4fc = NO_TINT, owner: GameObject? = null,
    ): Boolean {
        require(size > 0f) { "A hole needs a size, not $size" }
        if (normal.lengthSquared() == 0f || (owner != null && canMove(owner))) return false
        normal.normalize(unitNormal)
        val ring = ring(MarkKind.HOLE)
        val hole = ring.open(owner)
        ring.edit(hole) { out, offset ->
            SurfaceHoleVertices.write(point, unitNormal, size, hole * TURN_PER_HOLE, texture, tint, out, offset)
        }
        return true
    }

    /**
     * Loads what holes are drawn with in the next frame, so that the first hole does not stall the game. Call it when
     * play starts if there can be shots.
     */
    fun prepareHoles() {
        ring(MarkKind.HOLE).allocate()
        holesRequested = true
    }

    /** At most the kind's [MarkKind.budget]. */
    fun segmentCount(kind: MarkKind): Int = ring(kind).segmentCount

    /** Strips being laid go on from where they are. */
    fun clear() = rings.forEach { it.clear() }

    internal fun ring(kind: MarkKind): MarkRing = rings[kind.ordinal]

    private companion object {
        val NO_TINT: Vector4fc = Vector4f(1f)

        /** The golden angle: holes side by side never show the same picture the same way up. */
        const val TURN_PER_HOLE = 2.3999632f
    }
}

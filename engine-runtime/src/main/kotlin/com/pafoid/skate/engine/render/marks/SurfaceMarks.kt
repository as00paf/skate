package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.ecs.GameObject

/** Each kind has its own [budget] of segments; its oldest go first, and never those of another kind. */
enum class MarkKind(val budget: Int) {
    SKID(2000),
}

/**
 * Dark marks on the scene's surfaces, such as tyre marks, on any mesh or terrain. They darken what is under them, so
 * they follow its lighting. Each scene has its own, in [com.pafoid.skate.engine.ecs.Scene.surfaceMarks]: they are
 * never saved and go with the scene, so Stop and a restart leave none behind. Main thread only.
 */
class SurfaceMarks {
    private val rings = MarkKind.entries.map { MarkRing(it.budget) }

    /**
     * A tyre mark [width] metres wide, for one wheel; reuse it for all of that wheel's marks. With an [owner], such as
     * the ramp it lies on, its marks go when that object leaves the scene.
     */
    fun strip(width: Float, owner: GameObject? = null): MarkStrip = ring(MarkKind.SKID).strip(width, owner)

    /** At most the kind's [MarkKind.budget]. */
    fun segmentCount(kind: MarkKind): Int = ring(kind).segmentCount

    /** Strips being laid go on from where they are. */
    fun clear() = rings.forEach { it.clear() }

    internal fun ring(kind: MarkKind): MarkRing = rings[kind.ordinal]
}

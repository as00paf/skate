package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * Lays one strip of [SurfaceMarks] behind a moving contact point: call [add] every fixed step while it marks, [end]
 * when it stops. The next [add] starts a new strip.
 */
class MarkStrip internal constructor(
    private val marks: MarkRing,
    width: Float,
    private val owner: GameObject?,
) {
    private val halfWidth = width / 2f
    private val from = MarkEdge()
    private val to = MarkEdge()

    /** Where [from] is, and the latest point the strip reaches. */
    private val start = Vector3f()
    private val tip = Vector3f()
    private val tipNormal = Vector3f()
    private val direction = Vector3f()
    private val unitNormal = Vector3f()
    private val step = Vector3f()
    private val right = Vector3f()

    private var laying = false
    private var hasEdge = false
    private var growing = NONE
    private var latest = NONE
    private var laid = 0

    init {
        require(width > 0f) { "A strip needs a width, not $width" }
    }

    /**
     * The contact is at [point] on a surface facing [normal] (`WheelState.contactPoint` and `contactNormal`), both in
     * world space. [darkness] is the share of light the mark takes away, up to 1 (black); 0 or less ends the strip, as
     * a zero [normal] (no contact) does. A jump, or a sharp edge between two surfaces, starts a new strip.
     */
    fun add(point: Vector3fc, normal: Vector3fc, darkness: Float) {
        if (darkness <= 0f || normal.lengthSquared() == 0f) {
            end()
            return
        }
        normal.normalize(unitNormal)
        if (laying && (point.distance(tip) > MAX_GAP || unitNormal.dot(tipNormal) < MIN_NORMAL_DOT)) end()
        if (laying) extend(point, darkness.coerceAtMost(1f)) else begin(point)
    }

    /** The strip fades out where it is. */
    fun end() {
        if (laid > 1 && marks.holds(latest, owner)) marks.edit(latest, SurfaceMarkVertices::fadeEnd)
        laying = false
    }

    private fun begin(point: Vector3fc) {
        laying = true
        hasEdge = false
        growing = NONE
        laid = 0
        start.set(point)
        tip.set(point)
        tipNormal.set(unitNormal)
    }

    private fun extend(point: Vector3fc, darkness: Float) {
        if (alongSurface(tip, point) < MIN_STEP) return
        if (hasEdge && step.dot(direction) < 0f) turnBack()
        if (alongSurface(start, point) < MIN_STEP) return
        step.normalize(direction)
        direction.cross(unitNormal, right).normalize(halfWidth)
        if (!hasEdge) {
            from.place(start, tipNormal, right, 0f)
            hasEdge = true
        }
        to.place(point, unitNormal, right, darkness)
        if (growing == NONE || !marks.holds(growing, owner)) {
            growing = marks.open(owner)
            laid++
        }
        latest = growing
        marks.edit(growing) { out, offset -> SurfaceMarkVertices.write(from, to, out, offset) }
        tip.set(point)
        tipNormal.set(unitNormal)
        if (start.distance(point) >= SEGMENT_LENGTH) advance()
    }

    /** Leaves the vector from [a] to [b], flattened onto the surface, in [step] and returns its length. */
    private fun alongSurface(a: Vector3fc, b: Vector3fc): Float {
        b.sub(a, step)
        return step.fma(-step.dot(unitNormal), unitNormal).length()
    }

    private fun advance() {
        from.set(to)
        start.set(tip)
        growing = NONE
    }

    /** Going back over the strip: a new edge, because the old one faces the other way and would twist the quad. */
    private fun turnBack() {
        val darkness = to.darkness
        advance()
        step.normalize(right).cross(unitNormal).normalize(halfWidth)
        from.place(start, tipNormal, right, darkness)
    }

    private companion object {
        const val NONE = -1L

        /** Long enough for 1000 m of marks in a scene, short enough to follow a tight bend. */
        const val SEGMENT_LENGTH = 0.5f
        const val MIN_STEP = 0.05f

        /** Farther than a car goes in a step: a respawn or a lost contact. */
        const val MAX_GAP = 4f

        /** 60 degrees. */
        const val MIN_NORMAL_DOT = 0.5f
    }
}

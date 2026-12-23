package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene

/** The segments of one kind of mark: past [budget], each new one takes the place of the oldest. */
internal class MarkRing(val budget: Int) {
    private var data = FloatArray(0)
    private var owners = arrayOfNulls<GameObject>(0)
    private var checkedVersion = -1L
    private var first = 0L
    private var next = 0L

    /** Changes whenever [vertices] or [segmentCount] does. */
    var revision = 0
        private set

    val segmentCount: Int get() = minOf(next - first, budget.toLong()).toInt()

    /** One quad per segment, in [SurfaceMarkVertices.LAYOUT]. */
    val vertices: FloatArray get() = data

    fun strip(width: Float, owner: GameObject? = null) = MarkStrip(this, width, owner)

    fun clear() {
        first = next
        owners.fill(null)
        revision++
    }

    fun open(owner: GameObject?): Long {
        if (data.isEmpty()) data = FloatArray(budget * SurfaceMarkVertices.FLOATS_PER_SEGMENT)
        if (owner != null && owners.isEmpty()) owners = arrayOfNulls(budget)
        val segment = next++
        if (owners.isNotEmpty()) owners[slotOf(segment)] = owner
        if (owner != null) checkedVersion = -1L
        return segment
    }

    /** False once [segment] was replaced, cleared or dropped with its [owner]. */
    fun holds(segment: Long, owner: GameObject?): Boolean =
        segment >= first && segment >= next - budget && owners.getOrNull(slotOf(segment)) === owner

    fun write(segment: Long, from: MarkEdge, to: MarkEdge) {
        SurfaceMarkVertices.write(from, to, data, offsetOf(segment))
        revision++
    }

    fun fadeEnd(segment: Long) {
        SurfaceMarkVertices.fadeEnd(data, offsetOf(segment))
        revision++
    }

    /** Empties the segments whose owner left the scene; looks only after the scene's structure changed. */
    fun dropRemovedOwners() {
        if (owners.isEmpty() || checkedVersion == EcsChanges.version) return
        checkedVersion = EcsChanges.version
        var present: GameObject? = null
        for (slot in owners.indices) {
            val owner = owners[slot]
            if (owner == null || owner === present) continue
            if (isInScene(owner)) present = owner else drop(slot)
        }
    }

    private fun drop(slot: Int) {
        val at = slot * SurfaceMarkVertices.FLOATS_PER_SEGMENT
        data.fill(0f, at, at + SurfaceMarkVertices.FLOATS_PER_SEGMENT)
        owners[slot] = null
        revision++
    }

    private fun slotOf(segment: Long): Int = Math.floorMod(segment - first, budget)

    private fun offsetOf(segment: Long): Int = slotOf(segment) * SurfaceMarkVertices.FLOATS_PER_SEGMENT
}

private fun isInScene(go: GameObject): Boolean {
    var node: GameObject? = go
    while (node != null && node !is Scene && !node.isDead) node = node.parent
    return node is Scene
}

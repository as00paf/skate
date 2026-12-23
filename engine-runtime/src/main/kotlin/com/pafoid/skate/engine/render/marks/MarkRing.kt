package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject

/** The segments of one kind of mark: past [budget], each new one takes the place of the oldest. */
internal class MarkRing(val budget: Int, private val floatsPerSegment: Int) {
    private var data = FloatArray(0)
    private var owners = arrayOfNulls<GameObject>(0)
    private var checkedVersion = -1L
    private var first = 0L
    private var next = 0L

    /** Changes whenever [vertices] or [segmentCount] does. */
    var revision = 0
        private set

    val segmentCount: Int get() = minOf(next - first, budget.toLong()).toInt()

    /** One quad per segment, in its kind's [MarkKind.layout]. */
    val vertices: FloatArray get() = data

    fun strip(width: Float, owner: GameObject? = null) = MarkStrip(this, width, owner)

    fun clear() {
        first = next
        owners.fill(null)
        revision++
    }

    /** Without segments, [vertices] then holds quads of no size. */
    fun allocate() {
        if (segmentCount > 0) return
        data = FloatArray(budget * floatsPerSegment)
        revision++
    }

    fun open(owner: GameObject?): Long {
        if (data.isEmpty()) allocate()
        if (owner != null && owners.isEmpty()) owners = arrayOfNulls(budget)
        val segment = next++
        if (owners.isNotEmpty()) owners[slotOf(segment)] = owner
        if (owner != null) checkedVersion = -1L
        return segment
    }

    /** False once [segment] was replaced, cleared or dropped with its [owner]. */
    fun holds(segment: Long, owner: GameObject?): Boolean =
        segment >= first && segment >= next - budget && owners.getOrNull(slotOf(segment)) === owner

    /** [change] gets [vertices] and where [segment] starts in it. */
    fun edit(segment: Long, change: (FloatArray, Int) -> Unit) {
        change(data, offsetOf(segment))
        revision++
    }

    /** Empties the segments whose owner broke or left the scene; looks only after the scene's structure changed. */
    fun dropRemovedOwners() {
        if (owners.isEmpty() || checkedVersion == EcsChanges.version) return
        checkedVersion = EcsChanges.version
        var present: GameObject? = null
        for (slot in owners.indices) {
            val owner = owners[slot]
            if (owner == null || owner === present) continue
            if (keepsMarks(owner)) present = owner else drop(slot)
        }
    }

    private fun drop(slot: Int) {
        val at = slot * floatsPerSegment
        data.fill(0f, at, at + floatsPerSegment)
        owners[slot] = null
        revision++
    }

    private fun slotOf(segment: Long): Int = Math.floorMod(segment - first, budget)

    private fun offsetOf(segment: Long): Int = slotOf(segment) * floatsPerSegment
}

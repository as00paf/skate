package com.pafoid.skate.engine.animation.replay

/**
 * Preallocated storage of the pose track: a ring of per-character records (entity index, value offset, bone count)
 * and a ring of bone values, plus per frame slot its first record and record count. Offsets are virtual (they only
 * grow); a record is intact while nothing newer overwrote it.
 */
internal class PoseRing(private val frames: Int, characters: Int, bonesPerCharacter: Int) {
    private val records = frames * characters
    val values = FloatArray(Math.multiplyExact(records, bonesPerCharacter * POSE_BONE_STRIDE))
    val entity = IntArray(records)
    private val offset = LongArray(records)
    val bones = IntArray(records)
    private var valueNext = 0L
    private var recordNext = 0L

    private val owner = LongArray(frames) { NO_FRAME }
    private val first = LongArray(frames)
    private val count = IntArray(frames)
    private var frameValueStart = 0L
    private var frameRecordStart = 0L

    val memoryBytes: Long get() = values.size * 4L + records * (4L + 8L + 4L) + frames * (8L + 8L + 4L)

    fun begin(frame: Long) {
        val slot = slot(frame)
        owner[slot] = frame
        first[slot] = recordNext
        frameValueStart = valueNext
        frameRecordStart = recordNext
    }

    /**
     * Reserves a record of [boneCount] bones for [entityIndex] in the frame being written; returns where its values
     * start in [values], or -1 when the frame alone would fill a ring.
     */
    fun add(entityIndex: Int, boneCount: Int): Int {
        val size = boneCount * POSE_BONE_STRIDE
        var at = valueNext
        val physical = (at % values.size).toInt()
        if (physical + size > values.size) at += values.size - physical
        val full = recordNext - frameRecordStart >= records || at + size - frameValueStart > values.size
        if (full) return -1
        val r = (recordNext % records).toInt()
        entity[r] = entityIndex
        offset[r] = at
        bones[r] = boneCount
        recordNext++
        valueNext = at + size
        return (at % values.size).toInt()
    }

    fun end(frame: Long) {
        count[slot(frame)] = (recordNext - frameRecordStart).toInt()
    }

    /** True when [frame] was recorded and none of its records were overwritten since. */
    fun isIntact(frame: Long): Boolean {
        val slot = slot(frame)
        if (owner[slot] != frame) return false
        val head = first[slot]
        val recordsKept = count[slot] == 0 || head >= recordNext - records
        return recordsKept && (count[slot] == 0 || offset[(head % records).toInt()] >= valueNext - values.size)
    }

    /** Where the values of record [r] start in [values]. */
    fun base(r: Int): Int = (offset[r] % values.size).toInt()

    inline fun forEachRecord(frame: Long, action: (Int) -> Unit) {
        val slot = slot(frame)
        val head = firstOf(slot)
        for (k in 0 until countOf(slot)) action(((head + k) % entity.size).toInt())
    }

    fun firstOf(slot: Int): Long = first[slot]

    fun countOf(slot: Int): Int = count[slot]

    fun clear() {
        valueNext = 0
        recordNext = 0
        owner.fill(NO_FRAME)
    }

    fun slot(frame: Long): Int = (frame % frames).toInt()
}

internal const val NO_FRAME = Long.MIN_VALUE

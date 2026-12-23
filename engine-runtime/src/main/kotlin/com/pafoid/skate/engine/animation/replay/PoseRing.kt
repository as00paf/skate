package com.pafoid.skate.engine.animation.replay

/**
 * Storage of the pose track: a ring of per-character records (entity index, bone count, where the values are) and a
 * ring of value blocks. The block ring grows by one block at a time, without a copy, while the next block still holds
 * a frame of the wanted [frames] and [limitBytes] allows it; after that the oldest frames are overwritten and
 * [validFrom] moves up. Frames must be written in order.
 */
@Suppress("TooManyFunctions")
internal class PoseRing(
    private val frames: Int,
    limitBytes: Long,
    private val blockFloats: Int = BLOCK_FLOATS,
) {
    private val maxBlocks = (limitBytes / (blockFloats * 4L)).coerceIn(1L, MAX_BLOCKS).toInt()
    private val blocks = arrayOfNulls<FloatArray>(maxBlocks)
    private val nextBlock = IntArray(maxBlocks)
    private val newestIn = LongArray(maxBlocks) { NO_FRAME }
    private var blockCount = 0
    private var current = NONE
    private var used = 0

    private var records = IntArray(0)
    private var recordNext = 0L
    private val capacity: Int get() = records.size / RECORD_STRIDE

    private val first = LongArray(frames)
    private val count = IntArray(frames)
    private var newest = NO_FRAME

    /** The oldest frame with every record still stored; [NO_FRAME] when nothing is recorded. */
    var validFrom = NO_FRAME
        private set

    val memoryBytes: Long
        get() = blockCount * (blockFloats * 4L) + records.size * 4L + maxBlocks * (8L + 4L + 8L) + frames * (8L + 4L)

    /** Allocates what the wanted frames of [characters] characters need, [floats] values a frame in all. */
    fun reserve(characters: Int, floats: Int, largest: Int) {
        if (characters == 0) return
        val kept = minOf(frames.toLong(), maxBlocks.toLong() * blockFloats / floats + 1)
        val perBlock = (blockFloats - largest).coerceAtLeast(1)
        val wanted = (kept * floats + perBlock - 1) / perBlock + 1
        while (blockCount < minOf(wanted, maxBlocks.toLong())) addBlock()
        val neededRecords = Math.toIntExact(kept * characters)
        if (capacity < neededRecords) resizeRecords(neededRecords)
    }

    fun begin(frame: Long) {
        newest = frame
        first[slot(frame)] = recordNext
        count[slot(frame)] = 0
        validFrom = if (validFrom == NO_FRAME) frame else maxOf(validFrom, frame - frames + 1)
    }

    /**
     * Reserves a record of [boneCount] bones for [entityIndex] in the frame being written: its index, or -1 when the
     * frame alone fills the storage.
     */
    fun add(entityIndex: Int, boneCount: Int): Int {
        val size = boneCount * POSE_BONE_STRIDE
        val fits = current != NONE && used + size <= blockFloats
        val stored = fits || (size <= blockFloats && enterNextBlock())
        if (!stored) return NONE
        if (recordNext - first[slot(validFrom)] >= capacity) resizeRecords(maxOf(capacity * 2, MIN_RECORDS))
        val r = (recordNext % capacity).toInt()
        val at = r * RECORD_STRIDE
        records[at] = entityIndex
        records[at + 1] = boneCount
        records[at + 2] = current
        records[at + 3] = used
        recordNext++
        count[slot(newest)]++
        used += size
        newestIn[current] = newest
        return r
    }

    private fun enterNextBlock(): Boolean {
        val next = if (current == NONE) 0 else nextBlock[current]
        val stillWanted = blockCount == 0 || newestIn[next] > newest - frames
        val entered = if (stillWanted && blockCount < maxBlocks) addBlock() else next
        val held = newestIn[entered]
        if (held == newest) return false
        if (held != NO_FRAME) validFrom = maxOf(validFrom, held + 1)
        current = entered
        used = 0
        return true
    }

    private fun addBlock(): Int {
        val added = blockCount++
        blocks[added] = FloatArray(blockFloats)
        val after = if (current == NONE) 0 else current
        nextBlock[added] = nextBlock[after]
        nextBlock[after] = added
        return added
    }

    private fun resizeRecords(size: Int) {
        val grown = IntArray(size * RECORD_STRIDE)
        val oldest = if (validFrom == NO_FRAME) recordNext else first[slot(validFrom)]
        for (r in oldest until recordNext) {
            val from = (r % capacity).toInt() * RECORD_STRIDE
            records.copyInto(grown, (r % size).toInt() * RECORD_STRIDE, from, from + RECORD_STRIDE)
        }
        records = grown
    }

    /** True when every record written for [frame] is still stored. */
    fun isIntact(frame: Long): Boolean = validFrom != NO_FRAME && frame in validFrom..newest

    fun entity(r: Int): Int = records[r * RECORD_STRIDE]

    fun bones(r: Int): Int = records[r * RECORD_STRIDE + 1]

    fun values(r: Int): FloatArray =
        checkNotNull(blocks[records[r * RECORD_STRIDE + 2]]) { "record $r has no block" }

    /** Where the values of record [r] start in its [values]. */
    fun base(r: Int): Int = records[r * RECORD_STRIDE + 3]

    inline fun forEachRecord(frame: Long, action: (Int) -> Unit) {
        for (k in 0 until countOf(frame)) action(recordAt(frame, k))
    }

    fun countOf(frame: Long): Int = count[slot(frame)]

    fun recordAt(frame: Long, k: Int): Int = ((first[slot(frame)] + k) % capacity).toInt()

    fun clear() {
        newestIn.fill(NO_FRAME)
        current = NONE
        used = 0
        recordNext = 0
        newest = NO_FRAME
        validFrom = NO_FRAME
    }

    private fun slot(frame: Long): Int = (frame % frames).toInt()
}

internal const val NO_FRAME = Long.MIN_VALUE

private const val NONE = -1
private const val RECORD_STRIDE = 4
private const val MIN_RECORDS = 64
private const val BLOCK_FLOATS = 64 * 1024
private const val MAX_BLOCKS = 1L shl 16

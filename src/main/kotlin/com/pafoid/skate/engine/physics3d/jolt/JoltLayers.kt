package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.BroadPhaseLayerInterfaceTable
import com.github.stephengold.joltjni.ObjVsBpFilter
import com.github.stephengold.joltjni.ObjectLayerPairFilterTable

/** Each distinct (layer, mask) pair gets one slot on first use. Native-free, so it is unit tested. */
internal class LayerSlots(val capacity: Int) {
    private val layers = IntArray(capacity)
    private val masks = IntArray(capacity)
    private val lookup = HashMap<Long, Int>()

    var size = 0
        private set

    fun layerOf(slot: Int) = layers[slot]
    fun maskOf(slot: Int) = masks[slot]

    /** A new slot reports every existing slot it collides with, so the native pair table updates incrementally. */
    fun slotFor(layer: Int, mask: Int, onNewPair: (Int, Int) -> Unit = { _, _ -> }): Int {
        val key = (layer.toLong() shl 32) or (mask.toLong() and 0xFFFFFFFFL)
        lookup[key]?.let { return it }
        check(size < capacity) { "Jolt backend supports at most $capacity distinct collision layer/mask combinations" }
        val slot = size++
        layers[slot] = layer
        masks[slot] = mask
        lookup[key] = slot
        for (other in 0..slot) if (collides(slot, other)) onNewPair(slot, other)
        return slot
    }

    fun collides(a: Int, b: Int): Boolean =
        (layers[a] and masks[b]) != 0 && (layers[b] and masks[a]) != 0
}

/**
 * The broad-phase filter accepts everything; the exact rule is in the pair table, so no Java callback runs during the
 * step.
 */
internal class JoltLayers(slotCapacity: Int = DEFAULT_SLOTS) : AutoCloseable {
    val slots = LayerSlots(slotCapacity)
    private val objectLayerCount = slotCapacity * 2

    val pairFilter = ObjectLayerPairFilterTable(objectLayerCount)
    val broadPhaseLayers = BroadPhaseLayerInterfaceTable(objectLayerCount, BROAD_PHASE_LAYERS).also { table ->
        for (layer in 0 until objectLayerCount) table.mapObjectToBroadPhaseLayer(layer, if (layer % 2 == 0) NON_MOVING else MOVING)
    }
    val objectVsBroadPhase = ObjVsBpFilter(objectLayerCount, BROAD_PHASE_LAYERS)

    /** Object layer for a body on ([layer], [mask]); [moving] is false for static bodies. */
    fun objectLayer(layer: Int, mask: Int, moving: Boolean): Int {
        val slot = slots.slotFor(layer, mask) { a, b ->
            // Static-vs-static pairs never need testing
            pairFilter.enableCollision(objectLayerOf(a, true), objectLayerOf(b, true))
            pairFilter.enableCollision(objectLayerOf(a, true), objectLayerOf(b, false))
            pairFilter.enableCollision(objectLayerOf(a, false), objectLayerOf(b, true))
        }
        return objectLayerOf(slot, moving)
    }

    override fun close() {
        objectVsBroadPhase.close()
        broadPhaseLayers.close()
        pairFilter.close()
    }
}

private const val NON_MOVING = 0
private const val MOVING = 1
private const val BROAD_PHASE_LAYERS = 2
private const val DEFAULT_SLOTS = 128

/** Object layer of [slot]: even for static bodies (non-moving broad phase), odd for moving ones. */
internal fun objectLayerOf(slot: Int, moving: Boolean) = slot * 2 + if (moving) 1 else 0

internal fun slotOfObjectLayer(objectLayer: Int) = objectLayer / 2

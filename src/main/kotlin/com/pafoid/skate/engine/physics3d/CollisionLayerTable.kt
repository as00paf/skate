package com.pafoid.skate.engine.physics3d

import kotlinx.serialization.Serializable

/** Layer bits of layer 0, the Default layer bodies start on (`RigidBody3D.collisionLayer`) and terrain uses. */
const val DEFAULT_LAYER_BIT = 1

/**
 * Immutable, so an undo command keeps both tables. The matrix narrows each body's mask ([effectiveMask]); a default
 * table changes nothing.
 */
@Serializable
data class CollisionLayerTable(
    /** Name per layer index; missing or blank entries are unnamed. */
    val names: List<String> = emptyList(),
    /** `rows[i]` = bits of the layers layer `i` collides with; a missing row collides with everything. */
    val rows: List<Int> = emptyList(),
) {
    fun nameOf(layer: Int): String? = names.getOrNull(checked(layer))?.trim()?.takeIf { it.isNotEmpty() }

    fun row(layer: Int): Int = rows.getOrNull(checked(layer)) ?: ALL_LAYERS

    fun collides(a: Int, b: Int): Boolean = CollisionLayers.contains(row(a), b)

    /** This table with [layer] renamed; a blank [name] clears it. */
    fun withName(layer: Int, name: String): CollisionLayerTable {
        checked(layer)
        val list = MutableList(maxOf(names.size, layer + 1)) { names.getOrElse(it) { "" } }
        list[layer] = name.trim()
        return copy(names = list.dropLastWhile { it.isEmpty() })
    }

    /** This table with the pair ([a], [b]) enabled or disabled, both ways. */
    fun withPair(a: Int, b: Int, enabled: Boolean): CollisionLayerTable {
        checked(a)
        checked(b)
        val list = MutableList(CollisionLayers.COUNT) { row(it) }
        list[a] = CollisionLayers.with(list[a], b, enabled)
        list[b] = CollisionLayers.with(list[b], a, enabled)
        return copy(rows = if (list.all { it == ALL_LAYERS }) emptyList() else list)
    }

    /** Union of the rows of every layer set in [layerBits]: what a body on those layers may collide with. */
    fun maskFor(layerBits: Int): Int {
        if (rows.isEmpty()) return ALL_LAYERS
        var mask = CollisionLayers.NONE
        for (layer in 0 until CollisionLayers.COUNT) if (CollisionLayers.contains(layerBits, layer)) mask = mask or row(layer)
        return mask
    }

    /** The mask handed to the backend for a body on [layerBits] with its own [mask]. */
    fun effectiveMask(layerBits: Int, mask: Int): Int = mask and maskFor(layerBits)

    /** Layer 0 (the default) and every named layer, lowest first. */
    fun shownLayers(): List<Int> = (0 until CollisionLayers.COUNT).filter { it == 0 || nameOf(it) != null }

    /** Unnamed layers set in [mask] are listed so they can be cleared, except when all are set (as in [ALL_LAYERS]). */
    fun pickerLayers(mask: Int): List<Int> {
        val shown = shownLayers()
        val unnamedSet = CollisionLayers.layers(mask).filter { it !in shown }
        val unnamedCount = CollisionLayers.COUNT - shown.size
        return if (unnamedSet.size == unnamedCount) shown else (shown + unnamedSet).sorted()
    }

    /** First layer above 0 with no name, or null when all are named. */
    fun firstUnnamed(): Int? = (1 until CollisionLayers.COUNT).firstOrNull { nameOf(it) == null }

    private fun checked(layer: Int): Int {
        require(layer in 0 until CollisionLayers.COUNT) { "layer $layer out of 0..${CollisionLayers.COUNT - 1}" }
        return layer
    }
}

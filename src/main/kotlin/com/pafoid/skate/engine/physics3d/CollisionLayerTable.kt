package com.pafoid.skate.engine.physics3d

import kotlinx.serialization.Serializable

/** Layer bits of layer 0, the Default layer bodies start on (`RigidBody3D.collisionLayer`) and terrain uses. */
const val DEFAULT_LAYER_BIT = 1

/**
 * The project's collision layers (PHY-30): a name per layer and a symmetric layer-vs-layer matrix. Immutable: every
 * edit returns a new table, so an undo command keeps the table before and after.
 *
 * Bodies keep their own layer and mask bits (`RigidBody3D.collisionLayer` / `collisionMask`); the matrix narrows the
 * mask the backend sees ([effectiveMask]). Two bodies collide when both effective masks accept the other's layers.
 * A default table changes nothing: every layer collides with every layer.
 */
@Serializable
data class CollisionLayerTable(
    /** Name per layer index; missing or blank entries are unnamed. */
    val names: List<String> = emptyList(),
    /** `rows[i]` = bits of the layers layer `i` collides with; a missing row collides with everything. */
    val rows: List<Int> = emptyList(),
) {
    /** The name given to [layer], or null when it has none. */
    fun nameOf(layer: Int): String? = names.getOrNull(checked(layer))?.trim()?.takeIf { it.isNotEmpty() }

    /** Bits of the layers [layer] collides with. */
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

    /**
     * Layers shown in pickers and in the matrix: layer 0 (the default layer bodies start on) and every named layer,
     * lowest first.
     */
    fun shownLayers(): List<Int> = (0 until CollisionLayers.COUNT).filter { it == 0 || nameOf(it) != null }

    /**
     * Layers a mask picker lists for [mask]: the [shownLayers], plus unnamed layers set in [mask] so they can be
     * cleared. When every unnamed layer is set (as in [ALL_LAYERS]) they are not listed one by one.
     */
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

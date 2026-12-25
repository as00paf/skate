package com.pafoid.skate.engine.physics3d

/** The generic inspector draws it as a list of layers: tick boxes, or a choice of one with [single]. */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class LayerMask(val single: Boolean = false)

/** Bit operations and display text for [LayerMask] fields, free of any UI so they can be tested. */
object CollisionLayers {
    const val COUNT = 32

    const val NONE = 0

    fun contains(mask: Int, layer: Int): Boolean {
        require(layer in 0 until COUNT) { "layer $layer out of 0..${COUNT - 1}" }
        return mask and (1 shl layer) != 0
    }

    fun with(mask: Int, layer: Int, enabled: Boolean): Int {
        require(layer in 0 until COUNT) { "layer $layer out of 0..${COUNT - 1}" }
        val bit = 1 shl layer
        return if (enabled) mask or bit else mask and bit.inv()
    }

    fun isSingle(mask: Int): Boolean = mask.countOneBits() == 1

    fun layers(mask: Int): List<Int> = (0 until COUNT).filter { contains(mask, it) }

    /** [everything], [nothing], the names when at most [maxNames] are set, else [many] with the count. */
    fun summary(mask: Int, name: (Int) -> String, everything: String, nothing: String, many: (Int) -> String, maxNames: Int = 3): String {
        if (mask == ALL_LAYERS) return everything
        if (mask == NONE) return nothing
        val set = layers(mask)
        return if (set.size <= maxNames) set.joinToString(", ") { name(it) } else many(set.size)
    }
}

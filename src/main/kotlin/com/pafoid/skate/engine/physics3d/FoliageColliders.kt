package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.render.vegetation.FoliageType
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-wide cache of the `.skfoliage` types that scatter rules point to (`ScatterRule.foliageType`, REN-38), read
 * for their collider by [ScatterCollider3D] (PHY-57). Each type is read once; one that can't be read counts as having
 * no collider. The host sets [source] (the editor from the open project, an exported game from its pack), as for
 * [CollisionMeshes].
 */
object FoliageColliders {
    private val cache = ConcurrentHashMap<String, Optional<FoliageType>>()

    /** Reads a foliage type by reference; null when unknown. Setting it drops everything cached. */
    @Volatile
    var source: (String) -> FoliageType? = { null }
        set(value) {
            field = value
            cache.clear()
        }

    /** The foliage type [reference] names, or null when it can't be read. The built-in grass never collides. */
    fun get(reference: String): FoliageType? {
        if (reference == FoliageType.DEFAULT_GRASS_ID) return FoliageType.DEFAULT_GRASS
        return cache.computeIfAbsent(reference) { Optional.ofNullable(runCatching { source(it) }.getOrNull()) }.orElse(null)
    }

    /** Forgets [reference] so the next use reads it again (the file changed). */
    fun invalidate(reference: String) {
        cache.remove(reference)
    }

    fun clear() = cache.clear()
}

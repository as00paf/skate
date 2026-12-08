package com.pafoid.skate.engine.assets.foliage

import com.pafoid.skate.engine.render.vegetation.FoliageKind
import com.pafoid.skate.engine.render.vegetation.FoliageType
import java.io.File

/**
 * Renders a `MESH` foliage type's impostor atlas into [out] (REN-29 §4.3, slice 38d: `ImpostorBaker`). Runs on the
 * main thread (GL). Returns false when it could not bake.
 */
fun interface FoliageImpostorBaker {
    fun bake(type: FoliageType, out: File): Boolean
}

/**
 * The asset side of foliage impostors (AST-65): the render module registers [baker]; [FoliageAssets] calls [bake] when
 * a `.skfoliage` is first used in the editor (imported) and again when it changes. The atlas is cached next to the
 * asset as `<name>.skfoliage.impostor.png` ([cacheFile]) and packed with it; the type's blank `impostor` then points
 * at it. Without a baker nothing is baked and the last mesh LOD stays the far LOD.
 */
object FoliageImpostors {
    const val SUFFIX = ".impostor.png"

    @Volatile
    var baker: FoliageImpostorBaker? = null

    fun cacheFile(foliage: File): File = File(foliage.parentFile, foliage.name + SUFFIX)

    /** The cache's path for the asset at [foliagePath] (a project or pack path). */
    fun cachePath(foliagePath: String): String = foliagePath + SUFFIX

    /** Whether [foliage]'s atlas is missing or older than the asset. */
    fun isStale(foliage: File): Boolean = cacheFile(foliage).let { !it.isFile || it.lastModified() < foliage.lastModified() }

    /**
     * Bakes [type] (the contents of [foliage]) when it is a `MESH` type with models, a [baker] is registered and the
     * atlas is stale (or [force]). True when an atlas was written; failures leave the old atlas in place.
     */
    fun bake(foliage: File, type: FoliageType, force: Boolean = false): Boolean {
        val baker = baker ?: return false
        if (type.kind != FoliageKind.MESH || type.effectiveLods().isEmpty()) return false
        if (!force && !isStale(foliage)) return false
        val out = cacheFile(foliage)
        val temp = File(out.parentFile, out.name + ".part")
        return try {
            if (!baker.bake(type, temp) || !temp.isFile) return false
            out.delete()
            temp.renameTo(out)
        } catch (e: Exception) {
            false
        } finally {
            temp.delete()
        }
    }
}

package com.pafoid.skate.engine.assets.foliage

import com.pafoid.skate.engine.render.vegetation.FoliageKind
import com.pafoid.skate.engine.render.vegetation.FoliageType
import java.io.File

/** Main thread (GL). False when it could not bake. */
fun interface FoliageImpostorBaker {
    fun bake(type: FoliageType, out: File): Boolean
}

/**
 * The render module registers [baker]. The atlas is cached next to the asset as `<name>.skfoliage.impostor.png` and
 * packed with it. Without a baker the last mesh LOD stays the far LOD.
 */
object FoliageImpostors {
    const val SUFFIX = ".impostor.png"

    @Volatile
    var baker: FoliageImpostorBaker? = null

    fun cacheFile(foliage: File): File = File(foliage.parentFile, foliage.name + SUFFIX)

    fun cachePath(foliagePath: String): String = foliagePath + SUFFIX

    fun isStale(foliage: File): Boolean = cacheFile(foliage).let { !it.isFile || it.lastModified() < foliage.lastModified() }

    /** Only `MESH` types with models, when stale or [force]d. Failures leave the old atlas in place. */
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

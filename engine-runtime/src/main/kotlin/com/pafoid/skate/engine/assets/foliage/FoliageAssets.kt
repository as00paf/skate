package com.pafoid.skate.engine.assets.foliage

import com.pafoid.skate.engine.assets.loading.CachedAssetSource
import com.pafoid.skate.engine.assets.loading.VersionedCache
import com.pafoid.skate.engine.assets.project.ReferenceResolver
import com.pafoid.skate.engine.render.vegetation.FoliageType
import java.io.File

/**
 * `.skfoliage` types, with their own references resolved to paths and a blank impostor filled with the baked one. Hot
 * reload rebakes a changed file's impostor.
 */
object FoliageAssets : VersionedCache<FoliageType>() {
    override fun read(source: CachedAssetSource): FoliageType {
        val text = source.paths.readText(source.path) ?: error("no .${FoliageType.EXTENSION} at ${source.path}")
        val type = resolved(FoliageType.fromJson(text), source.resolver)
        source.file?.let { FoliageImpostors.bake(it, type) }
        return type.copy(impostor = type.impostor.ifBlank { impostorPath(source) })
    }

    override fun onChanged(file: File, resolver: ReferenceResolver) {
        runCatching { resolved(FoliageType.fromJson(file.readText()), resolver) }.getOrNull()
            ?.let { fresh -> FoliageImpostors.bake(file, fresh, force = true) }
    }

    /** An unknown GUID stays as it is, so its loader reports it missing. */
    fun resolved(type: FoliageType, resolver: ReferenceResolver): FoliageType {
        fun r(ref: String) = if (ref.isBlank()) ref else resolver.resolve(ref) ?: ref
        return type.copy(
            lods = type.lods.map { it.copy(model = r(it.model)) },
            material = r(type.material),
            impostor = r(type.impostor),
            grass = type.grass.copy(texture = r(type.grass.texture)),
        )
    }

    /** Blank when no baked impostor exists. */
    private fun impostorPath(source: CachedAssetSource): String {
        val cached = FoliageImpostors.cachePath(source.path)
        val exists = source.file?.let { FoliageImpostors.cacheFile(it).isFile }
            ?: (source.paths.readBytes(cached) != null)
        return if (exists) cached else ""
    }
}

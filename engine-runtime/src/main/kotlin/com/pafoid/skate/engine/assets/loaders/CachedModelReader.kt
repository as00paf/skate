package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.CookedModels
import com.pafoid.skate.engine.assets.cooked.ImportCache
import java.io.File

/**
 * How models and clips are read: the cooked `.skmodel` in an exported game's pack ([packed]), else one beside the file,
 * else the project's [ImportCache] entry, which a miss cooks from source and writes from that one decode.
 * A changed source (hot reload) has a new size or mtime, so it is hashed again and misses.
 *
 * Null when the file has no cooked form here (no project cache, not a cookable format, the cook failed): the caller
 * imports it with Assimp as before. [cacheFor] is asked first, so a file outside any project never touches the cooker
 * (an exported game has no Assimp).
 */
class CachedModelReader(
    private val cacheFor: (File) -> ImportCache?,
    private val cook: (File) -> CookedModel? = ModelCooker::read,
    private val packed: (String) -> ByteArray? = { null },
) {
    fun read(path: String): CookedModel? =
        packed(path)?.let { CookedModelFormat.decode(it, path) } ?: CookedModels.readFile(path) ?: fromCache(path)

    private fun fromCache(path: String): CookedModel? {
        val file = File(path)
        val cache = file.takeIf { it.isFile }?.let(cacheFor) ?: return null
        return runCatching {
            cache.takeIf { ModelCooker.canCook(file) }?.getOrCook(
                ModelCooker.importKind,
                ModelCooker.importSource(file),
                decode = { CookedModelFormat.decode(it, path) },
            ) { cook(file)?.let(CookedModelFormat::encode) }
        }.getOrNull()
    }

    companion object {
        /** No project cache: only the sibling `.skmodel`. */
        val SIBLING_ONLY = CachedModelReader(cacheFor = { null })
    }
}

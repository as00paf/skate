package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.ImportCache
import java.io.File

/** Runs where Assimp does (the editor, the CLI), so the game reads `.skmodel` without it. */
object ModelCooker {
    /** Bump when a code change alters what [cook] writes for the same source and settings (as a schema bump). */
    const val VERSION = 1

    /** [VERSION], the format and the Assimp build: a change to any of them misses every ImportCache entry. */
    val importerVersion: String by lazy { "cooker=$VERSION;format=${CookedModelFormat.VERSION};assimp=$assimpVersion" }

    /** The ImportCache kind of `.skmodel` entries (model and clips). */
    val importKind: ImportCache.Kind by lazy {
        ImportCache.Kind("model", listOf(".${CookedModelFormat.EXTENSION}"), importerVersion)
    }

    fun canCook(file: File): Boolean = CookedModelFormat.isCookable(file.name)

    /** Null when the file has neither a model nor clips. */
    fun cook(file: File): ByteArray? {
        if (!canCook(file)) return null
        val model = runCatching { AssimpLoader.readFile(file.path) }.getOrNull()?.takeIf { it.parts.isNotEmpty() || it.skeleton != null }
        val clips = runCatching { AnimationLoader().loadAnimations(file.path) }.getOrDefault(emptyList())
        if (model == null && clips.isEmpty()) return null
        return CookedModelFormat.encode(CookedModel(model, clips))
    }
}

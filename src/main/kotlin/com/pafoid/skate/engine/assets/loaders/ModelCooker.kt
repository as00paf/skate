package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import java.io.File

/** Runs where Assimp does (the editor, the CLI), so the game reads `.skmodel` without it. */
object ModelCooker {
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

package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import java.io.File

/**
 * Cooks model and animation files for an exported game (AST-72, TLG-12 §6 slice 7): Assimp reads them at export, the
 * game reads the cooked `.skmodel` with no Assimp. Runs where Assimp does (the editor, the CLI).
 */
object ModelCooker {
    fun canCook(file: File): Boolean = CookedModelFormat.isCookable(file.name)

    /**
     * [file]'s model (its `.meta` root transform applied) and animation clips, encoded; null when it has neither.
     * A file that is only a model or only clips cooks the half it has.
     */
    fun cook(file: File): ByteArray? {
        if (!canCook(file)) return null
        val model = runCatching { AssimpLoader.readFile(file.path) }.getOrNull()?.takeIf { it.parts.isNotEmpty() || it.skeleton != null }
        val clips = runCatching { AnimationLoader().loadAnimations(file.path) }.getOrDefault(emptyList())
        if (model == null && clips.isEmpty()) return null
        return CookedModelFormat.encode(CookedModel(model, clips))
    }
}

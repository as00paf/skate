package com.pafoid.skate.engine.assets.cooked

import java.io.File

/** Finds the cooked `.skmodel` of a model or animation file (AST-72): in an exported game, beside the extracted file. */
object CookedModels {
    /** The cooked companion of the file at [path] on disk, decoded; null when there is none or the source is newer. */
    fun readFile(path: String): CookedModel? {
        val cooked = File(CookedModelFormat.cookedPath(path)).takeIf { it.isFile } ?: return null
        val source = File(path)
        if (source.isFile && source.lastModified() > cooked.lastModified()) return null
        return CookedModelFormat.decode(cooked.readBytes(), path)
    }

    /** [cooked]'s model, or an error naming [path] when it holds only animations. */
    fun model(cooked: CookedModel, path: String): ModelData = cooked.model ?: error("$path has no model, only animations")
}

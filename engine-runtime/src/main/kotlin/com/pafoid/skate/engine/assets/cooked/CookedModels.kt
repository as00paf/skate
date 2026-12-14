package com.pafoid.skate.engine.assets.cooked

import java.io.File

object CookedModels {
    /** Null when there is none or the source is newer. */
    fun readFile(path: String): CookedModel? {
        val cooked = File(CookedModelFormat.cookedPath(path)).takeIf { it.isFile } ?: return null
        val source = File(path)
        if (source.isFile && source.lastModified() > cooked.lastModified()) return null
        return CookedModelFormat.decode(cooked.readBytes(), path)
    }

    fun model(cooked: CookedModel, path: String): ModelData = cooked.model ?: error("$path has no model, only animations")
}

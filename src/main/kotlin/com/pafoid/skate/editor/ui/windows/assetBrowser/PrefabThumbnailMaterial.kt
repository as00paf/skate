package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabCatalog
import com.pafoid.skate.engine.assets.prefab.PrefabEntry
import java.io.File

object PrefabThumbnailMaterial {

    fun surfaceFor(entry: PrefabEntry, requested: MaterialType?): MaterialType? = PrefabCatalog.materialFor(entry.type, requested)

    fun texturePath(
        surface: MaterialType,
        projectRoot: File?,
        engineRoot: File = File(System.getProperty("user.dir")),
    ): String? = texturePath(surface, EngineDefaultResolver(engineRoot) { projectRoot })

    fun texturePath(surface: MaterialType, resolver: EngineDefaultResolver): String? = resolver.resolve(surface.texturePath)?.path

    fun cacheKey(entry: PrefabEntry, surface: MaterialType?): String = "${entry.modelPath}#${surface?.name ?: "-"}"

    fun applyTexture(model: `3dModel`, texture: Texture?): `3dModel` {
        if (texture == null) return model
        return `3dModel`(path = model.path, mesh = model.mesh.map { it.copy(material = Material(texture)) }, skeleton = model.skeleton)
    }
}

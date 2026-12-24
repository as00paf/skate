package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.cooked.forget
import com.pafoid.skate.engine.assets.loaders.ModelCooker
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.ui.isFontFile
import com.pafoid.skate.engine.ui.readFontImportSettings
import com.pafoid.skate.engine.utils.AssetsPacker
import java.io.File

enum class CookedImport {
    MODEL {
        override fun handles(file: File) = ModelCooker.canCook(file)
        override fun cacheKind() = ModelCooker.importKind
        override fun source(file: File) = ModelCooker.importSource(file)
        override fun reload(assets: AssetsManager, file: File) = assets.reimportModel(file)
    },
    TEXTURE {
        override fun handles(file: File) = TextureCooker.isCookable(file.name)
        override fun cacheKind() = ImportCache.Kind.TEXTURE
        override fun source(file: File) =
            ImportCache.Source(file, TextureImportSettings.read(file).cookingSettings(), AssetMeta.read(file)?.guid)
        override fun reload(assets: AssetsManager, file: File) = assets.reimportTexture(file)
    },
    FONT {
        override fun handles(file: File) = isFontFile(file)
        override fun cacheKind() = ImportCache.Kind.FONT
        override fun source(file: File) =
            ImportCache.Source(file, readFontImportSettings(file).toSettings(), AssetMeta.read(file)?.guid)
        override fun reload(assets: AssetsManager, file: File) = false
    }, ;

    protected abstract fun handles(file: File): Boolean
    protected abstract fun cacheKind(): ImportCache.Kind
    protected abstract fun source(file: File): ImportCache.Source

    abstract fun reload(assets: AssetsManager, file: File): Boolean

    fun forget(projectDir: File, file: File): Boolean {
        if (this == TEXTURE) AssetsPacker.forgetCookedTextures()
        return ImportCache.shared(projectDir).forget(cacheKind(), source(file))
    }

    companion object {
        fun of(file: File): CookedImport? = entries.firstOrNull { it.handles(file) }
    }
}
